package com.splitexpense.ui.screens.scan

import com.splitexpense.ui.screens.ItemFormState
import com.splitexpense.ui.screens.withProportionalAdjustments
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.splitexpense.SplitExpenseApplication
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.model.SplittableItem
import com.splitexpense.data.model.findMe
import com.splitexpense.data.model.hasShareholders
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.previewItemShares
import com.splitexpense.data.model.toAmountInput
import com.splitexpense.data.model.proportionalAdjustmentWeights
import com.splitexpense.data.repository.BillItemData
import com.splitexpense.data.repository.ExpenseRepository
import com.splitexpense.ui.screens.decodeScanReview
import com.splitexpense.ui.screens.encodeScanReview
import com.splitexpense.util.ApiKeyManager
import com.splitexpense.util.AppSettingsManager
import com.splitexpense.util.GeminiAuthException
import com.splitexpense.util.GeminiService
import com.splitexpense.util.currencySymbolFor
import com.splitexpense.util.receiptDateMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID

enum class ScanPhase { CAPTURE, PROCESSING, REVIEW }


data class ScanBillUiState(
    val phase: ScanPhase = ScanPhase.CAPTURE,
    val members: List<Member> = emptyList(),
    // Processing
    val isProcessing: Boolean = false,
    val error: String? = null,
    // Review form
    val description: String = "",
    val category: Category = Category.FOOD,
    /** When the bill was paid (epoch ms): the receipt's printed date when Gemini finds a plausible one, else now. */
    val date: Long = System.currentTimeMillis(),
    val paidById: String = "",
    val items: List<ItemFormState> = emptyList(),
    val isSaving: Boolean = false,
    val saved: Boolean = false,
    /**
     * False when no Gemini key is saved (or Gemini rejected the saved one): the capture phase then
     * shows the key setup panel instead of the camera buttons, so a key is set up *before* a photo.
     */
    val hasApiKey: Boolean = true,
    /** Grand total printed on the receipt, as read by Gemini (null if not detected). */
    val receiptTotal: Double? = null,
    /**
     * When true, adjustment items (tax / fees / discounts / round-off) are split in proportion to
     * each member's share of the regular items; when false they use their own split (equal by default).
     */
    val splitAdjustmentsProportionally: Boolean = true,
    /** The owning group's currency symbol (e.g. "₹", "$"). Defaults to "₹" until loaded. */
    val currencySymbol: String = "₹"
) {
    val total: Double get() = items.sumOf { it.parsedAmount }

    /**
     * Items total minus the printed receipt total; null when there's no printed total or they
     * agree to the cent. Non-null means an item was likely missed or misread.
     */
    val totalMismatch: Double? get() {
        val printed = receiptTotal ?: return null
        val diff = Math.round((total - printed) * 100) / 100.0
        return if (Math.abs(diff) >= 0.01) diff else null
    }

    /** True when adjustment items will be split proportionally on save. */
    val isProportionalActive: Boolean get() =
        splitAdjustmentsProportionally && items.any { it.isAdjustment }

    /**
     * Items as they will be saved. With proportional mode on, each adjustment item becomes a
     * PERCENTAGE item weighted by every member's share of the regular (non-adjustment) items.
     * Falls back to the item's own split when no member has a positive regular-item share.
     */
    fun effectiveItems(allMemberIds: List<String>): List<ItemFormState> =
        if (!isProportionalActive) items else items.withProportionalAdjustments(allMemberIds)

    /**
     * Per-member totals exactly as they will be saved — whole cents that add up to [total]
     * (handles all split modes and proportional adjustments).
     */
    fun memberTotals(allMemberIds: List<String>): Map<String, Double> =
        previewItemShares(effectiveItems(allMemberIds), allMemberIds)
}

