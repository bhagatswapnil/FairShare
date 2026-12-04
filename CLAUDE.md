# FairShare — Complete Technical Reference

**App name:** FairShare  
**Package / applicationId:** `com.splitexpense` (Gradle root project name: `SplitExpense`)  
**Version:** 1.0 (versionCode 1)  
**Platform:** Android (minSdk 26, targetSdk/compileSdk 35)  
**Language:** Kotlin 2.0.21 (JVM target 17)  
**UI:** Jetpack Compose + Material 3, "Warm paper" design (light / dark / system, optional wallpaper colours); spec in `design_handoff_fairshare_redesign/README.md`  
**Build system:** Gradle KTS + version catalog (`gradle/libs.versions.toml`) + KSP  

---

## Purpose

FairShare is an Android app for splitting shared expenses within groups (trips, flatmates, office lunches, etc.). Users create groups, add members, record dated expenses with three split modes (equal, percentage, custom amount) or as itemised bills (each line item split equally, by percentage, or by quantity), view live balances and minimum-payment debt suggestions — personalised as "you owe / you're owed" once the user sets their name — record full, partial or free-form payments, link members (e.g. couples) so they settle up as one party, export a PDF report, and back up / restore all data as a ZIP file.

The app is primarily local/offline. The one network feature is **AI bill scanning**: users can photograph a receipt and have Gemini AI parse it into line items, which are then assigned to group members. This requires the user to supply their own Gemini API key (stored in private SharedPreferences). All expense and balance data lives in the on-device Room database.

---

## Architecture

**Pattern:** MVVM + single-repository pattern (no use-cases layer).

```
UI (Compose screens)
    ↓ observes StateFlow (collectAsStateWithLifecycle)
ViewModels (androidx.lifecycle.ViewModel)
    ↓ calls suspend funs / collects Flow
ExpenseRepository  (single class, no interface)
    ↓ calls DAOs                      ↘ delegates pure math
Room DAOs → SQLite database          BalanceMath.kt (calculateBalances, mergeBalancesByAccount, simplifyDebts)
                                     Money.kt (exact-cent arithmetic, locale-safe parse/format), ItemSplitMath.kt

AppSettingsManager  ← SharedPreferences; exposes app-wide currency as StateFlow
ApiKeyManager       ← SharedPreferences; Gemini API key
BackupManager       ← reads/writes every table directly via DAOs (bypasses repository)
GeminiService (object singleton)       ← network only, called from ScanBillViewModel
    ↓ OkHttp async (suspendCancellableCoroutine)
Gemini REST API (generativelanguage.googleapis.com)
PdfExporter         ← Android PdfDocument → cache dir → FileProvider URI
```

**Key constraints:**
- One `AppDatabase` singleton (`@Volatile` + `synchronized`, thread-safe).
- `SplitExpenseApplication` holds five lazy singletons: `database`, `repository`, `apiKeyManager`, `appSettingsManager`, `backupManager`.
- ViewModels receive dependencies via `viewModelFactory { initializer { … } }` factories that read from `SplitExpenseApplication` (via `APPLICATION_KEY`). No DI framework.
  - `HomeViewModel.Factory` → `(repository, backupManager, appSettingsManager)`
  - `GroupViewModel.factory(groupId)` → `(repository, groupId, appSettingsManager)`
  - `AddExpenseViewModel.factory(groupId, expenseId?)` → `(repository, groupId, appSettingsManager, expenseId, createSavedStateHandle())`
  - `ScanBillViewModel.factory(groupId)` → `(repository, groupId, apiKeyManager, appSettingsManager, createSavedStateHandle())`
- All database calls are suspend/Flow (Room runs them off the main thread). `withTransaction` is used for any multi-step writes.
- Network calls (GeminiService) use OkHttp's `enqueue()` wrapped in `suspendCancellableCoroutine` so coroutine cancellation cancels the in-flight HTTP request.
- `AppSettingsManager.applyNightMode()` (Application.onCreate + every theme change) passes Settings › Theme to `UiModeManager.setApplicationNightMode` on Android 12+, so the system launch screen and `window_background` match the app's light/dark from the first frame (MainActivity declares `configChanges="uiMode"`, so it recomposes instead of being recreated); on 8–11 MainActivity paints the window background itself. `MainActivity` calls `setTheme(R.style.Theme_FairShare)` before `super.onCreate` (it launches with `Theme.FairShare.Splash`, whose window background is the paper colour), then `enableEdgeToEdge()` and `setContent { FairShareTheme(themeMode, dynamicColor) { AppNavigation() } }` — both read from `AppSettingsManager` (`themeMode`, `dynamicColor` StateFlows). A `DisposableEffect(dark)` re-applies `enableEdgeToEdge` so status-bar icons follow the app theme (which can differ from the system's). `Theme.FairShare`'s window background is `@color/window_background` (#F3F2F2, night #161514). Screens draw their own top bars (with `statusBarsPadding()`) inside a `Scaffold`.

---

## Project Layout

```
.
├── CLAUDE.md                              # this file
├── build.gradle.kts / settings.gradle.kts # root; settings declares rootProject "SplitExpense", include(":app")
├── gradle.properties                      # 4 GB Gradle heap, parallel + caching, AndroidX
├── gradle/libs.versions.toml              # version catalog
├── mockups/screen1-home.html, screen2-group.html   # static HTML design mockups (not shipped)
├── pdf_preview.html                       # static HTML preview of the PDF report layout (not shipped)
├── ic_launcher_background.xml             # launcher-icon source asset (not in res/)
├── store-assets/playstore-icon.png, ic_launcher-web.png   # Play Store listing images (not shipped)
└── app/
    ├── build.gradle.kts                   # signing from local.properties, APK renaming
    ├── proguard-rules.pro                 # keeps Room entities + RoomDatabase members (applied: R8 is on for release)
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml        # CAMERA + INTERNET; FileProvider `${applicationId}.provider`
        │   ├── res/values/{strings,themes,colors}.xml, res/values-night/colors.xml (window_background)
        │   ├── res/font/plus_jakarta_sans.ttf, instrument_sans.ttf, spline_sans_mono.ttf   # bundled variable fonts (OFL)
        │   ├── assets/licenses/OFL-*.txt                 # the fonts' SIL Open Font Licences
        │   ├── res/xml/file_provider_paths.xml   # <cache-path name="pdf_exports" path="."/>
        │   ├── res/mipmap-anydpi/ic_launcher(_round).xml  # adaptive icon (minSdk 26 ⇒ no legacy bitmaps)
        │   ├── res/mipmap-*/ic_launcher_foreground.webp    # adaptive-icon foreground, also drawn by SplashScreen
        │   └── java/com/splitexpense/
        │       ├── MainActivity.kt
        │       ├── SplitExpenseApplication.kt
        │       ├── data/
        │       │   ├── db/
        │       │   │   ├── AppDatabase.kt          # Room DB v10, Converters, MIGRATION_1_2 … MIGRATION_9_10, build(), ALL_MIGRATIONS
        │       │   │   ├── entity/
        │       │   │   │   ├── Group.kt
        │       │   │   │   ├── Member.kt           # nullable accountId (v7)
        │       │   │   │   ├── MemberAccount.kt    # linked-member account (v7)
        │       │   │   │   ├── Expense.kt          # SplitType + Category enums; isItemised flag
        │       │   │   │   ├── ExpenseSplit.kt
        │       │   │   │   ├── ExpenseItem.kt      # ItemSplitMode enum; split_mode + is_adjustment (v8) columns
        │       │   │   │   └── Settlement.kt
        │       │   │   └── dao/
        │       │   │       ├── GroupDao.kt
        │       │   │       ├── MemberDao.kt        # GroupMemberCount projection; setAccountId targeted UPDATE
        │       │   │       ├── MemberAccountDao.kt
        │       │   │       ├── ExpenseDao.kt       # GroupExpenseTotal projection
        │       │   │       ├── ExpenseSplitDao.kt
        │       │   │       ├── ExpenseItemDao.kt
        │       │   │       └── SettlementDao.kt    # GroupSettledAmount projection
        │       │   ├── model/
        │       │   │   ├── BalanceModels.kt        # MemberBalance (incl. memberIds), DebtTransaction
        │       │   │   ├── BalanceMath.kt          # pure calculateBalances, mergeBalancesByAccount, simplifyDebts (all in cents)
        │       │   │   ├── Money.kt                # toCents, allocateCents (largest remainder), splitEvenly, parseAmount, toAmountInput…
        │       │   │   ├── MoneyRepair.kt          # computeMoneyFixes — rounding-drift repair (MIGRATION_8_9 + restore)
        │       │   │   ├── Me.kt                   # findMe (app-wide name → member), myBalance, myExpenseImpact
        │       │   │   └── ItemSplitMath.kt        # SplittableItem, rawItemShares (single split rule), splitItemsIntoCents, proportionalAdjustmentWeights
        │       │   └── repository/
        │       │       └── ExpenseRepository.kt    # all business logic + DB access; BillItemData
        │       ├── ui/
        │       │   ├── navigation/AppNavigation.kt # NavHost, Routes object, slide transitions
        │       │   ├── screens/
        │       │   │   ├── splash/SplashScreen.kt
        │       │   │   ├── home/HomeScreen.kt, HomeViewModel.kt
        │       │   │   ├── settings/SettingsScreen.kt, SettingsSheets.kt   # Settings (B1) + Your name / Currency / Theme sheets
        │       │   │   ├── group/GroupScreen.kt (shell: top bar, header, bottom nav ⇄ pager, FAB menu, payment sheet host), GroupViewModel.kt,
        │       │   │   │         ExpensesTab.kt, MembersTab.kt, BalancesTab.kt, ChartsTab.kt, GroupDialogs.kt
        │       │   │   ├── expense/AddExpenseScreen.kt, AddExpenseViewModel.kt
        │       │   │   └── scan/ScanBillScreen.kt, ScanBillViewModel.kt
        │       │   ├── components/
        │       │   │   ├── FairKit.kt             # design-system kit (see Design System › Kit)
        │       │   │   ├── FairKitPreviews.kt     # light + dark @Previews of every kit component (also used by the debug gallery)
        │       │   │   ├── Lucide.kt              # Lucide icons (res/drawable/lc_*.xml) + Category.lucideIcon
        │       │   │   ├── Charts.kt              # ChartEntry (Double), InteractivePieChart (donut), MemberBalanceChart (diverging bars)
        │       │   │   ├── ApiKeyDialog.kt         # ApiKeyForm (verify-before-save key entry) + ApiKeySheet (ApiKeyDialog = alias)
        │       │   │   ├── AdjustmentControls.kt  # ProportionalAdjustmentsToggle (checkbox tile), ProportionalSplitNote
        │       │   │   ├── BillItemsSection.kt    # shared bill items: one card per item, open editor or one-line summary, DashedAddButton
        │       │   │   ├── ExpenseFormFields.kt   # PaidBySelector, CategoryChips, FormLabel, IndexCircle, rememberMeId
        │       │   │   ├── TapTarget.kt           # TapTarget (≥ 48 dp tappable area around a small visual) + MinTouchTarget
        │       │   │   └── ExpenseDateField.kt    # "DATE" field + DatePickerDialog (future days blocked), expenseDateLabel
        │       │   └── theme/Color.kt (FairPalette + MoneyColors, schemeFor, dynamic harmonise), Type.kt (Archivo, Num* styles), Shape.kt (Radius, Space, Motion), Theme.kt (ThemeMode)
        │       └── util/
        │           ├── CategoryExtensions.kt      # displayName/icon/color, formatCurrency, avatarPalette, nameToAvatarColor
        │           ├── Currencies.kt              # CurrencyOption, SUPPORTED_CURRENCIES, currencySymbolFor
        │           ├── AppSettingsManager.kt      # app-wide currency, your name, theme mode, wallpaper colours (StateFlows)
        │           ├── ApiKeyManager.kt           # Gemini API key persistence
        │           ├── ExpenseDates.kt            # picker UTC-midnight ↔ local day (pickerMillisFor, withPickedDay), receiptDateMillis
        │           ├── BackupManager.kt           # ZIP/JSON backup + restore of all 7 tables
        │           ├── GeminiService.kt           # OkHttp → Gemini REST; model fallback chain
        │           └── PdfExporter.kt             # A4 report renderer
        └── test/java/com/splitexpense/data/model/
            ├── AccountMergeTest.kt                # JUnit 4 tests for BalanceMath
            ├── MoneyTest.kt, ItemSplitCentsTest.kt, MoneyRepairTest.kt   # exact-cent money math
            (+ ui/screens/scan/ProportionalAdjustmentsTest.kt, ui/screens/expense/AddExpenseProportionalTest.kt)
```

