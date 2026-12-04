package com.splitexpense.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitexpense.ui.theme.palette
import com.splitexpense.util.GeminiService
import kotlinx.coroutines.launch

/** Strips the whitespace, line breaks and quotes that come along when a key is copied from a page or chat. */
fun cleanApiKey(raw: String): String = raw.trim().trim('"', '\'', '`').filterNot { it.isWhitespace() }

/** Intro copy above the key form (B3, H2). */
const val API_KEY_INTRO = "Scanning reads your receipts with Google's Gemini AI. It's free, but each person needs " +
    "their own key — a one-time step that takes about a minute."

/**
 * Gemini API key entry (B3 / H2): numbered steps in a tile, "Get a free key ↗", a key field with
 * paste and show/hide, and "Verify & save", which checks the key with Google before handing it to
 * [onSaved].
 *
 * @param initialKey    Pre-fills the field (the stored key when editing; "" for first-time setup).
 * @param onSaved       Called with the cleaned key once Google has accepted it. The caller persists it.
 * @param externalError An error to show before the user types (e.g. "Gemini rejected your key").
 * @param validate      Key check — injectable for previews / tests.
 */
@Composable
fun ApiKeyForm(
    initialKey: String,
    onSaved: (String) -> Unit,
    modifier: Modifier = Modifier,
    externalError: String? = null,
    /** H2 shows the steps in a bordered card; the B3 sheet uses a `tile`. */
    stepsInCard: Boolean = false,
    validate: suspend (String) -> Result<Unit> = GeminiService::validateKey
) {
    // Saveable: the user leaves the app for the browser mid-flow, and Android may recreate us meanwhile.
    // TextFieldValue (not String) so a paste can put the cursor at the end of the key.
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initialKey, TextRange(initialKey.length)))
    }
    val key = field.text
    fun setKey(text: String) { field = TextFieldValue(text, TextRange(text.length)) }
    var showKey by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable(externalError) { mutableStateOf(externalError) }
    var checking by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val p = MaterialTheme.palette

    fun verifyAndSave() {
        val cleaned = cleanApiKey(key)
        if (cleaned.isEmpty() || checking) return
        setKey(cleaned)
        checking = true
        error = null
        scope.launch {
            validate(cleaned).fold(
                onSuccess = { onSaved(cleaned) },
                onFailure = { error = it.message ?: "Couldn't verify the key. Try again." }
            )
            checking = false
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(if (stepsInCard) 20.dp else 16.dp))
                .background(if (stepsInCard) p.card else p.tile)
                .then(if (stepsInCard) Modifier.border(1.dp, p.line, RoundedCornerShape(20.dp)) else Modifier)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            SetupStep(1, "Open Google AI Studio and sign in with your Google account")
            SetupStep(2, "Tap \"Create API key\" and copy it")
            SetupStep(3, "Come back here and paste it below")
        }

        PillButton(
            "Get a free key",
            onClick = {
                runCatching { uriHandler.openUri(GeminiService.API_KEY_URL) }
                    .onFailure { error = "Couldn't open a browser. Visit ${GeminiService.API_KEY_URL.removePrefix("https://")} on any device." }
            },
            modifier = Modifier.fillMaxWidth(),
            style = PillStyle.Outlined,
            size = PillSize.Medium,
            trailingIcon = Lucide.ArrowUpRight,
        )

        FairTextField(
            value = field,
            onValueChange = { field = it; error = null },
            label = "API key",
            placeholder = "Paste your key",
            enabled = !checking,
            error = error,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { verifyAndSave() }),
            textStyle = MaterialTheme.typography.bodyLarge.copy(letterSpacing = if (showKey) 0.sp else 1.6.sp),
            trailing = {
                IconButton(onClick = {
                    clipboard.getText()?.text?.let { pasted -> setKey(cleanApiKey(pasted)); error = null }
                }) { Icon(Lucide.Clipboard, contentDescription = "Paste key", tint = p.ink) }
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(if (showKey) Lucide.EyeOff else Lucide.Eye,
                        contentDescription = if (showKey) "Hide key" else "Show key", tint = p.ink)
                }
            }
        )

        PillButton(
            if (checking) "Checking key…" else "Verify & save",
            onClick = ::verifyAndSave,
            modifier = Modifier.fillMaxWidth(),
            enabled = key.isNotBlank(),
            loading = checking,
        )

        Text(
            "Saved on this phone. You can change it later in Settings › Gemini API key.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp),
            color = p.ink2
        )
    }
}

@Composable
private fun SetupStep(number: Int, text: String) {
    val p = MaterialTheme.palette
    Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(p.action), contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = p.onAction)
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
    }
}

/**
 * B3 — bottom sheet for entering or changing the Gemini API key (Settings, Scan bill › Change).
 * The key is only passed to [onSave] after Google has accepted it.
 */
@Composable
fun ApiKeySheet(
    currentKey: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    FairBottomSheet(onDismissRequest = onDismiss, title = "Gemini API key") {
        Text(API_KEY_INTRO, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp), color = MaterialTheme.palette.ink2)
        ApiKeyForm(initialKey = currentKey, onSaved = onSave)
    }
}

/** Kept for callers of the old dialog; it is a bottom sheet now. */
@Composable
fun ApiKeyDialog(currentKey: String, onSave: (String) -> Unit, onDismiss: () -> Unit) =
    ApiKeySheet(currentKey, onSave, onDismiss)

