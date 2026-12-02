@file:OptIn(ExperimentalMaterial3Api::class)

package com.splitexpense.ui.screens.scan

import com.splitexpense.ui.screens.ItemFormState
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import com.splitexpense.ui.components.CategoryGrid
import com.splitexpense.ui.components.PaidBySelector
import com.splitexpense.ui.components.BillItemRow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.minimumInteractiveComponentSize
import com.splitexpense.ui.components.TapTarget
import com.splitexpense.ui.components.MinTouchTarget
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.Member
import com.splitexpense.ui.components.ApiKeyForm
import com.splitexpense.ui.screens.home.darkFieldColors
import com.splitexpense.ui.components.AdjustmentCheckbox
import com.splitexpense.ui.components.ExpenseDateField
import com.splitexpense.ui.components.ProportionalAdjustmentsToggle
import com.splitexpense.ui.components.ProportionalSplitNote
import com.splitexpense.ui.theme.*
import com.splitexpense.util.color
import com.splitexpense.util.displayName
import com.splitexpense.util.formatCurrency
import com.splitexpense.data.model.parseAmount
import com.splitexpense.data.model.sanitizeDecimalInput
import com.splitexpense.util.icon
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
    val requestBack: () -> Unit = {
        if (state.phase == ScanPhase.REVIEW) showDiscardDialog = true else onBack()
    }
    BackHandler(enabled = state.phase == ScanPhase.REVIEW) { showDiscardDialog = true }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest  = { showDiscardDialog = false },
            containerColor    = Surface2,
            titleContentColor = Text1,
            textContentColor  = Text2,
            title = { Text("Discard this bill?") },
            text  = { Text("The scanned items and everyone's assignments will be lost.") },
            confirmButton = {
                TextButton(onClick = { showDiscardDialog = false; viewModel.resetToCapture() }) {
                    Text("Discard", color = NeonRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) { Text("Keep editing", color = Text2) }
            }
        )
    }

    // Camera temp file created on IO thread to avoid main-thread disk I/O and to
    // surface IOException gracefully.  Deleted when the composable leaves composition.
    var cameraFile by remember { mutableStateOf<File?>(null) }
    val cameraUri = remember(cameraFile) {
        cameraFile?.let { FileProvider.getUriForFile(context, "${context.packageName}.provider", it) }
    }
    LaunchedEffect(Unit) {
        cameraFile = withContext(Dispatchers.IO) {
            File.createTempFile("bill_", ".jpg", context.cacheDir)
        }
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

    Box(modifier = Modifier.fillMaxSize().background(Bg)) {
        Column(modifier = Modifier.fillMaxSize()) {

            // ── App bar ───────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Surface1)
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp)
                    .padding(top = 16.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TapTarget(onClick = requestBack) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(Surface3, RoundedCornerShape(10.dp))
                            .border(1.dp, Border, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Text2, modifier = Modifier.size(20.dp))
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        when (state.phase) {
                            ScanPhase.CAPTURE    -> "Scan Bill"
                            ScanPhase.PROCESSING -> "Analyzing..."
                            ScanPhase.REVIEW     -> "Review & Assign"
                        },
                        style = MaterialTheme.typography.titleLarge, color = Text1, fontWeight = FontWeight.Bold
                    )
                    Text(
                        when (state.phase) {
                            ScanPhase.CAPTURE    -> if (state.hasApiKey) "AI-POWERED RECEIPT SCANNER" else "ONE-TIME SETUP"
                            ScanPhase.PROCESSING -> "READING YOUR BILL"
                            ScanPhase.REVIEW     -> "ASSIGN ITEMS TO MEMBERS"
                        },
                        style = MaterialTheme.typography.labelSmall, color = Text3, letterSpacing = 1.sp
                    )
                }
            }
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Border))

            // ── Content by phase ─────────────────────────────────────────────
            when (state.phase) {
                ScanPhase.CAPTURE    -> if (!state.hasApiKey) ApiKeySetupPhase(
                    error   = state.error,
                    onSaved = viewModel::saveApiKey
                ) else CapturePhase(
                    error             = state.error,
                    cameraReady       = cameraUri != null,
                    onTakePhoto       = { cameraPermission.launch(android.Manifest.permission.CAMERA) },
                    onPickGallery     = { galleryLauncher.launch("image/*") }
                )
                ScanPhase.PROCESSING -> ProcessingPhase()
                ScanPhase.REVIEW     -> ReviewPhase(
                    state     = state,
                    onDescriptionChange   = viewModel::onDescriptionChange,
                    onCategoryChange      = viewModel::onCategoryChange,
                    onPaidByChange        = viewModel::onPaidByChange,
                    onDateChange          = viewModel::onDateChange,
                    onItemNameChange      = viewModel::onItemNameChange,
                    onItemAmountChange    = viewModel::onItemAmountChange,
                    onToggleMember        = viewModel::onToggleMember,
                    onSplitModeChange     = viewModel::onItemSplitModeChange,
                    onWeightChange        = viewModel::onItemWeightChange,
                    onDiscountToggle      = viewModel::onItemDiscountToggle,
                    onAdjustmentToggle    = viewModel::onItemAdjustmentToggle,
                    onProportionalToggle  = viewModel::onToggleProportionalAdjustments,
                    onAddItem             = viewModel::addItem,
                    onRemoveItem          = viewModel::removeItem,
                    onSave                = viewModel::saveExpense
                )
            }
        }
    }
}