class ScanBillViewModel(
    private val repository: ExpenseRepository,
    private val groupId: String,
    private val apiKeyManager: ApiKeyManager,
    private val appSettingsManager: AppSettingsManager,
    /** Holds the REVIEW phase as JSON so a parsed bill survives the process being killed. */
    private val savedStateHandle: SavedStateHandle = SavedStateHandle()
) : ViewModel() {

    private val _state = MutableStateFlow(ScanBillUiState(hasApiKey = apiKeyManager.getKey().isNotBlank()))
    val state: StateFlow<ScanBillUiState> = _state.asStateFlow()

    init {
        // Restore a bill the user was reviewing when the system killed the app. (A scan still in
        // PROCESSING isn't saved — that request died with the process, so the user starts again.)
        savedStateHandle.get<String>(KEY_REVIEW)?.let { decodeScanReview(it, _state.value) }?.let { _state.value = it }
        viewModelScope.launch {
            _state
                .map { if (it.phase == ScanPhase.REVIEW && !it.saved) encodeScanReview(it) else null }
                .distinctUntilChanged()
                .collect { savedStateHandle[KEY_REVIEW] = it }
        }

        viewModelScope.launch {
            repository.getMembersForGroup(groupId).collect { members ->
                _state.update { s ->
                    // Default the payer to "you" when your name matches a member.
                    val paidById = if (s.paidById.isEmpty() && members.isNotEmpty())
                        (findMe(members, appSettingsManager.myName.value) ?: members.first()).id
                    else s.paidById
                    s.copy(members = members, paidById = paidById)
                }
            }
        }
        viewModelScope.launch {
            appSettingsManager.currencyCode.collect { code ->
                _state.update { it.copy(currencySymbol = currencySymbolFor(code)) }
            }
        }
    }

    // ── Image capture ──────────────────────────────────────────────────────────

    fun processImage(uri: Uri, context: Context) {
        if (_state.value.isProcessing) return
        val key = apiKeyManager.getKey()
        if (key.isBlank()) {
            // The capture buttons are hidden without a key, so this is only a safety net.
            _state.update { it.copy(phase = ScanPhase.CAPTURE, hasApiKey = false) }
            return
        }
        val appContext = context.applicationContext
        // Show the spinner while the (potentially large) photo is decoded off the main thread.
        _state.update { it.copy(phase = ScanPhase.PROCESSING, isProcessing = true, error = null) }
        viewModelScope.launch {
            val bytes = try {
                withContext(Dispatchers.IO) { readAndCompressImage(uri, appContext) }
            } catch (e: Throwable) {          // Throwable: also catches OutOfMemoryError
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("ScanBillViewModel", "Failed to read image $uri", e)
                _state.update { it.copy(phase = ScanPhase.CAPTURE, isProcessing = false,
                    error = "Could not read image: ${e.message ?: e.javaClass.simpleName}") }
                return@launch
            }
            doProcessImage(bytes, key)
        }
    }

    /** Called by the setup panel once Google has accepted [key]; reveals the camera buttons. */
    /** The stored Gemini key, for the "Change key" dialog on the capture screen. */
    fun currentApiKey(): String = apiKeyManager.getKey()

    fun saveApiKey(key: String) {
        apiKeyManager.setKey(key)
        _state.update { it.copy(hasApiKey = key.isNotBlank(), error = null) }
    }

    private fun doProcessImage(bytes: ByteArray, apiKey: String) {
        _state.update { it.copy(phase = ScanPhase.PROCESSING, isProcessing = true, error = null) }
        viewModelScope.launch {
            GeminiService.parseReceipt(bytes, apiKey).fold(
                onSuccess = { bill ->
                    _state.update { s ->
                        s.copy(
                            phase        = ScanPhase.REVIEW,
                            isProcessing = false,
                            description  = bill.description,
                            category     = bill.category,
                            date         = receiptDateMillis(bill.date) ?: System.currentTimeMillis(),
                            receiptTotal = bill.printedTotal,
                            items        = bill.items.map { item ->
                                ItemFormState(
                                    name         = item.name,
                                    amount       = Math.abs(item.amount).toAmountInput(),
                                    isDiscount   = item.amount < 0,
                                    isAdjustment = item.isAdjustment
                                )
                            }
                        )
                    }
                },
                onFailure = { err ->
                    // A rejected key is forgotten (otherwise the next visit would show the camera
                    // again and fail the same way) and the user lands on the setup panel to paste a new one.
                    if (err is GeminiAuthException) apiKeyManager.setKey("")
                    _state.update { it.copy(phase = ScanPhase.CAPTURE, isProcessing = false,
                        hasApiKey = err !is GeminiAuthException,
                        error = err.message ?: "Failed to analyze bill") }
                }
            )
        }
    }

    private fun readAndCompressImage(uri: Uri, context: Context): ByteArray {
        val resolver = context.contentResolver

        // 1. Read bounds only, then pick a power-of-two sample size so a 50 MP photo is never
        //    fully decoded into memory (that would be ~200 MB and can OOM).
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // NB: with inJustDecodeBounds decodeStream *always* returns null — only the stream being
        // null means "can't open", so don't chain ?: onto the decode result.
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds); Unit }
            ?: error("Cannot open image")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) error("Unsupported image format")
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_IMAGE_DIM) sample *= 2

        val decoded = resolver.openInputStream(uri)
            ?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: error("Cannot decode image")

        // 2. Camera photos are often stored sideways with an EXIF orientation tag; apply it so
        //    Gemini reads the receipt upright.
        val rotation = runCatching {
            val orientation = resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90  -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        }.getOrDefault(0)

        // 3. Scale the longest side down to MAX_IMAGE_DIM and rotate in one pass.
        val scale = minOf(1f, MAX_IMAGE_DIM.toFloat() / maxOf(decoded.width, decoded.height))
        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotation != 0) postRotate(rotation.toFloat())
        }
        val output = if (matrix.isIdentity) decoded
            else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                .also { if (it !== decoded) decoded.recycle() }

        return ByteArrayOutputStream().use { baos ->
            output.compress(Bitmap.CompressFormat.JPEG, 85, baos)
            output.recycle()
            baos.toByteArray()
        }
    }

    fun resetToCapture() {
        _state.update { it.copy(phase = ScanPhase.CAPTURE, error = null, isProcessing = false, receiptTotal = null) }
    }

    // ── Review form edits ──────────────────────────────────────────────────────

    fun onDescriptionChange(v: String) = _state.update { it.copy(description = v) }
    fun onCategoryChange(v: Category)  = _state.update { it.copy(category = v) }
    fun onDateChange(v: Long)          = _state.update { it.copy(date = v) }
    fun onPaidByChange(v: String)      = _state.update { it.copy(paidById = v) }

    fun onItemNameChange(index: Int, name: String) = updateItem(index) { it.copy(name = name) }
    fun onItemAmountChange(index: Int, amt: String) = updateItem(index) { it.copy(amount = amt) }

    fun onToggleMember(itemIndex: Int, memberId: String) = updateItem(itemIndex) { item ->
        val set = item.assignedMemberIds.toMutableSet()
        if (memberId in set) set.remove(memberId) else set.add(memberId)
        item.copy(assignedMemberIds = set)
    }

    fun onItemSplitModeChange(itemIndex: Int, mode: ItemSplitMode) = updateItem(itemIndex) {
        it.copy(splitMode = mode, assignedMemberIds = emptySet(), memberWeights = emptyMap())
    }

    fun onToggleProportionalAdjustments() =
        _state.update { it.copy(splitAdjustmentsProportionally = !it.splitAdjustmentsProportionally) }

    fun onItemAdjustmentToggle(itemIndex: Int) = updateItem(itemIndex) { it.copy(isAdjustment = !it.isAdjustment) }

    fun onItemDiscountToggle(itemIndex: Int) = updateItem(itemIndex) { it.copy(isDiscount = !it.isDiscount) }

    fun onItemWeightChange(itemIndex: Int, memberId: String, value: String) = updateItem(itemIndex) { item ->
        item.copy(memberWeights = item.memberWeights + (memberId to value))
    }

    fun addItem() = _state.update {
        it.copy(items = it.items + ItemFormState(name = "", amount = ""))
    }

    fun removeItem(index: Int) = _state.update {
        it.copy(items = it.items.toMutableList().also { list -> list.removeAt(index) })
    }

    private fun updateItem(index: Int, transform: (ItemFormState) -> ItemFormState) {
        _state.update { s ->
            val list = s.items.toMutableList()
            if (index in list.indices) list[index] = transform(list[index])
            s.copy(items = list)
        }
    }

    // ── Save ───────────────────────────────────────────────────────────────────

    fun saveExpense() {
        val s = _state.value
        if (s.isSaving) return
        if (s.description.isBlank()) {
            _state.update { it.copy(error = "Enter a description") }; return
        }
        if (s.paidById.isEmpty()) {
            _state.update { it.copy(error = "Select who paid") }; return
        }
        if (s.items.isEmpty()) {
            _state.update { it.copy(error = "Add at least one item") }; return
        }
        if (s.items.any { it.name.isBlank() }) {
            _state.update { it.copy(error = "All items must have a name") }; return
        }
        if (s.items.any { Math.abs(it.parsedAmount) < 0.01 }) {
            _state.update { it.copy(error = "All item amounts must be non-zero") }; return
        }
        if (Math.abs(s.total) < 0.01) {
            _state.update { it.copy(error = "Total must be non-zero") }; return
        }
        val memberIds = s.members.map { it.id }
        s.items.firstOrNull { !it.hasShareholders(memberIds) }?.let { item ->
            _state.update { it.copy(error = "Assign at least one person to \"${item.name.trim()}\"") }; return
        }

        _state.update { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            runCatching {
                val allMemberIds = s.members.map { it.id }
                val itemsToSave = s.effectiveItems(allMemberIds)
                repository.addExpenseWithItems(
                    groupId      = groupId,
                    description  = s.description.trim(),
                    paidById     = s.paidById,
                    category     = s.category,
                    items        = itemsToSave.map { item ->
                        BillItemData(
                            name              = item.name.trim().ifBlank { "Item" },
                            amount            = item.parsedAmount,
                            assignedMemberIds = item.assignedMemberIds.toList(),
                            splitMode         = item.splitMode,
                            memberWeights     = item.memberWeights.mapValues { (_, v) -> parseAmount(v) ?: 0.0 },
                            isAdjustment      = item.isAdjustment
                        )
                    },
                    allMemberIds = allMemberIds,
                    date         = s.date
                )
            }.fold(
                onSuccess = { _state.update { it.copy(isSaving = false, saved = true) } },
                onFailure = { err ->
                    _state.update { it.copy(isSaving = false, error = err.message ?: "Save failed") }
                }
            )
        }
    }

    companion object {
        /** Longest side sent to Gemini; receipts are tall, so cap height as well as width. */
        private const val MAX_IMAGE_DIM = 1600
        private const val KEY_REVIEW = "scan_review"

        fun factory(groupId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                    as SplitExpenseApplication
                ScanBillViewModel(app.repository, groupId, app.apiKeyManager, app.appSettingsManager, createSavedStateHandle())
            }
        }
    }
}
