@file:OptIn(ExperimentalMaterial3Api::class)

package com.splitexpense.ui.screens.scan

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.ui.components.*
import com.splitexpense.ui.theme.*
import com.splitexpense.util.formatCurrency
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ScanBillScreen(
    groupId: String,
    onBack: () -> Unit,
    viewModel: ScanBillViewModel = viewModel(factory = ScanBillViewModel.factory(groupId))
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(state.saved) { if (state.saved) onBack() }

    // In REVIEW, back (system gesture or app-bar arrow) would throw away the parsed bill and every
    // assignment the user made — confirm first. Other phases just leave.
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    var showKeyDialog by rememberSaveable { mutableStateOf(false) }
    val requestBack: () -> Unit = { if (state.phase == ScanPhase.REVIEW) showDiscardDialog = true else onBack() }
    BackHandler(enabled = state.phase == ScanPhase.REVIEW) { showDiscardDialog = true }

    // Camera temp file created on the IO thread (no main-thread disk I/O; IOException surfaces
    // gracefully) and deleted when the screen leaves composition.
    var cameraFile by remember { mutableStateOf<File?>(null) }
    val cameraUri = remember(cameraFile) {
        cameraFile?.let { FileProvider.getUriForFile(context, "${context.packageName}.provider", it) }
    }
    LaunchedEffect(Unit) {
        cameraFile = withContext(Dispatchers.IO) { File.createTempFile("bill_", ".jpg", context.cacheDir) }
    }
    DisposableEffect(Unit) { onDispose { cameraFile?.delete() } }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri
        if (ok && uri != null) viewModel.processImage(uri, context)
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { viewModel.processImage(it, context) }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) cameraUri?.let { cameraLauncher.launch(it) }
    }

    val (title, subtitle) = when (state.phase) {
        ScanPhase.CAPTURE    -> "Scan bill" to if (state.hasApiKey) "AI receipt scanner" else "One-time setup"
        ScanPhase.PROCESSING -> "Reading your bill" to "This takes a few seconds"
        ScanPhase.REVIEW     -> "Review & assign" to "Assign items to members"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = requestBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
                },
                title = {
                    Column {
                        Text(title, style = MaterialTheme.typography.titleLarge)
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        bottomBar = {
            if (state.phase == ScanPhase.REVIEW) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.navigationBarsPadding().imePadding()) {
                        Hairline()
                        PrimaryPillButton(
                            "Save expense",
                            onClick = viewModel::saveExpense,
                            loading = state.isSaving,
                            icon = Icons.Outlined.Check,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.page, vertical = Space.sm)
                        )
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (state.phase) {
                ScanPhase.CAPTURE -> if (!state.hasApiKey) {
                    ApiKeySetupPhase(error = state.error, onSaved = viewModel::saveApiKey)
                } else {
                    CapturePhase(
                        error         = state.error,
                        cameraReady   = cameraUri != null,
                        onTakePhoto   = { cameraPermission.launch(android.Manifest.permission.CAMERA) },
                        onPickGallery = { galleryLauncher.launch("image/*") },
                        onChangeKey   = { showKeyDialog = true }
                    )
                }
                ScanPhase.PROCESSING -> ProcessingPhase()
                ScanPhase.REVIEW -> ReviewPhase(
                    state                = state,
                    onDescriptionChange  = viewModel::onDescriptionChange,
                    onCategoryChange     = viewModel::onCategoryChange,
                    onPaidByChange       = viewModel::onPaidByChange,
                    onDateChange         = viewModel::onDateChange,
                    onItemNameChange     = viewModel::onItemNameChange,
                    onItemAmountChange   = viewModel::onItemAmountChange,
                    onToggleMember       = viewModel::onToggleMember,
                    onSplitModeChange    = viewModel::onItemSplitModeChange,
                    onWeightChange       = viewModel::onItemWeightChange,
                    onDiscountToggle     = viewModel::onItemDiscountToggle,
                    onAdjustmentToggle   = viewModel::onItemAdjustmentToggle,
                    onProportionalToggle = viewModel::onToggleProportionalAdjustments,
                    onAddItem            = viewModel::addItem,
                    onRemoveItem         = viewModel::removeItem
                )
            }
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Discard this bill?") },
            text  = { Text("The scanned items and everyone's assignments will be lost.") },
            confirmButton = {
                Button(
                    onClick = { showDiscardDialog = false; viewModel.resetToCapture() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
                ) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { showDiscardDialog = false }) { Text("Keep editing") } }
        )
    }

    if (showKeyDialog) {
        ApiKeyDialog(
            currentKey = viewModel.currentApiKey(),
            onSave = { key -> viewModel.saveApiKey(key); showKeyDialog = false },
            onDismiss = { showKeyDialog = false }
        )
    }
}

