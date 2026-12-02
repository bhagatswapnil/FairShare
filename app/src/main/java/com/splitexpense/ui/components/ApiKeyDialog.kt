package com.splitexpense.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.splitexpense.ui.theme.*
import com.splitexpense.util.GeminiService
import kotlinx.coroutines.launch

/** Strips the whitespace, line breaks and quotes that come along when a key is copied from a page or chat. */
fun cleanApiKey(raw: String): String = raw.trim().trim('"', '\'', '`').filterNot { it.isWhitespace() }

/**
 * Gemini API key entry: how to get a key, a link to AI Studio, a paste-friendly field, and a
 * "Verify & save" button that checks the key with Google before handing it to [onSaved].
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

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SetupStep(1, "Open Google AI Studio and sign in with your Google account")
            SetupStep(2, "Tap \"Create API key\" and copy it")
            SetupStep(3, "Come back here and paste it below")
        }

        FilledTonalButton(
            onClick = {
                runCatching { uriHandler.openUri(GeminiService.API_KEY_URL) }
                    .onFailure { error = "Couldn't open a browser. Visit ${GeminiService.API_KEY_URL.removePrefix("https://")} on any device." }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = ShapeFull,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        ) {
            Text("Get a free key", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "opens in browser", modifier = Modifier.size(18.dp))
        }

        OutlinedTextField(
            value = field,
            onValueChange = { field = it; error = null },
            label = { Text("API key") },
            placeholder = { Text("Paste your key") },
            singleLine = true,
            enabled = !checking,
            isError = error != null,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { verifyAndSave() }),
            textStyle = MonoAmount.copy(fontWeight = FontWeight.Normal),
            trailingIcon = {
                Row {
                    IconButton(onClick = {
                        clipboard.getText()?.text?.let { pasted -> setKey(cleanApiKey(pasted)); error = null }
                    }) {
                        Icon(Icons.Outlined.ContentPaste, contentDescription = "Paste key")
                    }
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (showKey) "Hide key" else "Show key"
                        )
                    }
                }
            },
            shape = ShapeDefault,
            colors = fsFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )

        error?.let { MessageBanner(it, MaterialTheme.fs.expense, Icons.Outlined.ErrorOutline) }

        Button(
            onClick = ::verifyAndSave,
            enabled = key.isNotBlank() && !checking,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = ShapeFull
        ) {
            if (checking) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.onSurfaceVariant, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("Checking key…", style = MaterialTheme.typography.labelLarge)
            } else {
                Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Verify & save", style = MaterialTheme.typography.labelLarge)
            }
        }

        // Privacy note
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp))
            Text(
                "Your key stays on this phone and is only sent to Google, to read the receipts you scan. " +
                    "Change it any time from Home ⋮ → Gemini API key.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SetupStep(number: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier.size(28.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("$number", style = MonoCaption.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Dialog for entering or changing the Gemini API key (Home ⋮ menu). The key is only passed to
 * [onSave] after Google has accepted it.
 */
@Composable
fun ApiKeyDialog(
    currentKey: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon  = { Icon(Icons.Outlined.Key, contentDescription = null) },
        title = { Text("Gemini API key") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    "Bill scanning uses Google's Gemini AI. It's free, but each person needs their own key.",
                    style = MaterialTheme.typography.bodyMedium
                )
                ApiKeyForm(initialKey = currentKey, onSaved = onSave)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
