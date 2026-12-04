package com.splitexpense.ui.screens.settings

import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.splitexpense.SplitExpenseApplication
import com.splitexpense.ui.components.*
import com.splitexpense.ui.screens.home.BackupRestoreState
import com.splitexpense.ui.screens.home.HomeViewModel
import com.splitexpense.ui.theme.AccentColor
import com.splitexpense.ui.theme.ThemeMode
import com.splitexpense.ui.theme.money
import com.splitexpense.ui.theme.palette
import com.splitexpense.util.ApiKeyManager
import com.splitexpense.util.currencyOptionFor
import kotlinx.coroutines.launch

private enum class SettingsSheet { NAME, API_KEY, CURRENCY, APPEARANCE }

/**
 * B1 — Settings (replaces the old Home ⋮ menu). Grouped cards: You › Your name; Bill scanning ›
 * Gemini API key; Preferences › Currency, Theme, Match wallpaper colours; Data › Backup, Restore.
 * Backup / restore results arrive as snackbars; restore keeps its confirmation dialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val backupState by viewModel.backupRestoreState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val settings = remember { (context.applicationContext as SplitExpenseApplication).appSettingsManager }
    val apiKeyManager = remember { ApiKeyManager(context) }
    val themeName by settings.themeMode.collectAsStateWithLifecycle()
    val dynamic by settings.dynamicColor.collectAsStateWithLifecycle()
    val themeMode = runCatching { ThemeMode.valueOf(themeName) }.getOrDefault(ThemeMode.SYSTEM)
    val accentName by settings.accentColor.collectAsStateWithLifecycle()
    val accent = AccentColor.fromName(accentName)
    val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    var sheet by rememberSaveable { mutableStateOf<SettingsSheet?>(null) }
    var hasKey by remember { mutableStateOf(apiKeyManager.getKey().isNotBlank()) }
    var pendingRestoreUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var restoring by rememberSaveable { mutableStateOf(false) }

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) pendingRestoreUri = uri
    }

    LaunchedEffect(backupState) {
        when (val s = backupState) {
            is BackupRestoreState.InProgress ->
                // Suspends until the state changes; this effect is then cancelled, which hides it.
                snackbar.showSnackbar(FairSnackbarVisuals(if (restoring) "Restoring backup…" else "Backing up…", loading = true))
            is BackupRestoreState.BackupReady -> {
                viewModel.resetBackupRestoreState()
                val inDownloads = s.savedPath.startsWith("Downloads/")
                scope.launch {
                    val result = snackbar.showSnackbar(
                        FairSnackbarVisuals(
                            if (inDownloads) "Backup saved to Downloads" else "Backup saved to ${s.savedPath}",
                            actionLabel = if (inDownloads) "Open" else null,
                            duration = SnackbarDuration.Long,
                        )
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        runCatching {
                            context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                }
            }
            is BackupRestoreState.RestoreComplete -> {
                viewModel.resetBackupRestoreState()
                scope.launch { snackbar.showSnackbar(FairSnackbarVisuals("Backup restored")) }
            }
            else -> Unit
        }
    }

    val p = MaterialTheme.palette
    Scaffold(
        containerColor = p.bg,
        snackbarHost = { FairSnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Settings", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Lucide.ArrowLeft, contentDescription = "Back", tint = p.ink) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = p.bg, scrolledContainerColor = p.bg)
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            GroupLabel("You", top = 8.dp)
            FairCard(contentPadding = PaddingValues(0.dp)) {
                val (matched, total) = nameMatches(state.groupMembers, state.myName)
                SettingsRow(
                    title = "Your name",
                    subtitle = when {
                        state.myName.isBlank() -> "Not set · tap to choose"
                        total == 0 -> state.myName
                        matched == 0 -> "${state.myName} · not found in any group"
                        else -> "${state.myName} · found in $matched of $total ${groupsWord(total)}"
                    },
                    icon = Lucide.User, chevron = true,
                    onClick = { sheet = SettingsSheet.NAME }
                )
            }

            GroupLabel("Bill scanning")
            FairCard(contentPadding = PaddingValues(0.dp)) {
                SettingsRow(
                    title = "Gemini API key",
                    subtitle = if (hasKey) "Verified · saved on this phone" else "Not set · needed to scan bills",
                    subtitleColor = if (hasKey) MaterialTheme.money.owed else p.ink2,
                    icon = Lucide.Key, chevron = true,
                    onClick = { sheet = SettingsSheet.API_KEY }
                )
            }

            GroupLabel("Preferences")
            FairCard(contentPadding = PaddingValues(0.dp)) {
                val currency = currencyOptionFor(state.currencyCode)
                SettingsRow(
                    title = "Currency",
                    subtitle = "${currency.symbol} ${currency.label} · every group",
                    icon = Lucide.Coins, chevron = true,
                    onClick = { sheet = SettingsSheet.CURRENCY }
                )
                FairDivider()
                SettingsRow(
                    title = "Appearance",
                    subtitle = if (dynamic && dynamicAvailable) "Wallpaper colours · ${themeMode.label()}"
                        else "${accent.label} · ${themeMode.label()}",
                    icon = Lucide.Palette, chevron = true,
                    onClick = { sheet = SettingsSheet.APPEARANCE }
                )
                FairDivider()
                SettingsRow(
                    title = "Match wallpaper colours",
                    subtitle = if (dynamicAvailable) "Money colours stay fixed" else "Needs Android 12 or later",
                    onClick = if (dynamicAvailable) ({ settings.setDynamicColor(!dynamic) }) else null,
                    trailing = {
                        FairSwitch(
                            checked = dynamic && dynamicAvailable,
                            onCheckedChange = null, // the whole row toggles it
                            enabled = dynamicAvailable
                        )
                    }
                )
            }

            GroupLabel("Data")
            FairCard(contentPadding = PaddingValues(0.dp)) {
                SettingsRow(
                    title = "Backup data",
                    subtitle = "Save all groups to a file",
                    icon = Lucide.Download,
                    onClick = { restoring = false; viewModel.createBackup() }
                )
                FairDivider()
                SettingsRow(
                    title = "Restore backup",
                    subtitle = "Replace current data from a file",
                    icon = Lucide.Upload,
                    onClick = { restoreLauncher.launch("*/*") }
                )
            }
        }
    }

    // ── Sheets ───────────────────────────────────────────────────────────────────────────────
    when (sheet) {
        SettingsSheet.NAME -> YourNameSheet(
            currentName = state.myName,
            groupMembers = state.groupMembers,
            onSave = { viewModel.setMyName(it); sheet = null },
            onDismiss = { sheet = null }
        )
        SettingsSheet.API_KEY -> ApiKeySheet(
            currentKey = apiKeyManager.getKey(),
            onSave = { key ->
                apiKeyManager.setKey(key)
                hasKey = true
                sheet = null
                scope.launch { snackbar.showSnackbar(FairSnackbarVisuals("Gemini key saved")) }
            },
            onDismiss = { sheet = null }
        )
        SettingsSheet.CURRENCY -> CurrencySheet(
            currentCode = state.currencyCode,
            onApply = { viewModel.setCurrencyCode(it); sheet = null },
            onDismiss = { sheet = null }
        )
        SettingsSheet.APPEARANCE -> AppearanceSheet(
            mode = themeMode,
            accent = accent,
            wallpaperColours = dynamic && dynamicAvailable,
            onModeChange = { settings.setThemeMode(it.name) },
            onAccentChange = { settings.setAccentColor(it.name) },
            onDismiss = { sheet = null }
        )
        null -> Unit
    }

    // ── I7 Restore backup? ───────────────────────────────────────────────────────────────────
    pendingRestoreUri?.let { uri ->
        ConfirmDialog(
            title = "Restore backup?",
            body = "This replaces all current groups with the data in the selected file.",
            icon = Lucide.Upload,
            confirmText = "Restore",
            onConfirm = { restoring = true; viewModel.restoreBackup(uri); pendingRestoreUri = null },
            onDismiss = { pendingRestoreUri = null }
        )
    }

    (backupState as? BackupRestoreState.Error)?.let { err ->
        ConfirmDialog(
            title = "Something went wrong",
            body = err.message,
            icon = Lucide.TriangleAlert,
            iconTone = DialogTone.Destructive,
            confirmText = "OK",
            dismissText = null,
            onConfirm = { viewModel.resetBackupRestoreState() },
            onDismiss = { viewModel.resetBackupRestoreState() }
        )
    }
}

/** Grey group label above a settings card ("You", "Bill scanning" …). */
@Composable
private fun GroupLabel(text: String, top: androidx.compose.ui.unit.Dp = 14.dp) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.palette.ink2,
        modifier = Modifier.padding(start = 4.dp, top = top + 6.dp, bottom = 6.dp + 6.dp).semantics { heading() }
    )
}