// ── Capture ───────────────────────────────────────────────────────────────────

@Composable
private fun CapturePhase(
    error: String?,
    cameraReady: Boolean,
    onTakePhoto: () -> Unit,
    onPickGallery: () -> Unit,
    onChangeKey: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.sm)
    ) {
        Spacer(Modifier.height(Space.lg))
        Box(
            Modifier.size(96.dp).clip(ShapeLg).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.DocumentScanner, contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(48.dp))
        }
        Spacer(Modifier.height(Space.xs))
        Text("Scan a receipt or bill", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text("Gemini reads the items, taxes and discounts for you. You assign them to people next. Needs an internet connection.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.md))

        // Disabled until the camera temp file exists.
        PrimaryPillButton("Take photo", onTakePhoto, Modifier.fillMaxWidth(), icon = Icons.Outlined.PhotoCamera, enabled = cameraReady)
        TonalPillButton("Choose from gallery", onPickGallery, Modifier.fillMaxWidth(), icon = Icons.Outlined.PhotoLibrary)

        if (error != null) MessageBanner(error, MaterialTheme.fs.expense, Icons.Outlined.ErrorOutline)

        Spacer(Modifier.height(Space.md))
        // Key status
        FsCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = Space.md, top = 12.dp, bottom = 12.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).clip(ShapeDefault).background(MaterialTheme.fs.income.container),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Key, contentDescription = null, tint = MaterialTheme.fs.income.onContainer)
                }
                Column(Modifier.weight(1f)) {
                    Text("Gemini key saved", style = MaterialTheme.typography.titleSmall)
                    Text("Stored on this phone only", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onChangeKey, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text("Change") }
            }
        }
    }
}

// ── API key setup (instead of the capture buttons until a key is saved) ───────

@Composable
private fun ApiKeySetupPhase(error: String?, onSaved: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(Space.lg),
        verticalArrangement = Arrangement.spacedBy(Space.md)
    ) {
        Box(
            Modifier.size(64.dp).clip(ShapeMd).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Key, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(30.dp))
        }
        Text("Set up bill scanning", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Scanning reads your receipts with Google's Gemini AI. It's free, but each person needs " +
                "their own key — a one-time step that takes about a minute.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FsCard(Modifier.fillMaxWidth()) {
            ApiKeyForm(initialKey = "", onSaved = onSaved, externalError = error, modifier = Modifier.padding(Space.md))
        }
    }
}

// ── Processing ────────────────────────────────────────────────────────────────