---

## Database Schema

**DB name:** `split_expense_db`  **Version:** 10  **`exportSchema = true`** — Room writes each version's schema to `app/schemas/` (checked in; v9 onward)

`Converters` stores `Category` and `SplitType` as their enum `name`. `ExpenseItem.splitMode` is a plain `String` (not converted) holding an `ItemSplitMode` name.

### `groups`
| Column | Type | Notes |
|---|---|---|
| id | TEXT PK | UUID |
| name | TEXT | |
| description | TEXT | default "" |
| emoji | TEXT | default "💰" |
| createdAt | INTEGER | epoch ms; list order is `createdAt DESC` |
| currencyCode | TEXT | added v5, default `'INR'`. **Vestigial** — currency is now app-wide (`AppSettingsManager`). New groups are stamped with the current app currency, but nothing reads this column for display except `PdfExporter`'s default-parameter fallback. |

### `members`
| Column | Type | Notes |
|---|---|---|
| id | TEXT PK | UUID |
| groupId | TEXT | FK → groups.id ON DELETE CASCADE; indexed |
| name | TEXT | DAO returns members ordered `name ASC` (this order defines the linked-account representative) |
| email | TEXT | default "" |
| avatarColor | INTEGER (Long) | ARGB; set from `nameToAvatarColor(name)` when added via UI. Entity default `0xFF6200EE` |
| accountId | TEXT NULL | → `member_accounts.id` (added v7 via ALTER). **No FK constraint** — kept consistent by the repository. Null = solo |

### `member_accounts` *(v7)*
| Column | Type | Notes |
|---|---|---|
| id | TEXT PK | UUID |
| groupId | TEXT | FK → groups.id ON DELETE CASCADE; index `index_member_accounts_groupId` |
| name | TEXT | custom account name, e.g. "The Bhagats"; DAO orders `name ASC` |

### `expenses`
| Column | Type | Notes |
|---|---|---|
| id | TEXT PK | UUID |
| groupId | TEXT | FK → groups.id ON DELETE CASCADE; indexed |
| description | TEXT | |
| amount | REAL | Whole cents. Standard path: always > 0 (ViewModel). Itemised path: `sum(item.amount)` (each item rounded to cents first), validated only as `abs(total) ≥ 0.01` (discount items are negative) |
| paidById | TEXT | member id — **no FK constraint** (intentional: historical record survives member deletion) |
| category | TEXT | `Category` enum name |
| splitType | TEXT | `SplitType` enum name; itemised expenses are always `AMOUNT` |
| date | INTEGER | epoch ms — user-chosen day (DatePicker; defaults to now, scans default to the receipt's printed date) at the original time of day; list order is `date DESC` |
| notes | TEXT | default "" — not exposed in any UI |
| isItemised | INTEGER | 0/1 boolean (added v4). True when saved via an items path (scan or AddExpense bill items) |

### `expense_splits`
| Column | Type | Notes |
|---|---|---|
| id | TEXT PK | UUID (regenerated on every edit — splits are wiped and re-inserted) |
| expenseId | TEXT | FK → expenses.id ON DELETE CASCADE; indexed |
| memberId | TEXT | FK → members.id ON DELETE CASCADE; indexed |
| amount | REAL | whole cents; an expense's splits sum **exactly** to its amount (largest-remainder allocation) |
| percentage | REAL | set for PERCENTAGE splits only (`splitCents / amountCents * 100`); 0.0 for EQUAL/AMOUNT/itemised |

### `expense_items` *(v3)*
| Column | Type | Notes |
|---|---|---|
| id | TEXT PK | UUID (stable — preserved across edits for upsert identity) |
| expenseId | TEXT | FK → expenses.id ON DELETE CASCADE; index `index_expense_items_expenseId` |
| name | TEXT | item label |
| amount | REAL | item **total** in whole cents (for QUANTITY = unit price × total qty, rounded). Negative for discount items |
| split_mode | TEXT | added v6, default `'EQUAL'`. Kotlin property `splitMode`. One of `EQUAL` / `PERCENTAGE` / `QUANTITY` |
| is_adjustment | INTEGER | added v8, default `0`. Kotlin `isAdjustment: Boolean` (`@ColumnInfo(defaultValue = "0")`). Tax / fee / discount / round-off line. When split proportionally the row is stored as `PERCENTAGE` with the derived weights; the flag lets edit mode re-derive them |

Who shares each item lives in `expense_item_shares` (below). Until v10 it was a JSON blob in an `assignedMemberIds` column, decoded in three places; `legacyItemShares()` (`data/model/LegacyItemAssignments.kt`) still converts that format for `MIGRATION_9_10` and version-1 backups.

Item rows are read `ORDER BY rowid ASC` (insertion order).

### `expense_item_shares` *(v10)*
| Column | Type | Notes |
|---|---|---|
| itemId | TEXT | PK part; FK → expense_items.id ON DELETE CASCADE; index `index_expense_item_shares_itemId` |
| memberId | TEXT | PK part; FK → members.id ON DELETE CASCADE; index `index_expense_item_shares_memberId` |
| weight | REAL | by the item's `split_mode` — EQUAL: 1.0 per member sharing it (always explicit: an empty selection is resolved to all group members on save, so there's no "empty = everyone" in storage); PERCENTAGE: the percentage (normalised by the actual sum); QUANTITY: unit count |

Entity `ExpenseItemShare`, DAO `ExpenseItemShareDao` (`getSharesForGroup` Flow / `…Once`, `getSharesForExpenseOnce`, `getAllSharesOnce`, `insertShares`, `deleteSharesForExpense`). Item labels on the expense card and in the PDF come from `itemShareLabel()` (`util/ItemShareLabels.kt`): "Everyone" / "Asha, Bilal" / "Asha 60% · Bilal 40%" (percentages scaled by their actual total) / "Asha ×2".

### `settlements`
| Column | Type | Notes |
|---|---|---|
| id | TEXT PK | UUID |
| groupId | TEXT | FK → groups.id ON DELETE CASCADE; index `index_settlements_groupId` |
| fromId | TEXT | member who paid — **no FK constraint**. For a linked account, the representative member |
| toId | TEXT | member who received — **no FK constraint** |
| fromName | TEXT | denormalized snapshot at record time (account name for linked accounts) |
| toName | TEXT | denormalized snapshot at record time |
| amount | REAL | |
| date | INTEGER | epoch ms; list order is `date DESC` |

**FK gap (known, intentional):** `Settlement.fromId`/`toId` have no FK to `members`. Enforced at application layer only. `calculateBalances` skips orphaned IDs defensively.

