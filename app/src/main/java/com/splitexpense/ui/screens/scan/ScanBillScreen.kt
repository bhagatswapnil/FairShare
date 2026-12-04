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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.sp
import com.splitexpense.data.model.formatMoney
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

    val p = MaterialTheme.palette
    val (title, subtitle) = when (state.phase) {
        ScanPhase.CAPTURE    -> "Scan bill" to null
        ScanPhase.PROCESSING -> "Analyzing…" to null
        ScanPhase.REVIEW     -> "Review items" to "Assign items to members"
    }

    Scaffold(
        containerColor = p.bg,
        topBar = {
            Column(Modifier.fillMaxWidth().background(p.bg).statusBarsPadding()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = requestBack) { Icon(Lucide.ArrowLeft, contentDescription = "Back", tint = p.ink) }
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = p.ink2)
                    }
                }
                when (state.phase) {
                    // H3: indeterminate 4 dp bar under the title.
                    ScanPhase.PROCESSING -> LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(4.dp).clip(ShapeFull),
                        color = p.ink, trackColor = p.line, gapSize = 0.dp
                    )
                    ScanPhase.REVIEW -> FairDivider()
                    else -> Unit
                }
            }
        },
        bottomBar = {
            if (state.phase == ScanPhase.REVIEW) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(p.bg)
                        .drawBehind { drawLine(p.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp)
                ) {
                    PillButton("Save expense", viewModel::saveExpense, Modifier.fillMaxWidth(), icon = Lucide.Check, loading = state.isSaving)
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
        ConfirmDialog(
            title = "Discard this bill?",
            body = "The scanned items and everyone's assignments will be lost.",
            confirmText = "Discard",
            dismissText = "Keep editing",
            destructive = true,
            onConfirm = { showDiscardDialog = false; viewModel.resetToCapture() },
            onDismiss = { showDiscardDialog = false }
        )
    }

    if (showKeyDialog) {
        ApiKeySheet(
            currentKey = viewModel.currentApiKey(),
            onSave = { key -> viewModel.saveApiKey(key); showKeyDialog = false },
            onDismiss = { showKeyDialog = false }
        )
    }
}

// ── H1 Capture ─────────────────────────────────────────────────────────────────────────────────

/**
 * 80 dp scan tile, "Scan a receipt or bill" (26/800) and the helper line at the top-left; Take
 * photo (ink, 56 dp) and Choose from gallery (outlined) at the bottom. "Change key" stays as a
 * small link (Settings › Gemini API key does the same).
 */
@Composable
private fun CapturePhase(
    error: String?,
    cameraReady: Boolean,
    onTakePhoto: () -> Unit,
    onPickGallery: () -> Unit,
    onChangeKey: () -> Unit,
) {
    val p = MaterialTheme.palette
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)
        ) {
            IconTile(Lucide.ScanLine, size = 80.dp, iconSize = 36.dp, shape = RoundedCornerShape(24.dp))
            Text("Scan a receipt or bill", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
            Text("AI will extract items automatically. Requires internet connection.",
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp), color = p.ink2)
            TextButton(onClick = onChangeKey, contentPadding = PaddingValues(0.dp)) {
                Text("Gemini key saved · Change", style = MaterialTheme.typography.bodySmall, color = p.action)
            }
            if (error != null) FairBanner(error, PillTone.Owe, Lucide.TriangleAlert)
        }
        Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Disabled until the camera temp file exists.
            PillButton("Take photo", onTakePhoto, Modifier.fillMaxWidth().heightIn(min = 56.dp), icon = Lucide.Camera, enabled = cameraReady)
            PillButton("Choose from gallery", onPickGallery, Modifier.fillMaxWidth().heightIn(min = 56.dp),
                style = PillStyle.Outlined, icon = Lucide.Image)
        }
    }
}

// ── H2 API key setup (instead of the capture buttons until a key is saved) ──────────────────────

@Composable
private fun ApiKeySetupPhase(error: String?, onSaved: (String) -> Unit) {
    val p = MaterialTheme.palette
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        IconTile(Lucide.Key, size = 64.dp, iconSize = 30.dp, shape = RoundedCornerShape(20.dp))
        Text("Set up bill scanning", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
        Text(API_KEY_INTRO, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp), color = p.ink2)
        ApiKeyForm(initialKey = "", onSaved = onSaved, externalError = error, stepsInCard = true)
    }
}