@Composable
private fun ProcessingPhase() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.md)) {
            Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.fillMaxSize(), strokeWidth = 4.dp,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
                Icon(Icons.Outlined.ReceiptLong, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
            }
            Text("Analysing your bill…", style = MaterialTheme.typography.titleMedium)
            Text("Reading items, taxes and discounts", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ── Review ────────────────────────────────────────────────────────────────────

@Composable
private fun ReviewPhase(
    state: ScanBillUiState,
    onDescriptionChange: (String) -> Unit,
    onCategoryChange: (Category) -> Unit,
    onPaidByChange: (String) -> Unit,
    onDateChange: (Long) -> Unit,
    onItemNameChange: (Int, String) -> Unit,
    onItemAmountChange: (Int, String) -> Unit,
    onToggleMember: (Int, String) -> Unit,
    onSplitModeChange: (Int, ItemSplitMode) -> Unit,
    onWeightChange: (Int, String, String) -> Unit,
    onDiscountToggle: (Int) -> Unit,
    onAdjustmentToggle: (Int) -> Unit,
    onProportionalToggle: () -> Unit,
    onAddItem: () -> Unit,
    onRemoveItem: (Int) -> Unit,
) {
    val allMemberIds = remember(state.members) { state.members.map { it.id } }
    val memberTotals = remember(state.items, state.splitAdjustmentsProportionally, allMemberIds) {
        state.memberTotals(allMemberIds)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.page, vertical = Space.xs),
        verticalArrangement = Arrangement.spacedBy(Space.md + Space.xxs)
    ) {
        HeroCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("TOTAL FROM ITEMS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(state.total, state.currencySymbol, style = MonoHero)
                Text("${state.items.size} ${if (state.items.size == 1) "item" else "items"} scanned",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Column {
            FieldLabel("Description *")
            OutlinedTextField(
                value = state.description, onValueChange = onDescriptionChange,
                leadingIcon = { Icon(Icons.Outlined.Notes, contentDescription = null) },
                singleLine = true, shape = ShapeDefault, colors = fsFieldColors(), modifier = Modifier.fillMaxWidth()
            )
        }

        if (LocalDensity.current.fontScale >= 1.3f) {
            PaidBySelector(state.members, state.paidById, onPaidByChange)
            ExpenseDateField(date = state.date, onDateChange = onDateChange)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                PaidBySelector(state.members, state.paidById, onPaidByChange, Modifier.weight(1f))
                ExpenseDateField(date = state.date, onDateChange = onDateChange, modifier = Modifier.weight(1f))
            }
        }

        Column {
            FieldLabel("Category")
            CategoryGrid(selected = state.category, onSelect = onCategoryChange)
        }

        Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            SectionLabel("Bill items · ${state.items.size}", trailing = {
                Text(formatCurrency(state.total, state.currencySymbol), style = MonoCaption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            })
            if (state.items.isNotEmpty()) {
                ProportionalAdjustmentsToggle(
                    checked = state.splitAdjustmentsProportionally,
                    adjustmentCount = state.items.count { it.isAdjustment },
                    onToggle = onProportionalToggle
                )
            }
            state.items.forEachIndexed { index, item ->
                BillItemRow(
                    item              = item,
                    index             = index,
                    members           = state.members,
                    currencySymbol    = state.currencySymbol,
                    onNameChange      = { onItemNameChange(index, it) },
                    onAmountChange    = { onItemAmountChange(index, it) },
                    onToggleMember    = { onToggleMember(index, it) },
                    onSplitModeChange = { onSplitModeChange(index, it) },
                    onWeightChange    = { memberId, v -> onWeightChange(index, memberId, v) },
                    onDiscountToggle  = { onDiscountToggle(index) },
                    proportionalMode  = state.splitAdjustmentsProportionally,
                    onAdjustmentToggle = { onAdjustmentToggle(index) },
                    onRemove          = { onRemoveItem(index) }
                )
            }
            OutlinedPillButton("Add item", onAddItem, Modifier.fillMaxWidth(), icon = Icons.Outlined.Add)
        }

        // Items vs the receipt's printed total — advisory, doesn't block save.
        state.receiptTotal?.let { printed ->
            ReceiptTotalCheck(state.total, printed, state.totalMismatch, state.currencySymbol)
        }

        if (memberTotals.values.any { it > 0.01 }) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                SectionLabel("Member summary")
                FsCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.members.forEach { member ->
                            val amount = memberTotals[member.id] ?: 0.0
                            if (amount > 0.01) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    MemberAvatar(member.name, member.avatarColor, size = 28.dp)
                                    Text(member.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text(formatCurrency(amount, state.currencySymbol), style = MonoAmount,
                                        color = MaterialTheme.fs.pending.color)
                                }
                            }
                        }
                        Hairline()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Total", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            MoneyText(state.total, state.currencySymbol)
                        }
                    }
                }
            }
        }

        state.error?.let { MessageBanner(it, MaterialTheme.fs.expense, Icons.Outlined.ErrorOutline) }
        Spacer(Modifier.height(Space.md))
    }
}

@Composable
private fun ReceiptTotalCheck(itemsTotal: Double, receiptTotal: Double, mismatch: Double?, currencySymbol: String) {
    if (mismatch == null) {
        MessageBanner(
            "Items match the receipt total ${formatCurrency(receiptTotal, currencySymbol)}.",
            MaterialTheme.fs.income, Icons.Outlined.CheckCircle
        )
        return
    }
    val diff = formatCurrency(Math.abs(mismatch), currencySymbol)
    MessageBanner(
        title = "Items don't match the receipt",
        text = "Items add up to ${formatCurrency(itemsTotal, currencySymbol)}, but the receipt total is " +
            "${formatCurrency(receiptTotal, currencySymbol)} ($diff ${if (mismatch > 0) "over" else "short"}). " +
            if (mismatch < 0) "An item, tax or charge may be missing or misread — check against the bill."
            else "A discount may be missing, or an amount was misread — check against the bill.",
        tone = MaterialTheme.fs.pending,
        icon = Icons.Outlined.WarningAmber
    )
}