// ── Capture phase ─────────────────────────────────────────────────────────────

@Composable
private fun CapturePhase(
    error: String?,
    cameraReady: Boolean,
    onTakePhoto: () -> Unit,
    onPickGallery: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(100.dp)
                .background(Surface2, RoundedCornerShape(28.dp))
                .border(1.dp, Border, RoundedCornerShape(28.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.DocumentScanner, contentDescription = null,
                tint = NeonGreen, modifier = Modifier.size(48.dp))
        }

        Spacer(Modifier.height(28.dp))
        Text("Scan a receipt or bill", style = MaterialTheme.typography.titleLarge,
            color = Text1, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("AI will extract items automatically.\nRequires internet connection.",
            style = MaterialTheme.typography.bodySmall, color = Text3,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)

        Spacer(Modifier.height(40.dp))

        // Take photo button — disabled until the temp file is ready
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (cameraReady) Text1 else Surface3, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = cameraReady, role = Role.Button, onClick = onTakePhoto)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Filled.CameraAlt, contentDescription = null,
                tint = if (cameraReady) Bg else Text3, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text("Take Photo", color = if (cameraReady) Bg else Text3,
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
        }

        Spacer(Modifier.height(12.dp))

        // Gallery button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Surface2, RoundedCornerShape(14.dp))
                .border(1.dp, BorderHi, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClick = onPickGallery)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Filled.PhotoLibrary, contentDescription = null,
                tint = Text1, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text("Choose from Gallery", color = Text1, fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleSmall)
        }

        // Error
        AnimatedVisibility(visible = error != null, enter = fadeIn(), exit = fadeOut()) {
            error?.let {
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NeonRedDim, RoundedCornerShape(10.dp))
                        .border(1.dp, NeonRed.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.Error, contentDescription = null,
                        tint = NeonRed, modifier = Modifier.size(16.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = NeonRed)
                }
            }
        }
    }
}

// ── API key setup (shown instead of the capture buttons until a key is saved) ─

@Composable
private fun ApiKeySetupPhase(error: String?, onSaved: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(Surface2, RoundedCornerShape(18.dp))
                .border(1.dp, Border, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Key, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(30.dp))
        }
        Text("Set up bill scanning", style = MaterialTheme.typography.titleLarge,
            color = Text1, fontWeight = FontWeight.Bold)
        Text(
            "Scanning reads your receipts with Google's Gemini AI. It's free, but each person needs " +
                "their own key — a one-time step that takes about a minute.",
            style = MaterialTheme.typography.bodyMedium,
            color = Text2
        )
        ApiKeyForm(initialKey = "", onSaved = onSaved, externalError = error)
    }
}

// ── Processing phase ──────────────────────────────────────────────────────────

@Composable
private fun ProcessingPhase() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)) {
            CircularProgressIndicator(color = NeonGreen, strokeWidth = 3.dp,
                modifier = Modifier.size(52.dp))
            Text("Analyzing your bill...", style = MaterialTheme.typography.titleSmall,
                color = Text1, fontWeight = FontWeight.SemiBold)
            Text("This takes a few seconds", style = MaterialTheme.typography.bodySmall,
                color = Text3)
        }
    }
}