// ── H3 Processing ──────────────────────────────────────────────────────────────────────────────

/** "Analyzing your bill…", "This takes a few seconds", a skeleton of item rows, and what's being read. */
@Composable
private fun ProcessingPhase() {
    val p = MaterialTheme.palette
    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 20.dp).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("Analyzing your bill…", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(horizontal = 4.dp))
        Text("This takes a few seconds", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), color = p.ink2,
            modifier = Modifier.padding(horizontal = 4.dp))
        Spacer(Modifier.height(18.dp))
        FairCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp)) {
            listOf(0.55f to 0.36f, 0.46f to 0.28f, 0.63f to 0.33f, 0.5f to 0.25f).forEachIndexed { i, (a, b) ->
                if (i > 0) FairDivider()
                Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Bar(Modifier.fillMaxWidth(a).height(12.dp))
                        Bar(Modifier.fillMaxWidth(b).height(10.dp))
                    }
                    Bar(Modifier.width(64.dp - (i * 6).dp).height(12.dp))
                }
            }
        }
        Text("Reading items, prices, tax and the receipt date", style = MaterialTheme.typography.bodyMedium, color = p.ink2,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp))
    }
}

@Composable
private fun Bar(modifier: Modifier) = Box(modifier.clip(ShapeFull).background(MaterialTheme.palette.field))

// ── H4 Review & assign ─────────────────────────────────────────────────────────────────────────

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
    val p = MaterialTheme.palette
    val meId = rememberMeId(state.members)
    val allMemberIds = remember(state.members) { state.members.map { it.id } }
    val memberTotals = remember(state.items, state.splitAdjustmentsProportionally, allMemberIds) {
        state.memberTotals(allMemberIds)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.page).padding(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        FairTextField(
            value = state.description, onValueChange = onDescriptionChange, label = "Description *",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        CategoryChips(selected = state.category, onSelect = onCategoryChange, singleRow = true)

        if (LocalDensity.current.fontScale >= 1.3f) {
            PaidBySelector(state.members, state.paidById, onPaidByChange, Modifier.fillMaxWidth(), meId)
            ExpenseDateField(date = state.date, onDateChange = onDateChange)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PaidBySelector(state.members, state.paidById, onPaidByChange, Modifier.weight(1f), meId)
                ExpenseDateField(date = state.date, onDateChange = onDateChange, modifier = Modifier.weight(1f))
            }
        }

        // Items vs the receipt's printed total — advisory, doesn't block save.
        state.receiptTotal?.let { printed ->
            val mismatch = state.totalMismatch
            if (mismatch == null) {
                FairBanner("Items match the receipt total", PillTone.Owed, Lucide.Check)
            } else {
                FairBanner(
                    "Items add up to ${formatMoney(state.total, state.currencySymbol)}, but the receipt total is " +
                        "${formatMoney(printed, state.currencySymbol)} (${formatMoney(Math.abs(mismatch), state.currencySymbol)} " +
                        "${if (mismatch > 0) "over" else "short"}).",
                    PillTone.Pending, Lucide.TriangleAlert
                )
            }
        }

        BillItemsSection(
            items                = state.items,
            members              = state.members,
            currencySymbol       = state.currencySymbol,
            proportionalMode     = state.splitAdjustmentsProportionally,
            onProportionalToggle = onProportionalToggle,
            onAddItem            = onAddItem,
            onRemoveItem         = onRemoveItem,
            onItemNameChange     = onItemNameChange,
            onItemAmountChange   = onItemAmountChange,
            onToggleMember       = onToggleMember,
            onSplitModeChange    = onSplitModeChange,
            onWeightChange       = onWeightChange,
            onDiscountToggle     = onDiscountToggle,
            onAdjustmentToggle   = onAdjustmentToggle
        )

        if (memberTotals.values.any { it > 0.01 }) {
            FairCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Member summary", style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                state.members.forEach { member ->
                    val amount = memberTotals[member.id] ?: 0.0
                    if (amount > 0.01) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (member.id == meId) "${member.name} (you)" else member.name,
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(formatMoney(amount, state.currencySymbol), style = NumBody)
                        }
                    }
                }
                FairDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Total", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(formatMoney(state.total, state.currencySymbol), style = NumBody)
                }
            }
        }

        state.error?.let { FairBanner(it, PillTone.Owe, Lucide.TriangleAlert) }
    }
}
