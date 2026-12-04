package com.splitexpense.util

import android.util.Base64
import com.splitexpense.data.db.entity.Category
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ParsedBillItem(
    val name: String,
    val amount: Double,
    /** Tax, service charge / fee / tip, discount or round-off — not a purchased item. */
    val isAdjustment: Boolean = false
)

data class ParsedBill(
    val description: String,
    val total: Double,
    /** Grand total as printed on the bill (null if Gemini didn't return one) — used for the mismatch check. */
    val printedTotal: Double?,
    val category: Category,
    val items: List<ParsedBillItem>,
    /** Date printed on the bill, "YYYY-MM-DD" as returned by Gemini (null if absent). Validated by the caller. */
    val date: String? = null
)

/** Gemini rejected the API key (invalid, deleted or not allowed to use Gemini). */
class GeminiAuthException(message: String) : Exception(message)

object GeminiService {

    /** Where users create a free Gemini API key. */
    const val API_KEY_URL = "https://aistudio.google.com/apikey"

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * Tried in order; the first success wins. Overloaded (503), rate-limited (429), timed-out
     * and retired (404) models fall through to the next one. Auth errors stop immediately.
     * All are free-tier models that support generateContent with image input.
     * (Gemini Embedding 2 / Decision 1 are also free but only support embedContent /
     * createDecision, so they can't parse receipts.)
     */
    private val MODELS = listOf(
        // Flash-Lite first: 2–4 s per receipt and rarely overloaded
        "gemini-3.5-flash-lite",
        "gemini-3.1-flash-lite",
        "gemini-2.5-flash-lite",  // legacy — existing users only
        // Larger models as fallback: more capable but often slow / 503 under load
        "gemini-4-hydrogen",
        "gemini-3.8-flash",
        "gemini-3.6-flash"
    )

    /** Hard cap per model attempt, so a stalled model doesn't block the fallback chain. */
    private const val PER_MODEL_TIMEOUT_SECONDS = 30L
    private const val KEY_CHECK_TIMEOUT_SECONDS = 15L

    /** Full passes over [MODELS] when every failure was transient (overload / timeout). */
    private const val MAX_PASSES = 2
    private const val RETRY_DELAY_MS = 2_000L

    private class GeminiHttpException(val code: Int, message: String) : IOException(message)

    /**
     * Checks [apiKey] with a models-list call — no tokens, no cost, ~1 s — so a bad key is caught
     * when it's entered rather than after the user has photographed a receipt. On failure the
     * exception message is ready to show the user.
     */
    suspend fun validateKey(apiKey: String): Result<Unit> {
        if (apiKey.isBlank()) return Result.failure(Exception("Paste your API key first."))
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1")
            .header("x-goog-api-key", apiKey)
            .get()
            .build()
        return try {
            client.newCall(request).apply { timeout().timeout(KEY_CHECK_TIMEOUT_SECONDS, TimeUnit.SECONDS) }.awaitString()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeminiHttpException) {
            android.util.Log.w("GeminiService", "API key check failed", e)
            when (e.code) {
                429 -> Result.success(Unit)   // rate-limited, but the key itself was accepted
                400, 401 -> Result.failure(Exception(
                    "That key isn't valid. Copy it again from AI Studio — make sure you copy the whole key."
                ))
                403 -> Result.failure(Exception(
                    "This key isn't allowed to use Gemini. Create a new key in AI Studio and paste that one."
                ))
                else -> Result.failure(Exception("Google couldn't check the key right now (error ${e.code}). Try again in a minute."))
            }
        } catch (e: IOException) {
            Result.failure(Exception("Couldn't reach Google. Check your internet connection and try again."))
        }
    }

    private val PROMPT = """
        Analyze this receipt/bill image and extract the data.
        Return ONLY valid JSON — no markdown, no explanation, just the JSON object.

        Required format:
        {
          "description": "merchant name or brief bill description (max 50 chars)",
          "total": 0.00,
          "date": "YYYY-MM-DD",
          "category": "FOOD",
          "items": [
            {"name": "item name (max 40 chars)", "amount": 0.00, "type": "item"}
          ]
        }

        Rules:
        - category must be exactly one of: FOOD, GROCERIES, TRAVEL, STAY, UTILITIES, ENTERTAINMENT, SHOPPING, HEALTH, OTHER
          (FOOD = restaurants / cafes / takeaway; GROCERIES = supermarket / grocery store; STAY = hotel / homestay / Airbnb / hostel)
        - total is the final grand total actually payable, exactly as printed on the bill
        - date is the bill/invoice date as YYYY-MM-DD, or null if no date is printed
        - items must list every purchased line item AND every adjustment between the subtotal and the
          grand total, each as its own item, using the name printed on the bill:
            * taxes (GST, CGST, SGST, VAT, sales tax, cess) — one item per tax line, positive amount
            * service charge, tip, delivery fee, packing charge, convenience fee — positive amount
            * discounts, coupons, promotions, offers, loyalty savings — NEGATIVE amount (e.g. -100.00)
            * round off / rounding adjustment — positive or negative as printed
        - type must be exactly one of: "item" (something purchased), "tax", "charge" (service charge,
          tip, delivery/packing/convenience fee), "discount", "rounding"
        - do NOT include subtotal, total, amount paid, change or payment-method lines as items
        - the item amounts must add up to total
        - use the line total for each item (quantity × unit price), not the unit price
        - amounts are plain numbers (no currency symbols)
        - if the image is unclear, make a best guess
    """.trimIndent()

    suspend fun parseReceipt(imageBytes: ByteArray, apiKey: String): Result<ParsedBill> {
        if (apiKey.isBlank()) {
            return Result.failure(Exception("No Gemini API key set."))
        }

        val base64Image = Base64.encodeToString(imageBytes, Base64.NO_WRAP)

        val requestJson = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", PROMPT))
                        put(JSONObject().apply {
                            put("inline_data", JSONObject().apply {
                                put("mime_type", "image/jpeg")
                                put("data", base64Image)
                            })
                        })
                    })
                }
            ))
            put("generationConfig", JSONObject().apply {
                put("response_mime_type", "application/json")
                put("temperature", 0.1)
            })
        }

        val requestBody = requestJson.toString()
        val failures = mutableListOf<Throwable>()

        for (pass in 1..MAX_PASSES) {
            if (pass > 1) delay(RETRY_DELAY_MS)
            for (model in MODELS) {
                val runResult = runCatching {
                    val request = Request.Builder()
                        .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                        // Header instead of ?key= so the key never appears in URLs / proxy logs
                        .header("x-goog-api-key", apiKey)
                        .post(requestBody.toRequestBody("application/json".toMediaType()))
                        .build()

                    val call = client.newCall(request)
                    call.timeout().timeout(PER_MODEL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    parseBillJson(extractJson(call.awaitString()))
                }

                if (runResult.isSuccess) return runResult

                val err = runResult.exceptionOrNull() ?: Exception("Unknown error")
                if (err is CancellationException) throw err
                android.util.Log.w("GeminiService", "Model $model failed (pass $pass)", err)
                // A bad / unauthorised key fails the same way on every model — stop now.
                if (err is GeminiHttpException && err.code in setOf(400, 401, 403)) {
                    return Result.failure(
                        if (isKeyProblem(err)) GeminiAuthException(
                            "Gemini rejected your API key — it may have been deleted or restricted. Paste a new one below."
                        ) else Exception(err.message ?: "Gemini request error (${err.code})")
                    )
                }
                failures += err
            }
            if (!meaningful(failures).all { isTransient(it) }) break
        }

        return Result.failure(Exception(summarise(failures)))
    }

    /** 404 = model retired / unknown for this key; only worth reporting if *every* model 404'd. */
    private fun meaningful(failures: List<Throwable>): List<Throwable> =
        failures.filterNot { it is GeminiHttpException && it.code == 404 }.ifEmpty { failures }

    private fun isTransient(e: Throwable): Boolean = when (e) {
        is GeminiHttpException -> e.code == 429 || e.code >= 500
        is IOException         -> true          // timeout / network blip
        else                   -> false
    }

    /** 401/403 are always about the key; a 400 only when Google says so (otherwise it's a bad request). */
    private fun isKeyProblem(e: GeminiHttpException): Boolean =
        e.code != 400 ||
            e.message?.contains("API key", ignoreCase = true) == true ||
            e.message?.contains("API_KEY", ignoreCase = true) == true

    /** Pick the most useful message rather than whatever the last model happened to say. */
    private fun summarise(all: List<Throwable>): String {
        val failures = meaningful(all)
        val http = failures.filterIsInstance<GeminiHttpException>()
        return when {
            failures.isEmpty() -> "No Gemini models available."
            http.any { it.code == 429 } ->
                "Gemini API quota exceeded (429). Wait a minute or check your plan limits."
            failures.all { isTransient(it) } ->
                "Gemini is busy right now (servers overloaded or timing out). Please try again in a minute."
            else -> failures.firstOrNull { !isTransient(it) }?.message ?: "Failed to analyze bill"
        }
    }

    /**
     * Pulls the model's JSON out of the response envelope. Joins all non-thought text parts
     * (newer models may split output or attach thought parts) and strips ``` fences.
     */
    private fun extractJson(responseText: String): JSONObject {
        val root = JSONObject(responseText)
        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            val reason = root.optJSONObject("promptFeedback")?.optString("blockReason")
            throw IllegalStateException(
                if (!reason.isNullOrBlank()) "Gemini blocked the image ($reason)" else "Gemini returned no result"
            )
        }
        val candidate = candidates.getJSONObject(0)
        val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            ?: throw IllegalStateException(
                "Gemini returned no content (${candidate.optString("finishReason", "unknown")})"
            )
        val text = buildString {
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                append(part.optString("text", ""))
            }
        }.trim()
            .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()

        // Occasionally the model wraps the object in an array
        return if (text.startsWith("[")) JSONArray(text).getJSONObject(0) else JSONObject(text)
    }

    /**
     * Suspends until the OkHttp call completes and returns the response body as a String.
     * Cancels the in-flight HTTP request if the calling coroutine is cancelled, preventing
     * thread-pool exhaustion when the user navigates away during a long request.
     */
    private suspend fun Call.awaitString(): String = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) {
                response.use { r ->
                    if (!r.isSuccessful) {
                        val body = r.body?.string() ?: ""
                        val detail = runCatching {
                            JSONObject(body).getJSONObject("error").getString("message")
                        }.getOrDefault(body.take(200))
                        cont.resumeWithException(
                            GeminiHttpException(r.code, "Gemini API error ${r.code}: $detail")
                        )
                    } else {
                        val body = r.body?.string()
                        if (body != null) cont.resume(body)
                        else cont.resumeWithException(IOException("Empty response body"))
                    }
                }
            }
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isCompleted) cont.resumeWithException(
                    if (e is java.io.InterruptedIOException) IOException("Gemini request timed out", e) else e
                )
            }
        })
    }

    /** Matches discount-style labels, used only when the model forgot to make the amount negative. */
    private val DISCOUNT_NAME = Regex(
        """\b(discount|disc|coupon|promo|promotion|savings?|cashback|voucher|rebate)\b""",
        RegexOption.IGNORE_CASE
    )

    /** Fallback when the model omits "type": labels that look like tax / fees / rounding. */
    private val ADJUSTMENT_NAME = Regex(
        """\b(tax|taxes|gst|cgst|sgst|igst|utgst|vat|cess|service|tip|gratuity|delivery|packing|packaging|convenience|surcharge|round|rounding)\b""",
        RegexOption.IGNORE_CASE
    )
    private val ADJUSTMENT_TYPES = setOf("tax", "charge", "discount", "rounding")

    private fun parseBillJson(json: JSONObject): ParsedBill {
        val description = json.optString("description", "Scanned Bill")
        val total       = json.optDouble("total", 0.0).takeUnless { it.isNaN() } ?: 0.0
        val categoryStr = json.optString("category", "OTHER")
        val category    = runCatching { Category.valueOf(categoryStr) }.getOrDefault(Category.OTHER)

        val itemsArray = json.optJSONArray("items") ?: JSONArray()
        val items = (0 until itemsArray.length()).mapNotNull { i ->
            val obj    = itemsArray.optJSONObject(i) ?: return@mapNotNull null
            val name   = obj.optString("name", "Item ${i + 1}")
            val raw    = obj.optDouble("amount", 0.0)
            if (raw.isNaN() || Math.abs(raw) < 0.01) return@mapNotNull null
            // Negative = discount (kept; the review screen shows it as a discount item).
            // Safety net: a discount line returned with a positive amount is flipped.
            val type   = obj.optString("type", "").trim().lowercase()
            val amount = if (raw > 0 && (type == "discount" || DISCOUNT_NAME.containsMatchIn(name))) -raw else raw
            val isAdjustment = when {
                type in ADJUSTMENT_TYPES -> true
                type == "item"           -> amount < 0      // a negative "item" is still a discount
                else -> amount < 0 || ADJUSTMENT_NAME.containsMatchIn(name)
            }
            ParsedBillItem(name, amount, isAdjustment)
        }

        // If Gemini returned no items, create a single item for the total
        val finalItems = items.ifEmpty { listOf(ParsedBillItem(description, total)) }

        return ParsedBill(
            description  = description,
            total        = if (total > 0) total else finalItems.sumOf { it.amount },
            printedTotal = total.takeIf { it > 0 },
            category     = category,
            items        = finalItems,
            date         = if (json.isNull("date")) null else json.optString("date").takeIf { it.isNotBlank() }
        )
    }
}