### Migrations
| From → To | Change |
|---|---|
| v1 → v2 | Creates `settlements` table + `index_settlements_groupId` |
| v2 → v3 | Creates `expense_items` table + index |
| v3 → v4 | Adds `isItemised INTEGER NOT NULL DEFAULT 0` to `expenses`; backfills to 1 for any expense already having rows in `expense_items` |
| v4 → v5 | Adds `currencyCode TEXT NOT NULL DEFAULT 'INR'` to `groups` |
| v5 → v6 | Adds `split_mode TEXT NOT NULL DEFAULT 'EQUAL'` to `expense_items` |
| v6 → v7 | Creates `member_accounts` table + index; adds nullable `accountId TEXT` to `members` |
| v7 → v8 | Adds `is_adjustment INTEGER NOT NULL DEFAULT 0` to `expense_items` |
| v8 → v9 | **Data only, no schema change.** `computeMoneyFixes` rounds every amount to cents, sets itemised expense amounts to the sum of their rounded items, and removes split rounding drift (≤ 1 cent per split, nudged largest split first). Larger gaps are left alone |
| v9 → v10 | Moves item assignments from the `expense_items.assignedMemberIds` JSON column into the new `expense_item_shares` table (`legacyItemShares`: legacy `[]` → every group member, deleted members dropped). Reads the JSON first, rebuilds `expense_items` without the column (SQLite < 3.35 on Android 8–11 can't DROP COLUMN), then creates the shares table — in that order so dropping the old items table can't cascade into it |

All nine migrations are in `AppDatabase.ALL_MIGRATIONS`, used by `AppDatabase.build()` (which `getInstance()` and the migration tests both call). There is no `fallbackToDestructiveMigration`, so a missing migration crashes on open. Any new column with a default must use `@ColumnInfo(defaultValue = …)` (or match the migration SQL) or Room's schema validation will fail.

### DAO summary
| DAO | Notable methods |
|---|---|
| `GroupDao` | `getAllGroups()` Flow, `getGroupById(id)` Flow<Group?>, `getAllGroupsOnce()`, `deleteAllGroups()` (cascades everything — used by restore), insert(REPLACE)/update/delete |
| `MemberDao` | `getMembersForGroup`, `getAllMembers`, `getAllMembersOnce`, `getGroupMemberCounts()` → `GroupMemberCount`, `insertMember` (REPLACE — **insert only**), `setAccountId(ids, accountId)`, `getMembersInAccount(accountId)`, delete |
| `MemberAccountDao` | `getAccountsForGroup` Flow, `getAllAccountsOnce`, `getAccountById`, insert(REPLACE)/update/delete |
| `ExpenseDao` | `getExpensesForGroup`, `getExpenseById`, `getGroupExpenseTotals()` → `GroupExpenseTotal`, `getAllExpenses` Flow, `getAllExpensesOnce`, insert(REPLACE)/update/delete |
| `ExpenseSplitDao` | `getSplitsForExpenseOnce`, `getSplitsForGroup(Once)` (JOIN on expenses.groupId), `getAllSplits` Flow, `getAllSplitsOnce`, `insertSplits` (REPLACE), `deleteSplitsForExpense` |
| `ExpenseItemDao` | `getItemsForExpenseOnce`, `getItemsForGroup(Once)` (JOIN), `getAllItemsOnce`, `insertItems` (REPLACE = upsert), `deleteItemsForExpense`, `deleteItemsByIds` |
| `SettlementDao` | `getSettlementsForGroup`, `getGroupSettledAmounts()` → `GroupSettledAmount`, `getAllSettlements` Flow, `getAllSettlementsOnce`, insert(REPLACE)/delete |

The `*Once` / `getAll*Once` variants exist for one-shot reads (PDF export, edit-mode load, backup).

---

## Enums

```kotlin
// entity/Expense.kt
enum class SplitType { EQUAL, PERCENTAGE, AMOUNT }

enum class Category {
    FOOD, GROCERIES, TRAVEL, STAY, UTILITIES, ENTERTAINMENT, SHOPPING, HEALTH, DRINKS, BEVERAGES, OTHER
}

// entity/ExpenseItem.kt — how one line item's cost is divided among its members
enum class ItemSplitMode { EQUAL, PERCENTAGE, QUANTITY }
```

`Category` has **11** values (stored by name, so adding one needs no migration; an unknown name in an older app's restore falls back to OTHER). Labels: DRINKS = "Drinks & Bar", BEVERAGES = "Coffee & Juice". `Category` extension functions live in `CategoryExtensions.kt`:
- `displayName(): String`
- `icon(): ImageVector` (Restaurant, LocalGroceryStore, Flight, Hotel, Lightbulb, Movie, ShoppingCart, Favorite, LocalBar, Coffee, Category); the UI uses `Category.lucideIcon` (Lucide.kt: … ShoppingBasket for GROCERIES, Bed for STAY)
- `color(): Color` — unique colour per category for charts

Adding a `Category` requires updating `displayName`/`icon`/`color`/`lucideIcon` (the PDF reuses `color()`), and (if Gemini should return it) the prompt in `GeminiService`.

---

## Data Models

```kotlin
// data/model/BalanceModels.kt
data class MemberBalance(
    val memberId: String,      // for a merged account: the representative member
    val memberName: String,    // for a merged account: the account name
    val avatarColor: Long,
    val netBalance: Double,    // positive = owed money; negative = owes money
    val memberIds: List<String> = listOf(memberId)  // every member this balance covers
)

data class DebtTransaction(
    val fromId: String,    // debtor
    val fromName: String,
    val toId: String,      // creditor
    val toName: String,
    val amount: Double
)

// data/repository/ExpenseRepository.kt — passed to addExpenseWithItems / updateExpenseWithItems
data class BillItemData(
    val id: String = UUID.randomUUID().toString(),  // stable ID for upsert
    val name: String,
    val amount: Double,                             // item TOTAL (unit × qty for QUANTITY); negative = discount
    val assignedMemberIds: List<String>,            // EQUAL only; empty = all group members
    val splitMode: ItemSplitMode = ItemSplitMode.EQUAL,
    val memberWeights: Map<String, Double> = emptyMap(),  // PERCENTAGE: id→pct; QUANTITY: id→units
    val isAdjustment: Boolean = false                     // tax/fee/discount line → expense_items.is_adjustment
)

// util/GeminiService.kt
data class ParsedBillItem(val name: String, val amount: Double, val isAdjustment: Boolean = false)  // tax/fee/discount/round-off
data class ParsedBill(val description: String, val total: Double, val printedTotal: Double?, val category: Category, val items: List<ParsedBillItem>)

// util/Currencies.kt
data class CurrencyOption(val code: String, val symbol: String, val label: String)

// ui/components/Charts.kt
data class ChartEntry(val label: String, val value: Double, val color: Color)
```

---

## Repository — Key Business Logic

File: `data/repository/ExpenseRepository.kt`

### Groups
- `getAllGroups()`, `getGroupById(id)`.
- `getGroupExpenseTotals()` / `getGroupMemberCounts()` / `getGroupSettledAmounts()` — SQL `GROUP BY` projections mapped to `Map<groupId, …>`.
- `createGroup(name, description, emoji, currencyCode = "INR")`, `updateGroup`, `deleteGroup` (FK cascade removes members, accounts, expenses, splits, items, settlements).

### Members
- `addMember(groupId, name, email, avatarColor)` — insert with fresh UUID.
- `deleteMember(member)` — **one transaction**: deletes the member; if they were in an account and fewer than 2 members remain in it, the remaining member is set back to solo and the account row is deleted.

### Linked accounts (`linkMembers` / `renameAccount` / `unlinkAccount`)
Two or more members can be linked into a named `MemberAccount` (e.g. a couple). Each member still gets their own split share; only settle-up is combined.
- `linkMembers(groupId, name, memberIds)` — `require(memberIds.size >= 2)` and non-blank name; inserts the account and calls `setAccountId` in one transaction.
- `renameAccount(account, newName)` — single `@Update` on the account row.
- `unlinkAccount(account)` — one transaction: clears `accountId` on every member in it, deletes the account.
- `mergeBalancesByAccount(members, balances, accountNames)` (pure, `BalanceMath.kt`) folds linked members into one `MemberBalance` whose `memberId` is the **representative** (first linked member in `members` order = name ASC) and whose `memberIds` lists all of them. Name = `accountNames[accountId]` falling back to `"A & B"`. An accountId held by < 2 members is treated as solo. Output order follows `members`.
- `simplifyDebts` is fed merged balances, so a `DebtTransaction` from an account carries the representative id and the account name. Settlements are recorded against the representative; because the merge sums all linked members, the account total is correct regardless of which linked member holds a settlement.

### `addExpense` / `updateExpense` / `deleteExpense`
Standard expense paths, all wrapped in `db.withTransaction {}`. `splits` is a `List<Pair<memberId, amount>>` that should already sum to the amount in whole cents (the ViewModel builds it with `splitEvenly` / `allocateByWeight`); `standardSplitRows` converts to cents and `reconcileToTotal` fixes drift of ≤ 1 cent per split (larger mismatches throw). `percentage` is filled for PERCENTAGE only.
- `updateExpense` updates the row with **`isItemised = false` forced**, wipes and re-inserts splits, and calls `deleteItemsForExpense` — so converting an itemised expense back to a regular one is clean.
- `deleteExpense` explicitly deletes splits then the expense (items cascade).

### `addExpenseWithItems(groupId, description, paidById, category, items, allMemberIds)`
Creates an itemised expense in one transaction:
1. Inserts an `Expense` with `splitType = AMOUNT`, `isItemised = true`, `amount = sum(item.amount)`.
2. `splitItemsIntoCents` (pure, `ItemSplitMath.kt`): rounds each item to cents, accumulates **unrounded** per-member shares across all items via `rawItemShares`, then allocates the exact item total by largest remainder — so splits sum exactly to `expense.amount`. Throws `IllegalArgumentException("Assign at least one person to \"<item>\"")` if an item has nobody to split among.
3. Inserts `ExpenseItem` rows (`id = item.id`, `splitMode = item.splitMode.name`), then their `ExpenseItemShare` rows (`toShares`: EQUAL → weight 1.0 per assignee, empty resolved to all members; PERCENTAGE / QUANTITY → positive weights). `updateExpenseWithItems` upserts the items, then `deleteSharesForExpense` and re-inserts all shares (an item's member list may have shrunk).

### `updateExpenseWithItems(expense, items, deletedItemIds, allMemberIds)`
Updates an itemised expense in one transaction:
- Expense row is updated with `amount = sum(items)`, `splitType = AMOUNT`, `isItemised = true`.
- Splits are wiped and recomputed from the new item assignments (same rounding rule).
- Only `deletedItemIds` are DELETEd from `expense_items` (items explicitly removed by the user).
- All current `items` are upserted via `insertItems` (`OnConflictStrategy.REPLACE`).

### Item split rule (`rawItemShares` in `ItemSplitMath.kt` — the single implementation, used by the repository and the forms)
| Mode | Per-member share |
|---|---|
| EQUAL | `amount / assignees.size`, where `assignees = assignedMemberIds.ifEmpty { allMemberIds }` |
| PERCENTAGE | `amount * pct / sum(pct)` for each weight > 0 — **normalised by the actual sum**, so weights need not total exactly 100 |
| QUANTITY | `amount * qty / sum(qty)` for each weight > 0 |

An item with a zero/negative weight sum has nobody to split among: `splitItemsIntoCents` rejects it and both ViewModels block save with `hasShareholders`. Negative (discount) items reduce the shares of the members they are assigned to.

`serializeItemAssignments(item, allMemberIds)` — EQUAL → JSON string array of resolved assignees; PERCENTAGE/QUANTITY → JSON array of `{"id","w"}` for weights > 0.

### Splits / items / settlements accessors
`getSplitsForGroup`, `getAllSplits`, `getSplitsForGroupOnce`, `getSplitsForExpenseOnce`, `getItemsForGroup`, `getItemsForExpenseOnce`, `getItemsForGroupOnce`, `getSettlementsForGroup`, `getAllSettlements`, `addSettlement(groupId, fromId, toId, fromName, toName, amount, date = now)` (amount rounded to cents), `deleteSettlement`. `addExpense` / `addExpenseWithItems` also take `date` (default now); updates carry it in the `Expense` copy.

### `calculateBalances(members, expenses, splits, settlements)`
Repository method delegates to the pure function in `BalanceMath.kt`. Builds `net: MutableMap<String, Long>` (cents) seeded **only from the `members` list**. Each step uses `if (id in net)` guards — orphaned IDs from deleted members are silently skipped rather than creating phantom map keys.

```
net formula per member:
  + amount for each expense where paidById == member.id
  - amount for each split where memberId == member.id
  + amount for each settlement where fromId == member.id (paid out)
  - amount for each settlement where toId == member.id   (received)
```

Positive `netBalance` → member is owed money. Negative → member owes money. Always per member — account folding happens afterwards.

### `simplifyDebts(balances)`
Pure function in `BalanceMath.kt`. Greedy: each iteration pairs the **largest creditor** (max net) with the **largest debtor** (min net), transfers `min(credit, -debt)`, and repeats — all in whole cents, so every `DebtTransaction.amount` is cent-exact. Stops when no creditor or debtor is left (no epsilon). Loop bound is N² (N = balance count).

### `categorySpending(expenses, splits, memberId?)`
Returns `Map<Category, Double>`. `memberId == null` → group totals by expense amount; non-null → per-member split amounts. (GroupViewModel only uses the `null` form.)

### `mergedBalancesPerGroup(groups, allMembers, allExpenses, allSplits, allSettlements)`
Called from `HomeViewModel`. Groups splits by their expense's group in one pass, then `mergeBalancesByAccount(calculateBalances(...))` per group. The view model derives each group's pending (sum of positive merged balances) and the user's own balance (`myBalance(findMe(...))`) from it.

---

## ViewModels

### `HomeViewModel`
- **State:** `HomeUiState` — `groups`, `groupTotals`, `groupMemberCounts`, `groupMembers` (groupId → members, for avatars), `groupPendingAmounts`, `groupSettledAmounts`, `currencyCode`, `currencySymbol`, `myName`, `groupMyBalances` (groupId → the user's merged balance, only where their name matches a member), `isLoading`; computed `myNetTotal`.
- **Flows:** an outer 4-arg `combine` of: (1) groups + totals + counts, (2) all members + all expenses + all splits, (3) settled amounts + all settlements, (4) `appSettingsManager.currencyCode`.
- **stateIn:** `SharingStarted.WhileSubscribed(5_000)`.
- **Backup/restore:** separate `backupRestoreState: StateFlow<BackupRestoreState>` (`Idle` / `InProgress` / `BackupReady(savedPath)` / `RestoreComplete` / `Error(message)`). `createBackup()` and `restoreBackup(uri)` run on `Dispatchers.IO` and are no-ops while `InProgress`. `resetBackupRestoreState()` returns to `Idle`.
- **Actions:** `createGroup(name, description, emoji)` (stamps the current app currency), `deleteGroup(group)`, `setCurrencyCode(code)`.

### `GroupViewModel`
- **State:** `GroupUiState` — `group`, `members`, `expenses`, `balances` (per member), `accountBalances` (account-merged), `accounts`, `simplifiedDebts` (from `accountBalances`), `categorySpending`, `totalExpense`, `settlements`, `membersWithExpenses`, `splitCountByExpenseId`, `splitsByExpenseId`, `expenseItemsByExpenseId`, `currencySymbol`, `myName`, `isLoading`, `isExporting`, `exportUri`, `exportError`, `groupDeleted`; computed `me` (`findMe(members, myName)`) and `myBalance` (the merged balance covering `me`).
- **Three coroutines in `init`:**
  1. **Items coroutine** — collects `repository.getItemsForGroup(groupId)` and writes `expenseItemsByExpenseId` via `_uiState.update`.
  2. **Currency coroutine** — collects `appSettingsManager.currencyCode` and writes `currencySymbol` via `_uiState.update`.
  3. **Combine coroutine** — `combine(group, members⨯accounts, expenses, splits, settlements)` (members and accounts are pre-combined into a `Pair` to stay within the 5-arg typed `combine`). Computes balances, `accountBalances`, debts, `membersWithExpenses`, etc. Its collect uses `_uiState.update { current -> newState.copy(expenseItemsByExpenseId = current.expenseItemsByExpenseId, currencySymbol = current.currencySymbol) }`.
- **`membersWithExpenses: Set<String>`** — union of expense `paidById`, split `memberId`, settlement `fromId`/`toId`. Members in this set show a lock icon and cannot be deleted.
- **`isSettling: Boolean`** — private flag gates `recordPayment` against double-taps (reset in `finally`).
- **Actions:** `deleteGroup()` (sets `groupDeleted`, screen pops), `editGroup(name, description, emoji)` (trims; blank emoji → "💰"; currency untouched), `addMember`, `deleteMember`, `linkMembers(name, ids)` (ignored if < 2 ids or blank name), `renameAccount`, `unlinkAccount`, `deleteExpense`, `recordPayment(fromId, fromName, toId, toName, amount, date)` (ignored if from == to or amount ≤ 0), `deleteSettlement` (undo), `exportPdf(context)`, `clearExportState()`.
- **Export flow:** `exportPdf` re-fetches splits AND items from DB on `Dispatchers.IO`, passes `state.accountBalances` / `state.simplifiedDebts` / `state.settlements` and the live `currencySymbol` to `PdfExporter`. Result lands in `exportUri` (screen launches a share chooser) or `exportError` (dialog).

### `AddExpenseViewModel`
- **State:** `AddExpenseUiState` — `members`, `description`, `amount`, `paidById`, `category` (default OTHER), `splitType`, `selectedMemberIds`, `customSplits`, `expenseItems: List<ExpenseItemState>`, `currencySymbol`, `isInitializing`, `isLoading`, `error`, `saved`; computed `itemsTotal`.
- **`ItemFormState`** (`ui/screens/ItemFormState.kt`, shared with Scan Bill — both screens used to keep identical copies) — `id` (fresh UUID by default; DB id in edit mode), `name`, `amount: String` (EQUAL/PERCENTAGE: total; **QUANTITY: unit price**), `splitMode`, `assignedMemberIds: Set<String>` (EQUAL), `memberWeights: Map<String, String>` (PERCENTAGE pct / QUANTITY qty), `isDiscount`, `isAdjustment`. `parsedAmount` = total (unit × Σqty for QUANTITY), negated when `isDiscount`. Implements `SplittableItem` (as does `BillItemState`).
- **Proportional adjustments** — `AddExpenseUiState.splitAdjustmentsProportionally` (default `true`), `isProportionalActive`, `effectiveItems(allMemberIds)`: same semantics as the scan screen (adjustment items → PERCENTAGE weighted by `proportionalAdjustmentWeights`). Item-driven save uses `effectiveItems` and passes `isAdjustment` to `BillItemData`. **Edit-mode load** infers the toggle: on if there are no adjustment items or any adjustment item is stored as PERCENTAGE, off if all are EQUAL; when on, adjustment rows are reset to EQUAL/everyone (amount = |total|) so their weights are re-derived from the current items.
- **Process-death survival:** the form is snapshotted as JSON (`encodeAddExpenseForm` in `ui/screens/FormStateJson.kt`, incl. `originalItemIds` / `pendingItemDeletes`) into `SavedStateHandle["add_expense_form"]` on every change — never while `isInitializing` or after `saved`. On init a snapshot is restored before anything else; in edit mode the loader then only re-fetches `originalExpense` and leaves the restored form alone. **Add any new form field to the codec.**
- **`hasUnsavedChanges()`** — add mode: description / amount / items / custom splits entered; edit mode: form differs from the snapshot taken right after loading (`SavedStateHandle["add_expense_loaded"]`). The screen's `BackHandler` and app-bar back show "Discard this expense?" / "Discard changes?" when true.
- **Init (3 coroutines):** currency collector; members collector (defaults `paidById` to the first member and, in add mode, selects all members); and in edit mode the expense/splits/items loader.
- **Edit-mode loader:** if `getExpenseById` returns null, clears `isInitializing` and shows "Expense not found — it may have been deleted." Otherwise loads splits and (only when `isItemised`) items in parallel with `async`. Items are converted back to form state: negative amount → `isDiscount = true` + absolute value; QUANTITY total is converted back to unit price (`total / Σqty`). Waits at least `MIN_INIT_MS = 300` ms before clearing `isInitializing` to avoid a spinner flash.
- **`originalItemIds`** — item IDs that came from the DB. **`pendingItemDeletes`** — DB-backed IDs removed in this session; snapshotted and cleared before the save coroutine, restored on failure.
- **Item actions:** `onAddItem`, `onRemoveItem` (removing the last item pre-fills `amount` with the previous items total), `onItemNameChange`, `onItemAmountChange`, `onItemToggleMember`, `onItemSplitModeChange` (resets assignments and weights), `onItemWeightChange`, `onItemDiscountToggle`, `onItemAdjustmentToggle`, `onToggleProportionalAdjustments`.
- **Validation order (common):** description blank → paidById empty → `isEditing && originalExpense == null`.
- **Item-driven save** (`expenseItems.isNotEmpty()`): any item name blank → any `abs(parsedAmount) < 0.01` ("All item amounts must be non-zero") → `abs(total) < 0.01` → any item with nobody to split among (`hasShareholders`). Then `updateExpenseWithItems` (edit) or `addExpenseWithItems` (add). Percentage-weight sums are **not** validated here (UI only shows a hint).
- **Standard save** (`expenseItems.isEmpty()`): amount parses (`parseAmount`) → amount > 0 cents → at least one included member (`splitIncludedIds`: Equal = picked members, none = everyone; % / Amount = members with a value > 0) → per split type, all in whole cents that sum exactly to the total: EQUAL (`splitEvenly`; spare cents go to the first selected members in member order, e.g. 100 / 3 → 33.34, 33.33, 33.33), PERCENTAGE (sum within 0.01 of 100, every pct > 0, `allocateByWeight`, each share ≥ 1 cent), AMOUNT (each ≥ 1 cent, sum **exactly** equal to the total). Then `updateExpense` or `addExpense`.
- **Text ↔ number:** inputs go through `sanitizeDecimalInput`, which accepts "." or "," and returns the text **unchanged** (rewriting it under the keyboard makes the IME resync and drop fast keystrokes), so form strings may contain ","; parsing always goes through `parseAmount`, and edit-mode prefills through `toAmountInput` / `toWeightInput`. Never use `"%.2f".format(x)` (device locale → "100,00") or `toDoubleOrNull()` for form values.
- **`ItemFormState.loadedTotal`** — QUANTITY rows loaded in edit mode keep the exact stored total, because the unit price shown (total ÷ Σqty, 2 dp) can't always reproduce it (100 / 3 → 33.33 × 3 = 99.99). `parsedAmount` uses it until the price, quantities or split mode are edited.

### `ScanBillViewModel`
- **State:** `ScanBillUiState` — `phase` (`ScanPhase.CAPTURE` / `PROCESSING` / `REVIEW`), `members`, `isProcessing`, `error`, `description`, `category` (default FOOD), `paidById`, `items: List<BillItemState>`, `isSaving`, `saved`, `hasApiKey` (initialised from `ApiKeyManager`; false → capture phase shows the key setup panel), `currencySymbol`; computed `total` and `memberTotals(allMemberIds)`.
- Items are the shared **`ItemFormState`** (see AddExpenseViewModel). `effectiveItems` in both UI states delegates to the shared `List<ItemFormState>.withProportionalAdjustments()`.
- **`ItemFormState.isAdjustment`** — tax / fee / discount / round-off line (from Gemini's `type`, user-toggleable).
- **`splitAdjustmentsProportionally`** (default `true`) — when on and any item `isAdjustment`, **`effectiveItems(allMemberIds)`** turns each adjustment item into a `PERCENTAGE` item whose weights (`proportionalAdjustmentWeights`) are every member's percentage share of the regular (non-adjustment) items (rounded to 2 dp; amount = `|parsedAmount|`, so QUANTITY rows convert correctly; `isDiscount` kept). Falls back to the item's own split if no member has a positive regular share. Purely local — no extra Gemini call (saved as ordinary PERCENTAGE items plus the `is_adjustment` flag, so Group screen / PDF / edit show `Name 80%`). `saveExpense` saves `effectiveItems`.
- **`memberTotals`** — `previewItemShares(effectiveItems)`: the same `splitItemsIntoCents` the repository runs, so the summary matches the saved splits to the cent (falls back to unrounded `itemShares` while an item has nobody assigned).
- **`receiptTotal`** — grand total printed on the receipt (`ParsedBill.printedTotal`), cleared by `resetToCapture`. **`totalMismatch`** = `total − receiptTotal` rounded to cents, or null when absent / equal.
- **Flow:** `processImage(uri, context)` (no-op while `isProcessing`; with no key it just sets `hasApiKey = false` — a safety net, since the capture buttons are hidden without a key) sets PROCESSING, then runs `readAndCompressImage` on `Dispatchers.IO` (bounds-only decode → power-of-two `inSampleSize`, applies EXIF rotation, scales longest side to `MAX_IMAGE_DIM = 1600`, JPEG 85; catches `Throwable` incl. OOM → back to CAPTURE with error) → `doProcessImage`. `saveApiKey(key)` (called by the setup panel after Google accepted the key) persists it and sets `hasApiKey = true`. `doProcessImage` sets PROCESSING, calls `GeminiService.parseReceipt`, and on success fills description/category/items (negative amounts → `isDiscount`); on failure returns to CAPTURE with the error — and a `GeminiAuthException` (key rejected) also clears the stored key and sets `hasApiKey = false`, so the user lands on the setup panel to paste a new key.
- **Review actions:** `onDescriptionChange`, `onCategoryChange`, `onPaidByChange`, `onItemNameChange`, `onItemAmountChange`, `onToggleMember`, `onItemSplitModeChange`, `onItemDiscountToggle`, `onItemWeightChange`, `addItem`, `removeItem`, `resetToCapture`.
- **Validation in `saveExpense()`** (guarded by `isSaving`): description blank → paidById empty → items empty → any item name blank → any `abs(parsedAmount) < 0.01` → `abs(total) < 0.01` → any item with nobody to split among. Saves via `addExpenseWithItems` (fresh item IDs).

---

## Navigation

File: `ui/navigation/AppNavigation.kt`

| Route | Screen | Params |
|---|---|---|
| `splash` | SplashScreen | — (start destination; popped inclusively on completion) |
| `home` | HomeScreen | — |
| `group/{groupId}` | GroupScreen | groupId: String |
| `add_expense/{groupId}` | AddExpenseScreen | groupId: String |
| `edit_expense/{groupId}/{expenseId}` | AddExpenseScreen | groupId, expenseId: String |
| `scan_bill/{groupId}` | ScanBillScreen | groupId: String |
| `settings` | SettingsScreen | — (Home's settings icon) |

`Routes` has builder helpers: `group(id)`, `addExpense(id)`, `editExpense(groupId, expenseId)`, `scanBill(id)`.  
`AddExpenseScreen` is reused for add and edit — the `expenseId` param controls mode.  
Transitions: horizontal slide (300 ms) for push/pop. Splash has no enter transition and fades out (400 ms).

Debug builds also have `debug.ComponentGalleryActivity` (src/debug, not in release): the kit samples in light/dark for on-device checks — `adb shell am start -n com.splitexpense/.debug.ComponentGalleryActivity --ez dark true --ei page 1`.

---

## Screens

Every screen follows `design_handoff_fairshare_redesign/README.md` (screen IDs A1–J2; PNGs in `screenshots/`). All use the kit in `FairKit.kt`; colours only from `MaterialTheme.palette` / `MaterialTheme.money`.

### SplashScreen (A1)
Paper background; a decorative split ring (`SplitMotif`: 4 donut slices in accent / ink / faded accent / chip, bleeding off the right, sweeping clockwise slice by slice over 1.1 s, sized to the free space above the text) fills the top; bottom-left stack: 96 dp accent tile with "F", "Fair**Share**" (44/800, "Share" in accent), "Split bills. Not friendships.", three `field` pills. The brand stack is drawn from the first frame (no fade-in; only the ring sweeps), then it holds 0.7 s after the sweep and leaves once the database has also answered (`getAllGroups().first()`). Composable splash (no SplashScreen API dependency).

### HomeScreen (A2–A5)
- **App bar (64 dp):** wordmark + search and settings icon buttons. Search opens a 56 dp pill search bar (back, query, clear) that filters by group name, description **or member name**; results read "1 of 4 groups", matches highlighted on `pendingContainer`, the avatar row is hidden unless a member name matched; footer "Matches group names, descriptions and members."; BackHandler closes it.
- **Summary card:** with your name matched (`groupMyBalances` non-empty): "You're owed / You owe / You're all settled up" + 40/800 net (owed/owe colour), an extra "₹X owed to you · ₹Y you owe" line only when both are non-zero, then Groups · Total · Pending tiles (compact amounts, Pending amber). Otherwise (A4): "Pending across groups" (compact, amber) + Groups · Total.
- **"Which member are you?"** ink card (A4) while no name is set: member-name chips set the name in one tap ("Type your name" opens the sheet when there are no members).
- **"Active groups · n groups"**, then `GroupCard`s: full card (emoji tile, name, description, your amount + "you're owed / you owe", avatar stack + "N members · ₹X spent", 6 dp ink settled bar + "% settled" + amber pending chip) or the compact one-row card for no-expense / all-settled groups and for every group in no-name mode.
- **Extended FAB "New group"** (collapses when scrolled) → **Create group sheet** (A5): 6×2 emoji tiles (`groupEmojis`, default 🏖️), Group name *, Description, Cancel / Create group.
- Empty states for no groups and no search matches.

### SettingsScreen (B1–B4)
Replaces the old Home ⋮ menu. Cards: **You** › Your name ("Swapnil · found in 3 of 4 groups") → `YourNameSheet` (B2: field, live "✓ Found in n of m groups", member chips, Cancel / Save — "Clear" when blank); **Bill scanning** › Gemini API key ("Verified · saved on this phone") → `ApiKeySheet` (B3); **Preferences** › Currency → `CurrencySheet` (B4, radio rows, 12 currencies scrolling, Apply), Theme → `ThemeSheet` (System default / Light / Dark), Match wallpaper colours switch (Android 12+); **Data** › Backup data, Restore backup (file picker → "Restore backup?" I7). Backup/restore progress and results are snackbars ("Backing up…" with spinner, "Backup saved to Downloads · Open", "Backup restored"); errors a dialog. Uses its own `HomeViewModel` instance (no new VM) and `AppSettingsManager` directly for theme settings.

### GroupScreen (C1–C6)
- **Top bar (56 dp):** back, the small "🏖️ name" title (18/700) that fades in once the Expenses header scrolls away (always shown on other tabs, with a bottom `line`), add-member, ⋮ group menu (C5: Edit group, Export PDF, divider, Delete group in `owe`; the button gets a `field` circle while open). Export shows a "Preparing PDF… then the share sheet opens" snackbar with spinner.
- **Bottom nav** (`GroupBottomNav`, 78 dp): Expenses / Members / Balances / Charts, kept in sync with the `HorizontalPager` (tap → `animateScrollToPage`, swipe updates the selection).
- **FAB "Add expense"** (Expenses tab) → C3 menu over the scrim (covers the nav too): Scan bill / Add manually card pills and a 56 dp close circle; BackHandler closes it; no members → "Add a member first" (I1).
- **Payment sheet host:** `paymentKey` ("" = blank, `paymentKeyFor(debt)` = pre-filled) lives here so both the Expenses balance card and the Balances tab can open `PaymentSheet`. After recording, a "Payment recorded · Undo" snackbar (Long) deletes that settlement on Undo.
- **Edit group sheet** (C6): Emoji (≤ 2 user-perceived characters, `BreakIterator`) + Group name, Description.
- `owesPhrase` / `owesAnnotated` (GroupDialogs.kt) make linked accounts plural ("Rahul & Neha **owe** you").

**Expenses tab (C1, C2, C4)** — `LazyColumn` whose first item is the header (28/800 "🏖️ name", "N members · description", tiles Total spent · Expenses · Pending (the count tile wraps its content, the amounts share the rest; labels never wrap) — or green "Settled / Status" (that tile is hidden when no name is set and there are expenses: the balance card shows the pending total); two rows at fontScale ≥ 1.3). Then the **balance card**, collapsed by default (one row on owedBg / oweBg / pendingBg / tile: "Your balance · you're owed" over the 22/800 amount, "n payments ⌄" toggle; no-name: "Group balance · to settle" + pending total). Always starts collapsed (plain `remember`, not saveable). Expanded: up to 3 of your debts as "**X** owes **you** ₹Y" with an ink Settle pill → payment sheet pre-filled, "+N more · see Balances", and any note (no-name tip / "Others still have ₹X to settle"). Filter row: a **"Paid by"** chip (menu: Anyone + members who paid, "Asha · 4"; set → filled "Paid by Asha ✕", ✕ clears; state `payerFilterId` is hoisted in GroupScreen, saveable) then All + category chips (≥ 2 categories); with a payer set, a line "Asha paid 4 expenses · ₹X (in Food)" and a payer-aware empty state ("Show all" clears both filters). Day header "Wed, 25 Nov 2026" with the day's total, then one card per day of two-line rows: neutral category icon tile, description, "Paid by X · Category · n items", amount + "you lent / you borrowed ₹X" (`myExpenseImpact`). Tap = expand in place (200 ms): split table (member · % · amount, "(you)") or bill items (name, `itemShareLabel`, amount) — no buttons; Edit / Delete are only in the long-press menu (and swipe). Long-press = Edit/Delete menu; swipe left = delete confirmation (row springs back); TalkBack custom actions Edit / Delete. Empty group (C4): 72 dp receipt tile, "No expenses yet", "Tap + to add your first expense".

**Members tab (D1–D3)** — outlined Add member / Link members pills (Link only with ≥ 2 solo members; stacked at fontScale ≥ 1.3); one card of solo members (40 dp avatar, "Name (you)", optional email, signed balance `+₹` owed / `−₹` owe from per-member `balances`, small 16 dp lock or red trash-icon remove); one card per linked account (tile header: link icon, name and "Settles as one" one line each, account balance, ⋮ menu → Rename / Unlink; indented member rows); footnote "Members with expenses can't be removed". `AddMembersSheet` (D2: name + inline Add, optional email, green "Added just now" chips, Done; stays open, refocuses). `LinkMembersSheet` (D3: checkbox rows in a tile, "Account name · auto-filled", Cancel / Link). `RenameAccountDialog` (I8).

**Balances tab (E1, E2)** — "Settle up" + count pill, "+ Record a payment" (≥ 2 parties), one card of debt rows (payer initial on oweBg, "**A** owes **B**", amount in owe, ✓ Settle); "All settled up!" when none. "Settled" + green count: "**X** paid **Y**", "₹5,000.00 · 27 Nov", outlined Undo → "Remove this payment?" (I4). "Total spend": one card of rows (avatar, formula "Paid ₹X − gets back ₹Y" / "+ owes" / "· part of A & B", share from summed splits in **ink**, chevron → per-expense breakdown tile). "Who paid what": name, amount, `formatShare` %, 6 dp ink bar of the share of the total; tapping a row (›) jumps to the Expenses tab with the "Paid by" filter set (`onShowPaidBy`: sets `payerFilterId`, pages to 0, scrolls to the filter row). Each Total spend breakdown ends with an "Expenses X paid ›" link doing the same.

**`PaymentSheet` (E3)** — "Settle up" / "Record a payment"; Paid by / Paid to select fields (avatar menus, selected row on tile with ✓); amount field (26/700, label "Amount · owed ₹X" for a suggested pair, a "Full" button when the amount differs); banners: partial (pending), overpay (pending), same person (owe); Date field; Cancel / Record payment.

**Charts tab (F1, F2)** — "Spending by category" card: 200 dp donut (28 dp ring, 1.5 dp gaps), exact total in the hole (shrunk to fit the hole with `FitText`); tapping a slice or legend row dims the rest to 25 % (150 ms), thickens the selected ring and shows label / amount / %. Legend rows: 12 dp rounded swatch, name, exact amount, whole %. "Member balances" card ("owes ← · → owed"): diverging bars around a centre axis (owe left, owed right) with signed whole-unit labels (`formatMoneyWhole`).

### AddExpenseScreen (G1–G6)
Top bar: ✕ (asks "Discard this expense?" / "Discard changes?" — I6 — when `hasUnsavedChanges()`; also on system/predictive back), "Add expense" / "Edit expense", the amount on the right once the amount card scrolls away (with a bottom line), and in edit mode a red trash → "Delete expense?" (I2). Edit mode shows a **skeleton** of the form (G6) while `isInitializing`. Form: **Amount card** (₹ 28/700 ink2 + 40/800 value; tapping the card focuses it) or **Total from items** (G5); Description *; **Paid by | Date** side by side (`PaidBySelector`, `ExpenseDateField`; stacked at fontScale ≥ 1.3); **Category** chips with icons (`CategoryChips`). Without items: "Split among · n" then a card laid out like a bill item's editor (`SplitCard`): compact "= Equal | % Share | ₹ Amount", Equal → outlined member chips (none picked = everyone) + "₹X/person"; % / Amount → 2-column `WeightGrid` boxes (blank = not involved) + "Total: 100.0% ✓" / "₹X of ₹Y". Who's included comes from `splitIncludedIds` (AddExpenseViewModel.kt), used by the card and the save. Then "Bill items (optional)" + dashed Add item (→ "Replace split data?" I5 when an amount or custom splits would be lost). With items: `BillItemsSection` (G4/G5) — removing the last item returns to the standard split (`onRemoveItem` pre-fills the amount). Sticky bottom Save bar ("Save expense" / "Save changes", 52 dp ink pill, above the keyboard).

**`BillItemsSection`** (shared with Scan) — "Bill items · n" + total, the proportional tile (compact brown `note` / `noteContainer` row: 18 dp checkbox, "Split tax & discounts proportionally", ⓘ → info dialog explaining it and its current state), then **one card per item**: tapping the card (outside its fields/controls) opens or closes it; open = index circle, name field, 30 dp red trash-icon remove circle; amount field (`/unit` for qty) + small "+/−" discount pill (24 dp, 11–12 sp text; red "−" on `oweContainer` with an `owe` outline when on; the closed card's "−" mark is red too); "Tax, fee or discount" checkbox (proportional mode); compact segmented "= Equal | % Share | × Qty"; Equal → member chips (picked = 2 dp action-coloured outline, no fill or ✓; empty = everyone) + "₹X/person"; % → 2-column % boxes + "Total: 100.0% ✓"; Qty → 3-column × boxes + "n units × ₹p = ₹t"; proportional adjustment rows show "∝ Split in proportion to each person's items" instead. Closed = index, name + who shares it, "−" discount mark, amount, chevron. New items open; scanned / loaded items start closed (open ids are saveable). Dashed "Add item" below.

### ScanBillScreen (H1–H4)
Top bar: "Scan bill" / "Analyzing…" (with an indeterminate 4 dp ink bar) / "Review items" + "Assign items to members". **Capture (H1):** 80 dp scan tile, "Scan a receipt or bill" (26/800), helper line, a small "Gemini key saved · Change" link (→ `ApiKeySheet`), error banner, and Take photo (ink, 56 dp; camera permission + `TakePicture`) / Choose from gallery (outlined) at the bottom. Without a key (H2): key tile, "Set up bill scanning", intro, `ApiKeyForm(stepsInCard = true)`. **Processing (H3):** "Analyzing your bill…", "This takes a few seconds", a skeleton card of item rows, "Reading items, prices, tax and the receipt date". **Review (H4):** Description, single-row category chips, Paid by | Date, receipt check banner (green "Items match the receipt total" or amber "Items add up to X, but the receipt total is Y (Z short/over)."), `BillItemsSection`, Member summary card (rows + Total), sticky Save. Back in review → "Discard this bill?". Camera temp file handling and process-death snapshot unchanged.

### ApiKeyForm / ApiKeySheet *(`ApiKeyDialog.kt`)*
`ApiKeyForm(initialKey, onSaved, externalError, stepsInCard)` — numbered steps (24 dp ink circles) in a tile (or bordered card), outlined "Get a free key ↗", key field with Paste and show/hide, "Verify & save" (validates with `GeminiService.validateKey` before `onSaved`; error under the field), footnote "Saved on this phone. You can change it later in Settings › Gemini API key." `ApiKeySheet` wraps it in a bottom sheet with `API_KEY_INTRO`; `ApiKeyDialog` is an alias. Don't assume a key format — Google keys have started with `AIza` and with `AQ.`.

---

## App-wide Currency

- `AppSettingsManager` also stores the user's name (`my_name` → `myName: StateFlow<String>`, `setMyName`). Each group matches it to a member with `findMe` (case- and whitespace-insensitive); that member is "you" everywhere. Blank = no personal views. Not included in backups (nor is the currency).
- `AppSettingsManager` (singleton on the Application) stores `app_currency_code` in `SharedPreferences("fairshare_prefs")` (default `"INR"`) and exposes it as `currencyCode: StateFlow<String>`. `setCurrencyCode(code)` writes prefs and updates the flow, so every live screen updates instantly.
- Currency is deliberately **app-wide, not per group**, so cross-group totals (Home summary banner) are meaningful.
- `Currencies.kt`: `SUPPORTED_CURRENCIES` = INR ₹, USD $, EUR €, GBP £, JPY ¥, AUD A$, CAD C$, SGD S$, AED د.إ, CNY ¥, THB ฿, NPR ₨. `currencyOptionFor(code)` / `currencySymbolFor(code)` fall back to INR.
- Every ViewModel exposes `currencySymbol` in its state; UI passes it into `formatCurrency(amount, symbol)`, charts and `PdfExporter`. Rupee symbols (₹, ₨) get Indian digit grouping; everything else groups in thousands.
- Currency is a display symbol only — no conversion is performed; changing it relabels all existing amounts.

---

## Backup & Restore

File: `util/BackupManager.kt` (singleton on the Application; driven by `HomeViewModel`).

- **Format:** ZIP containing a single `fairshare_backup.json` (pretty-printed). Root: `version` (`BACKUP_VERSION = 2` — the backup format version, independent of the DB version), `exportedAt`, and arrays `groups`, `members` (with optional `accountId`), `memberAccounts`, `expenses`, `expenseSplits`, `settlements`, `expenseItems` (with `splitMode` and optional `isAdjustment`, default false), `expenseItemShares` (`itemId`, `memberId`, `weight`). Version 1 kept each item's assignments as JSON in `assignedMemberIds`.
- **Backup destination:** API 29+ → public `Downloads/FairShare_backup_yyyyMMdd_HHmmss.zip` via MediaStore (IS_PENDING pattern; partial file deleted on failure). API 26–28 → app external `Documents` dir (fallback internal `filesDir`). Returns a display path shown in a Toast.
- **Restore:** reads the first `.json` entry from the picked ZIP, accepts versions 1–2, **parses every table before any write** (version 1 item JSON is converted to shares with `legacyItemShares`; shares pointing at missing items/members are dropped), then in one transaction: `deleteAllGroups()` (cascade wipes everything) and re-inserts groups, members, expenses, splits, settlements, items, item shares, accounts. Missing optional fields fall back to defaults (`memberAccounts` / `expenseItems` / `splitMode` absent in older backups; unknown enum names → OTHER / EQUAL).
- Restore runs `computeMoneyFixes` on the parsed rows (same repair as `MIGRATION_8_9`), so old backups can't reintroduce rounding drift.
- When adding a table or column, update `buildBackupJson`, the matching `parse*` function, and the restore transaction.

---

## AI Bill Scanning

### Flow
1. User taps **Scan Bill** in the GroupScreen speed-dial FAB.
2. `ScanBillScreen` opens. User takes a photo or picks from gallery.
3. Image is downsampled, EXIF-rotated and compressed (JPEG 85 %, longest side ≤ 1600 px) on `Dispatchers.IO` inside `processImage`.
4. If no API key is set, the capture phase shows the key setup panel (`ApiKeyForm`) instead of the camera / gallery buttons; the key is verified with Google before it is saved.
5. `GeminiService.parseReceipt(bytes, apiKey)` tries each model in turn with `enqueue()` + `invokeOnCancellation { call.cancel() }`.
6. Gemini returns JSON `{ description, total, date, category, items: [{name, amount, type}] }`, parsed into `ParsedBill` (`date` = "YYYY-MM-DD" or null).
7. Screen transitions to REVIEW. User edits description/category/payer, edits items, sets split modes, marks discounts, assigns members.
8. Save calls `repository.addExpenseWithItems()` and navigates back to `GroupScreen`.

### GeminiService
File: `util/GeminiService.kt`

- Singleton `object` with a shared `OkHttpClient` (30 s connect, 60 s read).
- **Model fallback list** (in order): `gemini-3.5-flash-lite` → `gemini-3.1-flash-lite` → `gemini-2.5-flash-lite` → `gemini-4-hydrogen` → `gemini-3.8-flash` → `gemini-3.6-flash` (all free tier; Flash-Lite first for speed/reliability, larger models as fallback; 2.5 Flash-Lite is legacy, existing users only). Gemini Embedding 2 / Decision 1 are free too but don't support `generateContent`, so they're excluded. First success wins; each failure is logged (`Log.w`). Each attempt has a 30 s `Call.timeout()` cap so a stalled model doesn't block the chain. 400/401/403 stop immediately; when the error is about the key, `parseReceipt` fails with the public `GeminiAuthException`. If every failure was transient (429, 5xx, timeout/IO; 404s ignored) the chain is retried once after 2 s (`MAX_PASSES = 2`).
- Request: `POST …/v1beta/models/{model}:generateContent` with the key in the `x-goog-api-key` header, the prompt + `inline_data` (base64 JPEG); `generationConfig` = `response_mime_type: application/json`, `temperature: 0.1`.
- Each item carries `type` = item / tax / charge / discount / rounding → `ParsedBillItem.isAdjustment` (fallback when `type` is missing: negative amount or name matching `ADJUSTMENT_NAME`/`DISCOUNT_NAME`).
- The prompt asks for every adjustment between subtotal and grand total as its own item — each tax line, service charge/tip/fees, discounts as **negative** amounts, round-off — so items sum to the printed total.
- The prompt restricts `category` to 9 values (FOOD, GROCERIES, TRAVEL, STAY, UTILITIES, ENTERTAINMENT, SHOPPING, HEALTH, OTHER, with a one-line hint for Food vs Groceries and Stay) — Gemini never returns DRINKS/BEVERAGES.
- Errors: non-2xx → private `GeminiHttpException(code, "Gemini API error {code}: {error.message}")`. `summarise()` picks the user-facing message from all failures (429 → quota; all transient → "Gemini is busy…"; otherwise the first non-transient error), not just the last model's.
- Response envelope parsing (`extractJson`): joins all non-`thought` text parts of `candidates[0]`, strips ``` fences, unwraps a top-level array; missing candidates/content → error naming `blockReason` / `finishReason`.
- `parseBillJson` falls back gracefully: missing fields use defaults ("Scanned Bill", OTHER), items with |amount| < 0.01 are dropped, negative items are kept as discounts (a positive amount whose name matches `DISCOUNT_NAME` — discount/disc/coupon/promo/savings/cashback/voucher/rebate — is negated as a safety net), `printedTotal` = the returned total when > 0 else null, an empty item list becomes a single item for the total, and `total` falls back to the item sum.
- `validateKey(apiKey)` — `GET …/v1beta/models?pageSize=1` (no tokens, free, 15 s cap). 429 counts as valid (the key was accepted); 400/401 → "isn't valid", 403 → "isn't allowed to use Gemini", IO error → "Couldn't reach Google". Failure messages are user-facing.
- All HTTP is done via `Call.awaitString()` — a private `suspendCancellableCoroutine` extension that calls `call.cancel()` on coroutine cancellation.

### ApiKeyManager
File: `util/ApiKeyManager.kt`

- Wraps `SharedPreferences("fairshare_prefs", MODE_PRIVATE)`; key `"gemini_api_key"`; `getKey()`, `setKey(key)` (trims).
- Stored as plaintext (acceptable for a personal-use app where the user owns the key).
- Singleton on `SplitExpenseApplication` (used by `ScanBillViewModel`); `HomeScreen` creates its own instance via `remember { ApiKeyManager(context) }` (same backing store).

---

## PDF Export

File: `util/PdfExporter.kt` (J1, J2 — always the light palette).

- `export(group, members, expenses, splits, balances, debts, settlements = [], expenseItems = [], itemShares = [], currencySymbol = currencySymbolFor(group.currencyCode)): Uri`. Callers pass the live app-wide symbol; the default is a legacy fallback.
- Output: `cacheDir/FairShare_<groupName with non-alphanumerics → _>.pdf`, returned as a FileProvider URI (`${packageName}.provider`, `cache-path`). `GroupScreen` shares it via `ACTION_SEND` chooser "Share Expense Report".
- A4 (595 × 842 pt), 36 pt margins, Archivo (one static file per weight, `tnum`). Money via `formatMoney`, category % via `formatShare` (same whole-percent rule as the app's chart).
- **Page 1:** ink band ("Fair" + accent "Share", "Expense Report", timestamp), "🏖️ name", "description · period", three stat tiles (Total spent / Expenses / Members), **Member balances** (Member / Paid / Share / Balance; account-merged rows, linked accounts with `· name` sub-rows that have Paid/Share but no Balance; Share = summed `ExpenseSplit.amount`), **Payments to settle** (oweBg rows "**A** owe(s) **B**" + amount; settled rows on owedBg "**A** paid **B** (Settled 27 Nov)"), **Spending by category** (legend + donut with the exact total). Member balances and Payments to settle continue onto further pages (continuation header; the balances column header repeats) instead of running over the footer. When the category section doesn't fit under them it opens the first expenses page (above the **Expenses** title) instead of taking a page of its own. The **Expenses** section starts right under the summary when its title, header and a first row fit, otherwise on a new page.
- **Page 2+:** continuation header ("🏖️ name · Expense Report", timestamp, hairline). **Expenses** title with "n expenses · ₹total", columns Date · Expense (name — wraps to 2 lines — / "Paid by X · Category") · Split (starts at `M + 236`) · Amount, newest first. The Split column is a headline ("Equal · ₹X each", "Percent", "Custom amounts", "Itemised · n items") over rounded `tile` chips, one per member, alphabetical, wrapping ("four ₹2,498.53"; "four 40%" for Percent; name only for Equal) — shares are summed splits. Itemised expenses then get the **Bill items** tile (item · assigned to (`itemShareLabel`, wrapped) · amount; " ∝" marks proportional adjustment lines) ending in **Total from items**. `expenseBlock` both measures (null canvas) and draws, so a block that doesn't fit starts a new page. A final **Total** row. Blocks are measured before drawing; a block that doesn't fit starts a new page. Footer "FairShare · Expense Report · Page n" on every page.
- `categoryColorInt` is `Category.color().toArgb()` — one palette for the app and the PDF.

---

## Charts

File: `ui/components/Charts.kt` — see Screens › Charts tab. `InteractivePieChart(entries, modifier, chartSize = 200.dp, currencySymbol)` (selection is saveable, keyed by the labels); `MemberBalanceChart(balances: List<Pair<name, net>>, currencySymbol)`. Both expose merged semantics (totals / "is owed" / "owes") for TalkBack.

---

## Design System

"Warm paper" — `design_handoff_fairshare_redesign/README.md` is the spec (tokens, components, screens). Light / dark / system (`ThemeMode`, Settings › Theme); optional **Match wallpaper colours** (Android 12+): the dynamic scheme replaces the paper/ink roles (`paletteFromDynamic`) and money colours are only harmonised (`harmonize`: hue ≤ 15° towards the wallpaper primary, HSL). Splash and PDF are always the designed light palette.

### Colour (`theme/Color.kt`)
- **`MaterialTheme.palette`** (`FairPalette`): `bg` #F3F2F2 / #161514, `card` #FBFAFA / #1F1D1C, `field` #EAE9E9 / #2A2827, `tile` #EFEEEE / #262423, `line` #E2E0E0 / #353231, `chip` #C9C6C6 / #4A4645, `ink` #201E1D / #F3F2F2, `ink2` #605D5D / #BAB6B6, `onInk`, `accent` #EC3013 / #FF563C (brand only: wordmark, cursor, splash tile), `scrim` rgba(32,30,29,.45) / rgba(0,0,0,.6), plus `action` / `onAction` (= ink / onInk; the wallpaper primary with dynamic colour) for primary buttons, FAB, selected chips, checkboxes, and `note` / `noteContainer` (brown #7A5233 on #F4EADF / #D9B48F on #2E251E) for explanatory setting tiles.
- **`MaterialTheme.money`** (`MoneyColors`): `owed` #1C6E3D / #6FCF8A (+ container), `owe` #AE1800 / #FF8A75 (+ container), `pending` #8A5A00 / #F0B34A (+ container); `forBalance(amount)`. Ink = actions & selection, green = owed to you, red = you owe / destructive, amber = pending only. Never colour alone — pair with a sign, word or icon.
- The M3 `ColorScheme` is derived (`schemeFor`): primary = ink, secondary = accent, error = owe, surfaces = paper (no tonal tint).
- Category colours (charts, PDF, category tiles/chips): FOOD #EF5350 · GROCERIES #8D6E63 · TRAVEL #29B6F6 · STAY #5C6BC0 · UTILITIES #FFCA28 · ENTERTAINMENT #66BB6A · SHOPPING #7E57C2 · HEALTH #EC407A · DRINKS #FF7043 · BEVERAGES #26C6DA · OTHER #78909C. Category icons are always coloured: tiles via `categoryTileColors` (tinted tile + darker/lighter icon, every accent incl. Ink) and category chips' icons in the same icon colour (onAction when the chip is selected). Avatars are neutral (`field`) in Ink; your avatar is ink-filled.

### Typography (`theme/Type.kt`)
One bundled family, **Archivo** 400/500/600/700/800 (`res/font/archivo_*.ttf`, OFL in `assets/licenses/OFL-archivo.txt`). Every style carries `fontFeatureSettings = "tnum"`. Roles: displayLarge 40/800 (Home net, amount field), displayMedium 32/800 (group balance), displaySmall 28/800 (large group title), headlineLarge 26/800, headlineMedium 22/800 (wordmark), headlineSmall 22/700 (dialog titles), titleLarge 20/700, titleMedium 16/600, titleSmall 15/600, bodyLarge 16, bodyMedium 14, bodySmall 13, labelLarge 14/600, labelMedium 13/600, labelSmall 12/600. Number aliases: `NumDisplay`, `NumHeadline`, `NumTitle`, `NumBody` (15/600), `NumCaption`.

### Shape, spacing, motion (`theme/Shape.kt`)
`Radius`: checkbox 6, tile 12, field 14, menu 16, card 20, sheet / dialog 28; `ShapeFull` for chips, buttons, segmented, FAB, search. `Space`: 4 dp base, gutter 16, card padding 16, rows 12×14, card gap 10, field gap 14, section header 22 top / 10 bottom. `Motion`: 150 ms (chips, donut), 200 ms (row expand), 250 ms (sheets, scrim). Flat: cards have a 1 dp `line` border and no shadow; only menus and the selected segment get a soft shadow.

### Kit (`ui/components/FairKit.kt`)
`FairCard`, `FairDivider`, `SectionHeader`, `FieldCaption`, `IconTile`, `StatTile`, `StatusPill` (`PillTone`), `FairProgressBar`, `MoneyText`, `Avatar` / `AvatarStack`, `FairTextField` (String and TextFieldValue; label above value, 2 dp ink focus ring, error/supporting, prefix/prefixStyle, trailing), `FairSelectField` (dropdown/date field), `FairBanner`, `FairChip` / `CategoryChip`, `PillButton` (`PillStyle` Primary / Outlined / Destructive / OutlinedDestructive / Text; `PillSize` Large 52 / Medium 48 / Dialog 44 / Compact 40 / Small 34), `FairExtendedFab`, `FairSegmented` (+ `compact`), `FairBottomSheet` + `SheetActions`, `ConfirmDialog` (`DialogTone`), `GroupBottomNav`, `FairDropdownMenu` / `FairMenuItem`, `SettingsRow`, `RadioRow`, `FairCheckbox`, `FairSwitch`, `FairSnackbarHost` / `FairSnackbarVisuals` (spinner variant), `FairEmptyState`, `highlighted()`. Icons: `Lucide.*` (`res/drawable/lc_*.xml`, generated from the handoff's icon map). Use these instead of styling raw `Box`es.

---

## Key Utilities

### `formatCurrency(amount: Double, symbol: String = "₹", signed: Boolean = false): String`
Delegates to `formatMoney` (`data/model/Money.kt`): "₹83,663.50", "−₹6,248.98" (real minus U+2212 **before** the symbol), "+₹12.00" when `signed`. Always "." for decimals and "," for grouping — never the device locale; Indian grouping ("₹1,23,456.78") for ₹ / ₨. Rounds half-up to cents; an amount that rounds to zero is unsigned. The canonical display formatter — always pass the state's `currencySymbol`; never `"%.2f".format(…)` for display. `formatPercent(value)` → "60%", "33.33%". Tested by `MoneyFormatTest`.

### `nameToAvatarColor(name: String): Long`
Deterministic colour from name hash. Returns a value from `avatarPalette`.

---

## Critical Invariants

1. **Multi-step DB writes must be transactional.** `addExpense`, `updateExpense`, `deleteExpense`, `addExpenseWithItems`, `updateExpenseWithItems`, `deleteMember`, `linkMembers`, `unlinkAccount`, and `BackupManager.restoreBackup` are all wrapped in `db.withTransaction {}`. Never add a multi-step DB write without a transaction.

2. **Money is whole cents, and an expense's splits sum exactly to its amount.** Do split arithmetic in `Long` cents with `Money.kt` (`splitEvenly`, `allocateByWeight`, `allocateCents`) — never divide a Double and round each share (that leaked a cent per uneven split). On the standard path each split is also ≥ 0.01 (validated in `AddExpenseViewModel`). On the itemised path validation is per item (`abs(amount) ≥ 0.01`) and on the total; because discount items are negative, an individual member's itemised split is not guaranteed to be positive.

3. **`calculateBalances` only credits/debits IDs present in the seeded `net` map.** The `if (id in net)` guards must not be changed to `?: 0.0` fallbacks — that creates phantom keys for deleted members.

4. **`paidById` must be non-empty before any DB write.** Validated in all `saveExpense()` paths.

5. **`recordPayment` is idempotent-per-tap via `isSettling`.** Do not remove this guard.

6. **Members with expenses, splits, or settlements cannot be deleted.** `membersWithExpenses` in `GroupUiState` includes all four ID sets (paidById, split memberId, settlement fromId, toId). Do not remove any from this union.

7. **The "Share" figure (PDF Share column, Balances-tab TOTAL SPEND) must come from summed `ExpenseSplit.amount`, not from `paid - netBalance`.** Net balance includes settlement adjustments.

8. **`GroupViewModel` combine collect must use `_uiState.update` preserving `expenseItemsByExpenseId`, `currencySymbol` and `myName`.** Those fields are written by separate coroutines. Do not change this to `_uiState.value = newState`, and add any new separately-collected field to the preserved set.

9. **Item rounding must happen once per member, not per item.** `splitItemsIntoCents` accumulates raw (unrounded) per-member shares across all items, then allocates the exact total by largest remainder.

10. **`ExpenseItem.id` is stable across edits.** `updateExpenseWithItems` upserts items by primary key (`REPLACE`); only IDs in `deletedItemIds` are DELETEd. New items added in the same session use fresh UUIDs that are not in `originalItemIds` and require no DELETE.

11. **Never update a `Member` via `insertMember` (REPLACE).** REPLACE is DELETE + INSERT, and the DELETE cascades to `expense_splits`, silently wiping that member's splits. Use targeted `@Query UPDATE` (e.g. `setAccountId`). (Restore is the one safe use, because it runs on an empty DB.)

12. **Settle-up views use account-merged balances.** `simplifiedDebts`, the GroupScreen "PENDING" stat, the user's own balance (`myBalance`), `mergedBalancesPerGroup` (home) and the PDF balance table all use `mergeBalancesByAccount` output. `calculateBalances` itself stays per member; per-person views (charts, total spend) use unmerged `balances`.

13. **Currency is app-wide.** Read it from `AppSettingsManager.currencyCode` (exposed as `currencySymbol` in each UI state). Do not reintroduce per-group currency display from `Group.currencyCode`.

14. **QUANTITY items store the total in the DB, but the form edits the unit price.** `ItemFormState.amount` is the unit price; `parsedAmount` (unit × Σqty) is what is saved; the edit loader divides back by Σqty.

15. **Dialog state must survive rotation.** Use `rememberSaveable` for dialog flags and typed text; keep confirmation targets as saveable **ids** looked up in live state (entities can't go in a Bundle; if the row disappears the dialog just closes). Forms with view-model state snapshot themselves into `SavedStateHandle` (see `FormStateJson.kt`).

16. **Accessibility conventions.** Every tappable thing is ≥ 48 dp (M3 `IconButton` / chips / `Tab`, `TapTarget` around small visuals, or `heightIn(min = MinTouchTarget)`), has a role (`clickable(role = …)`, `selectable(role = RadioButton/Tab)` for single choice, `toggleable(role = Checkbox/Switch)` for on/off), and is labelled (icon `contentDescription`, or `clearAndSetSemantics { contentDescription = … }` when the visible text is a symbol like `+/−` or `=`). Don't fade interactive text with `alpha` (it drops contrast below 4.5:1). Money is never shown by colour alone — pair income/expense tones with a sign, word or icon. Never put a fixed `height` around text — use `heightIn(min = …)` so it grows with the system font; layouts with several side-by-side labels switch to a wrapping/2-column layout at `LocalDensity.current.fontScale ≥ 1.3`. The one exception to 48 dp is the open bill-item editor's dense controls (44 dp fields, the compact 32 dp segmented control, 40 dp touch areas around the 30 dp remove / 24 dp discount visuals), which repeat per line item.


17. **Colours come from the theme.** Use `MaterialTheme.palette` and `MaterialTheme.money` — no hex colours in screens (the PDF palette and the splash's "F" glyph are the only exceptions). Light, dark and wallpaper colours must all work; money colours are never replaced, only harmonised. One font (Archivo, tabular figures everywhere).

---

## Testing

- **Migration tests** (`data/db/MigrationTest.kt`, Robolectric): build old databases (v1 by hand, v9 from `app/schemas/9.json`), open them with `AppDatabase.build()` so every migration runs and Room validates the result against the entities, then check the data. Add a case for every new migration.
- Unit tests (JUnit 4.13.2, plain JVM): `data/model/AccountMergeTest.kt` (`BalanceMath.kt` is pure), `MoneyTest.kt` (cent allocation, no phantom balance after 30 equal splits, locale-independent parse/format under `Locale.GERMANY`), `ItemSplitCentsTest.kt` (itemised splits sum exactly incl. discounts, unassigned items rejected, QUANTITY edit round-trip), `MoneyRepairTest.kt` (`computeMoneyFixes`), `ui/screens/FormStateJsonTest.kt` (form snapshot round-trips, corrupt snapshots ignored), `ui/components/ApiKeyFormTest.kt` (`cleanApiKey`), `data/model/LegacyItemAssignmentsTest.kt` (`legacyItemShares`), `data/model/MeTest.kt` (name matching, linked-account balance, expense impact), `util/ExpenseDatesTest.kt` (picker ↔ local day across time zones, receipt-date validation) and `ui/screens/scan/ProportionalAdjustmentsTest.kt` (`ScanBillUiState.effectiveItems` / `memberTotals` / `totalMismatch` — proportional vs equal adjustments, discount sign, QUANTITY conversion, fallback), `data/model/MoneyFormatTest.kt` (`formatMoney` grouping, minus placement, rounding, locale independence; `formatPercent`) `ui/theme/TonalPairsTest.kt` (palette text and money colours ≥ 4.5:1 in both themes, harmonise ≤ 15°) and `data/model/CompactMoneyTest.kt` (`formatMoneyCompact` units and rollover, `formatShare`, `formatMoneyWhole`).
- Covered: linked members merge into one named balance; `simplifyDebts` yields one transaction from the account; settlement against the representative or the non-representative member both clear the account; fallback "A & B" naming; solo-only groups unchanged; an accountId held by one member is treated as solo.
- No instrumented/UI tests (no `androidTest` source set, no `testInstrumentationRunner`, no androidx.test dependency).
- Run: `./gradlew test` (or `./gradlew :app:testDebugUnitTest`).

---

## Build & Run

```bash
# Debug APK (output: app/build/outputs/apk/debug/FairShare-v1.0-debug.apk)
./gradlew assembleDebug

# Signed release APK (output: app/build/outputs/apk/release/FairShare-v1.0-release.apk)
# Needs RELEASE_STORE_FILE / RELEASE_STORE_PASSWORD / RELEASE_KEY_ALIAS / RELEASE_KEY_PASSWORD
# in local.properties (gitignored). Without RELEASE_STORE_FILE the release APK is built unsigned.
./gradlew assembleRelease

# Install on connected device
./gradlew installDebug

# Run unit tests
./gradlew test
```

**Prerequisites:** Android Studio Hedgehog or later, JDK 17, Android SDK 35.

**Build config notes:**
- APK naming via `applicationVariants.all` → `FairShare-v{versionName}-{buildType}.apk`.
- Release: `isMinifyEnabled = true` + `isShrinkResources = true` (R8). This is what keeps the release APK small — without it the full Material Icons Extended library (thousands of icons; the app uses ~40) ships in the APK. Debug builds are not shrunk and stay large (~18 MB); that is expected. Rules: default `proguard-android-optimize.txt` + `proguard-rules.pro`; Room / OkHttp / Compose ship their own consumer rules.
- `gradle.properties`: `-Xmx4g` (Compose + Material Icons Extended need it for dexing), parallel + build cache, `android.enableJetifier=false`, incremental Kotlin.
- `.gitignore` excludes `local.properties`, keystores (`*.jks`, `*.keystore`, `*.p12`), APK/AAB outputs and `.claude`.

**Manifest:**
- `CAMERA` permission (camera feature `required="false"`, requested at runtime) — bill photos.
- `INTERNET` — Gemini API calls.
- `android:allowBackup="true"` (Android auto-backup, separate from the in-app ZIP backup).
- `FileProvider` (`${applicationId}.provider`, `cache-path` root) — shared by PDF export and the camera temp file.

---

## Dependencies

| Library | Version | Purpose |
|---|---|---|
| Android Gradle Plugin | 8.7.3 | |
| Kotlin (+ Compose compiler plugin) | 2.0.21 | |
| KSP | 2.0.21-1.0.28 | Room annotation processing |
| `androidx.core:core-ktx` | 1.15.0 | |
| `androidx.lifecycle` (runtime-ktx, viewmodel-ktx, viewmodel-compose, runtime-compose) | 2.8.7 | ViewModel, `viewModel()`, `collectAsStateWithLifecycle` |
| `androidx.activity:activity-compose` | 1.9.3 | `setContent`, activity-result launchers |
| Compose BOM | 2024.12.01 | ui, ui-graphics, material3, material-icons-extended (still used by `Category.icon()`), animation; ui-tooling-preview (annotations); ui-tooling (debug only) |
| `androidx.navigation:navigation-compose` | 2.8.5 | NavHost |
| `androidx.room` (runtime, ktx, compiler via KSP) | 2.6.1 | Local SQLite ORM |
| `kotlinx-coroutines-android` | 1.9.0 | Coroutines |
| `com.squareup.okhttp3:okhttp` | 4.12.0 | HTTP client for Gemini API |
| `junit:junit` (test) | 4.13.2 | Unit tests |
| `org.robolectric:robolectric` + `androidx.test:core-ktx` (test) | 4.14.1 / 1.6.1 | Real SQLite + Context on the JVM for `MigrationTest` |
| `org.json:json` (test) | 20240303 | Real `org.json` for JVM tests (Android's is a stub off-device) |

JSON is handled with the platform `org.json` classes. No third-party DI (Hilt/Koin), no image loading library (Coil), no analytics, no crash reporting.

---

## Known Limitations / Future Work

- **`groups.currencyCode` is vestigial** — still written on create and backed up, but display uses the app-wide currency. `PdfExporter`'s default parameter still derives from it.
- **Gemini prompt omits DRINKS / BEVERAGES** — scanned bills are never auto-categorised into them.
- **Item PERCENTAGE weights aren't validated to 100 %** — the UI shows a hint, the ViewModels don't block save, and the repository normalises by the actual sum.
- **Itemised expense totals can be ≤ 0 / member splits can be negative** when discounts outweigh items (validation is only `abs(total) ≥ 0.01`).
- **No `@Update` for members** — `MemberDao` only supports insert (REPLACE), `setAccountId`, and delete. Renaming a member is not exposed in the UI; doing so would leave `Settlement.fromName`/`toName` stale (those are snapshots).
- **Settlement `fromId`/`toId` lack DB-level FK constraints**; `members.accountId` likewise has no FK. Enforced at application layer only.
- **Unlinking an account** leaves any settlements recorded against the representative on that one member, so individual balances can look lopsided afterwards (the dialog warns about this).
- **Duplicate SQL** — `getSplitsForGroup`/`getSplitsForGroupOnce` and `getItemsForGroup`/`getItemsForGroupOnce` share identical query bodies. Update both if the schema changes.
- **HomeViewModel loads all rows** — `getAllMembers`, `getAllExpenses`, `getAllSplits`, `getAllSettlements` are full-table flows; every change recomputes all groups' balances. Performance degrades at large scale.
- **Money formats** (`data/model/Money.kt`, all locale-independent): `formatMoney` (full, the default everywhere), `formatMoneyCompact` ("₹83.7K", "₹1.54L", 3 significant figures — Home rows and strip only), `formatMoneyWhole` (chart labels), `formatShare` (whole-percent share of a total — chart, Who paid what, PDF), `formatPercent` (split percentages). The README asked for device-locale grouping; the app keeps its fixed "." decimal / "," grouping (Indian for ₹/₨) because device-locale output broke parsing before.
- **Duplicate UI components** — resolved: `ItemFormState`, `BillItemsSection`, `PaidBySelector` and `CategoryGrid` are shared (`ui/screens/ItemFormState.kt`, `ui/components/BillItemsSection.kt`, `ui/components/ExpenseFormFields.kt`); the PDF reuses `Category.color()`. Remaining: the split math (`rawItemShares`) has one implementation, but the two screens still have separate (now small) bodies.
- **`expense_splits.percentage` is 0.0 for EQUAL, AMOUNT and itemised splits** — only meaningful for PERCENTAGE. All display/export code recalculates percentage from `amount / expense.amount * 100`.
- **API key stored as plaintext** — `ApiKeyManager` uses unencrypted `SharedPreferences`. Would need `EncryptedSharedPreferences` for a shared/enterprise deployment.
- **Schemas before v9 were never exported** — `MigrationTest` rebuilds v1 by hand and v9 from `app/schemas/9.json`. Future migrations: add a test that starts from the exported JSON of the previous version.
- **No instrumented (device) tests** — JVM unit tests plus Robolectric `MigrationTest` (real SQLite; v1 → current and v9 → v10, with Room's schema validation). Not covered: ViewModel validation paths and a backup ZIP round-trip.
