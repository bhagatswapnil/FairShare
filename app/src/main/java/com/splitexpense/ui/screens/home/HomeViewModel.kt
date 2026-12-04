package com.splitexpense.ui.screens.home

import android.net.Uri
import androidx.lifecycle.*
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.splitexpense.SplitExpenseApplication
import com.splitexpense.data.db.entity.Group
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.model.centsToAmount
import com.splitexpense.data.model.findMe
import com.splitexpense.data.model.myBalance
import com.splitexpense.data.model.toCents
import com.splitexpense.data.repository.ExpenseRepository
import com.splitexpense.util.AppSettingsManager
import com.splitexpense.util.BackupManager
import com.splitexpense.util.currencySymbolFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

// ── UI state ───────────────────────────────────────────────────────────────────

data class HomeUiState(
    val groups: List<Group> = emptyList(),
    val groupTotals: Map<String, Double> = emptyMap(),        // groupId → total spent
    val groupMemberCounts: Map<String, Int> = emptyMap(),     // groupId → member count
    val groupMembers: Map<String, List<Member>> = emptyMap(), // groupId → member list (avatars)
    val groupPendingAmounts: Map<String, Double> = emptyMap(),// groupId → outstanding debt (settlements-adjusted)
    val groupSettledAmounts: Map<String, Double> = emptyMap(),// groupId → sum of recorded settlements
    /** The single app-wide currency. Same value for every group — see [AppSettingsManager]. */
    val currencyCode: String = "INR",
    val currencySymbol: String = "₹",
    /** The user's app-wide name (blank = not set). */
    val myName: String = "",
    /** groupId → the user's settle-up balance there (+ owed, − owes); only groups where the name matches a member. */
    val groupMyBalances: Map<String, Double> = emptyMap(),
    val isLoading: Boolean = true
) {
    /** The user's net across every group they're in (safe to sum: currency is app-wide). */
    val myNetTotal: Double get() = groupMyBalances.values.sumOf { it.toCents() }.centsToAmount()
    /** What others owe you across groups (sum of your positive group balances). */
    val myOwedTotal: Double get() = groupMyBalances.values.filter { it > 0 }.sumOf { it.toCents() }.centsToAmount()
    /** What you owe across groups, as a positive amount. */
    val myOweTotal: Double get() = -groupMyBalances.values.filter { it < 0 }.sumOf { it.toCents() }.centsToAmount()
}

/**
 * Represents the current state of a backup or restore operation.
 * Kept in a separate [StateFlow] from [HomeUiState] to avoid coupling it to the
 * complex `combine` chain that drives the group list.
 */
sealed class BackupRestoreState {
    data object Idle : BackupRestoreState()
    data object InProgress : BackupRestoreState()
    /** Backup ZIP written to local storage; [savedPath] is a human-readable location string. */
    data class BackupReady(val savedPath: String) : BackupRestoreState()
    data object RestoreComplete : BackupRestoreState()
    data class Error(val message: String) : BackupRestoreState()
}

// ── ViewModel ─────────────────────────────────────────────────────────────────