// ── Review phase ──────────────────────────────────────────────────────────────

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
    onSave: () -> Unit
) {
    val allMemberIds = remember(state.members) { state.members.map { it.id } }
    val memberTotals = remember(state.items, state.splitAdjustmentsProportionally, allMemberIds) {
        state.memberTotals(allMemberIds)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Description
        OutlinedTextField(
            value = state.description,
            onValueChange = onDescriptionChange,
            label = { Text("Description *", color = Text3) },
            singleLine = true,
            colors = darkFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )

        // Category
        SectionLabel("CATEGORY")
        CategoryGrid(selected = state.category, onSelect = onCategoryChange)

        // Paid by
        SectionLabel("PAID BY")
        PaidBySelector(members = state.members, selectedId = state.paidById, onSelect = onPaidByChange)
        ExpenseDateField(date = state.date, onDateChange = onDateChange)

        // Items
        SectionLabel("BILL ITEMS  ·  ${state.items.size} items  ·  ${formatCurrency(state.total, state.currencySymbol)}")

        if (state.items.isNotEmpty()) {
            ProportionalAdjustmentsToggle(
                checked         = state.splitAdjustmentsProportionally,
                adjustmentCount = state.items.count { it.isAdjustment },
                onToggle        = onProportionalToggle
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

        // Add item
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Surface2, RoundedCornerShape(10.dp))
                .border(1.dp, BorderHi, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = onAddItem)
                .heightIn(min = MinTouchTarget)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = NeonGreen, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add Item", color = NeonGreen, style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold)
        }

        // Items-vs-receipt-total check (advisory — doesn't block save)
        state.receiptTotal?.let { printed ->
            ReceiptTotalCheck(
                itemsTotal     = state.total,
                receiptTotal   = printed,
                mismatch       = state.totalMismatch,
                currencySymbol = state.currencySymbol
            )
        }

        // Summary
        if (memberTotals.isNotEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Border))
            SectionLabel("MEMBER SUMMARY")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Surface2, RoundedCornerShape(12.dp))
                    .border(1.dp, Border, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.members.forEach { member ->
                    val amount = memberTotals[member.id] ?: 0.0
                    if (amount > 0.01) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier.size(24.dp)
                                        .background(Color(member.avatarColor.toInt()), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(member.name.take(1).uppercase(), color = Color.White,
                                        fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                Text(member.name, color = Text1,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium)
                            }
                            Text(formatCurrency(amount, state.currencySymbol), color = AmberAccent,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold)
                        }
                    }
                }
                HorizontalDivider(color = Border)
                Row(modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("TOTAL", color = Text3, style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 1.sp)
                    Text(formatCurrency(state.total, state.currencySymbol), color = Text1,
                        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Error
        state.error?.let { err ->
            Row(
                modifier = Modifier.fillMaxWidth()
                    .background(NeonRedDim, RoundedCornerShape(8.dp))
                    .border(1.dp, NeonRed.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Error, contentDescription = null,
                    tint = NeonRed, modifier = Modifier.size(16.dp))
                Text(err, style = MaterialTheme.typography.bodySmall, color = NeonRed)
            }
        }

        // Save button
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (!state.isSaving) Text1 else Surface3)
                .clickable(enabled = !state.isSaving, role = Role.Button, onClick = onSave),
            contentAlignment = Alignment.Center
        ) {
            if (state.isSaving) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp),
                    color = NeonGreen, strokeWidth = 2.dp)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Save, contentDescription = null,
                        tint = Bg, modifier = Modifier.size(18.dp))
                    Text("Save Expense", style = MaterialTheme.typography.titleSmall,
                        color = Bg, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(32.dp))
    }
}

// ── Bill item row ─────────────────────────────────────────────────────────────


// ── Helpers ───────────────────────────────────────────────────────────────────

@Composable
private fun ReceiptTotalCheck(
    itemsTotal: Double,
    receiptTotal: Double,
    mismatch: Double?,
    currencySymbol: String
) {
    if (mismatch == null) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null,
                tint = NeonGreen, modifier = Modifier.size(14.dp))
            Text("Items match the receipt total ${formatCurrency(receiptTotal, currencySymbol)}",
                style = MaterialTheme.typography.labelMedium, color = NeonGreen)
        }
        return
    }
    val diff = formatCurrency(Math.abs(mismatch), currencySymbol)
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(AmberDim, RoundedCornerShape(8.dp))
            .border(1.dp, AmberAccent.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Filled.Warning, contentDescription = null,
            tint = AmberAccent, modifier = Modifier.size(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Items add up to ${formatCurrency(itemsTotal, currencySymbol)}, but the receipt total is " +
                    "${formatCurrency(receiptTotal, currencySymbol)} ($diff ${if (mismatch > 0) "over" else "short"}).",
                style = MaterialTheme.typography.bodySmall, color = AmberAccent
            )
            Text(
                if (mismatch < 0) "An item, tax or charge may be missing or misread — check against the bill."
                else "A discount may be missing, or an amount was misread — check against the bill.",
                style = MaterialTheme.typography.labelMedium, color = Text2
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall,
        color = Text3, letterSpacing = 1.sp,
        modifier = Modifier.padding(horizontal = 2.dp))
}