class HomeViewModel(
    private val repository: ExpenseRepository,
    private val backupManager: BackupManager,
    private val appSettingsManager: AppSettingsManager
) : ViewModel() {

    // ── Group list state ───────────────────────────────────────────────────────

    val uiState: StateFlow<HomeUiState> = combine(
        // Batch 1: static group aggregates (no computation needed)
        combine(
            repository.getAllGroups(),
            repository.getGroupExpenseTotals(),
            repository.getGroupMemberCounts()
        ) { groups, totals, counts -> Triple(groups, totals, counts) },

        // Batch 2: raw data needed for accurate pending calculation
        combine(
            repository.getAllMembers(),
            repository.getAllExpenses(),
            repository.getAllSplits()
        ) { members, expenses, splits -> Triple(members, expenses, splits) },

        // Batch 3: settlement data — amounts for progress bar + full list for pending calc
        combine(
            repository.getGroupSettledAmounts(),
            repository.getAllSettlements()
        ) { settledAmounts, allSettlements -> Pair(settledAmounts, allSettlements) },

        // Batch 4: app-wide settings — the single currency and the user's own name.
        appSettingsManager.currencyCode.combine(appSettingsManager.myName) { code, name -> code to name }

    ) { (groups, totals, counts), (allMembers, allExpenses, allSplits), (settledMap, allSettlements), (currencyCode, myName) ->

        val membersByGroup = allMembers.groupBy { it.groupId }
        val balancesByGroup = repository.mergedBalancesPerGroup(
            groups         = groups,
            allMembers     = allMembers,
            allExpenses    = allExpenses,
            allSplits      = allSplits,
            allSettlements = allSettlements.groupBy { it.groupId }
        )
        val pendingMap = balancesByGroup.mapValues { (_, b) -> b.filter { it.netBalance > 0.0 }.sumOf { it.netBalance } }
        val myBalances = balancesByGroup.mapNotNull { (groupId, b) ->
            val me = findMe(membersByGroup[groupId] ?: emptyList(), myName)
            myBalance(me, b)?.let { groupId to it.netBalance }
        }.toMap()

        HomeUiState(
            groups              = groups,
            groupTotals         = totals,
            groupMemberCounts   = counts,
            groupMembers        = membersByGroup,
            groupPendingAmounts = pendingMap,
            groupSettledAmounts = settledMap,
            currencyCode        = currencyCode,
            currencySymbol      = currencySymbolFor(currencyCode),
            myName              = myName,
            groupMyBalances     = myBalances,
            isLoading           = false
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    // ── Backup / restore state ─────────────────────────────────────────────────

    private val _backupRestoreState = MutableStateFlow<BackupRestoreState>(BackupRestoreState.Idle)
    val backupRestoreState: StateFlow<BackupRestoreState> = _backupRestoreState.asStateFlow()

    /**
     * Writes a ZIP backup of the entire DB via [BackupManager] (Downloads on API 29+) and emits
     * [BackupRestoreState.BackupReady] with the display path shown to the user.
     */
    fun createBackup() {
        if (_backupRestoreState.value is BackupRestoreState.InProgress) return
        viewModelScope.launch(Dispatchers.IO) {
            _backupRestoreState.value = BackupRestoreState.InProgress
            backupManager.createBackup().fold(
                onSuccess = { uri -> _backupRestoreState.value = BackupRestoreState.BackupReady(uri) },
                onFailure = { e  -> _backupRestoreState.value = BackupRestoreState.Error(e.message ?: "Backup failed") }
            )
        }
    }

    /**
     * Parses [uri] as a FairShare backup JSON and replaces the entire database.
     * Parsing happens before any destructive write so a corrupt file causes no data loss.
     */
    fun restoreBackup(uri: Uri) {
        if (_backupRestoreState.value is BackupRestoreState.InProgress) return
        viewModelScope.launch(Dispatchers.IO) {
            _backupRestoreState.value = BackupRestoreState.InProgress
            backupManager.restoreBackup(uri).fold(
                onSuccess = { _backupRestoreState.value = BackupRestoreState.RestoreComplete },
                onFailure = { e -> _backupRestoreState.value = BackupRestoreState.Error(e.message ?: "Restore failed") }
            )
        }
    }

    /** Call after the UI has handled a terminal backup/restore state to return to [BackupRestoreState.Idle]. */
    fun resetBackupRestoreState() { _backupRestoreState.value = BackupRestoreState.Idle }

    // ── Group actions ─────────────────────────────────────────────────────────

    fun createGroup(name: String, description: String, emoji: String) {
        // Stamp the new group with the current global currency. The column itself is no
        // longer read for display anywhere (the app-wide setting is the source of truth),
        // but keeping it populated avoids a confusing "INR" default sitting in the DB.
        val currencyCode = appSettingsManager.currencyCode.value
        viewModelScope.launch { repository.createGroup(name, description, emoji, currencyCode) }
    }

    fun deleteGroup(group: Group) {
        viewModelScope.launch { repository.deleteGroup(group) }
    }

    /** Changes the single app-wide currency. Reflected immediately on every open screen. */
    fun setCurrencyCode(code: String) = appSettingsManager.setCurrencyCode(code)

    /** Sets the user's app-wide name; every screen re-matches "you" immediately. */
    fun setMyName(name: String) = appSettingsManager.setMyName(name)

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) as SplitExpenseApplication
                HomeViewModel(app.repository, app.backupManager, app.appSettingsManager)
            }
        }
    }
}
