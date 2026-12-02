# FairShare — Complete Technical Reference

**App name:** FairShare  
**Package / applicationId:** `com.splitexpense` (Gradle root project name: `SplitExpense`)  
**Version:** 1.0 (versionCode 1)  
**Platform:** Android (minSdk 26, targetSdk/compileSdk 35)  
**Language:** Kotlin 2.0.21 (JVM target 17)  
**UI:** Jetpack Compose + Material 3 (light + dark, follows the system)  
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
- `MainActivity` calls `setTheme(R.style.Theme_FairShare)` before `super.onCreate` (it launches with `Theme.FairShare.Splash`, a `#0D0D0D` window background), then `enableEdgeToEdge()` and `setContent { FairShareTheme { AppNavigation() } }`. `Theme.FairShare`'s window background is `@color/window_background` (#FAFAFA, night #0B0B0D). Screens use `Scaffold` + M3 `TopAppBar`, which handle the status bar inset.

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
        │       │   │   ├── group/GroupScreen.kt (shell: top bar, stats, tabs, speed-dial), GroupViewModel.kt,
        │       │   │   │         ExpensesTab.kt, MembersTab.kt, BalancesTab.kt, ChartsTab.kt, GroupDialogs.kt
        │       │   │   ├── expense/AddExpenseScreen.kt, AddExpenseViewModel.kt
        │       │   │   └── scan/ScanBillScreen.kt, ScanBillViewModel.kt
        │       │   ├── components/
        │       │   │   ├── FsKit.kt               # design-system kit: FsCard, HeroCard, SectionLabel, MemberAvatar, CategoryTile, TonePill, BalancePill, MoneyText, pill buttons, FsSegmented, fsFieldColors, MessageBanner, EmptyState, Hairline
        │       │   │   ├── Charts.kt              # ChartEntry (Double), InteractivePieChart, MemberBalanceChart
        │       │   │   ├── ApiKeyDialog.kt         # ApiKeyForm (verify-before-save key entry) + ApiKeyDialog
        │       │   │   ├── AdjustmentControls.kt  # ProportionalAdjustmentsToggle (switch + info dialog), ProportionalSplitNote
        │       │   │   ├── BillItemsSection.kt    # shared bill-items list: collapsed summaries, one open editor (dense controls)
        │       │   │   ├── TapTarget.kt           # TapTarget (≥ 48 dp tappable area around a small visual) + MinTouchTarget
        │       │   │   └── ExpenseDateField.kt    # "DATE" field + DatePickerDialog (future days blocked), expenseDateLabel
        │       │   └── theme/Color.kt (Light/Dark schemes, FairShareColors + MaterialTheme.fs, avatar/category tonal pairs), Type.kt (fonts, MonoHero/MonoAmount/MonoCaption), Shape.kt (Radius, Space, Motion), Theme.kt
        │       └── util/
        │           ├── CategoryExtensions.kt      # displayName/icon/color, formatCurrency, avatarPalette, nameToAvatarColor
        │           ├── Currencies.kt              # CurrencyOption, SUPPORTED_CURRENCIES, currencySymbolFor
        │           ├── AppSettingsManager.kt      # app-wide currency (StateFlow)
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
    FOOD, TRAVEL, UTILITIES, ENTERTAINMENT, SHOPPING, HEALTH, DRINKS, BEVERAGES, OTHER
}

// entity/ExpenseItem.kt — how one line item's cost is divided among its members
enum class ItemSplitMode { EQUAL, PERCENTAGE, QUANTITY }
```

`Category` has **9** values. `Category` extension functions live in `CategoryExtensions.kt`:
- `displayName(): String`
- `icon(): ImageVector` (Restaurant, Flight, Lightbulb, Movie, ShoppingCart, Favorite, LocalBar, Coffee, Category)
- `color(): Color` — unique colour per category for charts

Adding a `Category` requires updating `displayName`/`icon`/`color` (the PDF reuses `color()`), and (if Gemini should return it) the prompt in `GeminiService`.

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
- **Standard save** (`expenseItems.isEmpty()`): amount parses (`parseAmount`) → amount > 0 cents → at least one selected member → per split type, all in whole cents that sum exactly to the total: EQUAL (`splitEvenly`; spare cents go to the first selected members in member order, e.g. 100 / 3 → 33.34, 33.33, 33.33), PERCENTAGE (sum within 0.01 of 100, every pct > 0, `allocateByWeight`, each share ≥ 1 cent), AMOUNT (each ≥ 1 cent, sum **exactly** equal to the total). Then `updateExpense` or `addExpense`.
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

`Routes` has builder helpers: `group(id)`, `addExpense(id)`, `editExpense(groupId, expenseId)`, `scanBill(id)`.  
`AddExpenseScreen` is reused for add and edit — the `expenseId` param controls mode.  
Transitions: horizontal slide (300 ms) for push/pop. Splash has no enter transition and fades out (400 ms).

---

## Screens

All screens use `Scaffold` + M3 `TopAppBar` and the shared kit in `ui/components/FsKit.kt`. Colours come only from `MaterialTheme.colorScheme` and `MaterialTheme.fs` (see Design System).

### SplashScreen
Unchanged by the M3 redesign and deliberately always dark. Hardcoded colours (bg `#0D0D0D`, icon tile `#F2E8DE`, orange→pink gradient `#FF8040`→`#FF3070`). App icon (`R.mipmap.ic_launcher_foreground` on an `ic_launcher_background` cream tile), "FairShare" title, tagline "Split bills. Not friendships.", feature pills ("Fair splits", "Settle up", "PDF export"). Staged animation (300 + 200 + 200 + 1400 ms delays ≈ 2.1 s) then `onComplete()` → Home.

### HomeScreen
- **Top app bar:** wallet icon on a `primaryContainer` tile, "FairShare" / "Track & settle shared costs", and an **overflow (⋮) menu**: **Your name** (→ `MyNameDialog`: live "Found in N of M groups", member-name chips; blank = clear), **Gemini API key** (→ `ApiKeyDialog`), **Currency** (→ `CurrencyPickerDialog`), **Back up data** (→ `viewModel.createBackup()`), **Restore backup** (system file picker `GetContent("*/*")` → "Restore backup?" confirmation).
- **Pill search** (`SearchPill`, "Search groups or members…") — matches group name, description **or any member's name**; clear button.
- **Balance hero** (`BalanceHeroCard`) — with the user's name matched somewhere: YOUR BALANCE "You're owed / You owe / You're all settled up" + `MonoHero` amount (`myNetTotal`) and **Owed to you** / **You owe** pills (`myOwedTotal` / `myOweTotal`); otherwise ACROSS ALL GROUPS "Total spent". Under a hairline: Groups · Total spent · Pending (compact amounts; safe to sum because currency is app-wide).
- **Name prompt** — `NamePromptCard` (primaryContainer card, "Which member are you?") while no name is set and groups exist.
- **Group list** — "YOUR GROUPS" (or "RESULTS") + count pill, then `GroupCard`s: the group's emoji badge (user data — kept), name, description, right-aligned **your balance** in the group (or total spent when you're not a member), a non-overlapping avatar row (4 + "+N") with a member-count pill, a status pill (No expenses / All settled / "<amount> pending"), and the **settled-% progress bar** with "₹X spent · N% settled". Compact amounts use the private, locale-independent `formatCompact` (k / L / Cr for ₹/₨, k / M otherwise).
- **Extended FAB "New group"** (shrinks to an icon once scrolled) → "New group" dialog: name (required), description, badge emoji from `groupEmojis` (12, 4 per row of 52 dp radio tiles).
- **Empty states:** no groups (with a "New group" button) and no search results (with "Clear search").
- **Backup/restore feedback:** "Working…" dialog while `InProgress`; Toast on `BackupReady` / `RestoreComplete`; error dialog on `Error`.
- `HomeScreen` constructs its own `ApiKeyManager(context)` (same prefs file as the app singleton). Also defines the public `CurrencySelector`.

### GroupScreen
Split across files in `ui/screens/group/`: `GroupScreen.kt` (shell), `ExpensesTab.kt`, `MembersTab.kt`, `BalancesTab.kt`, `ChartsTab.kt`, `GroupDialogs.kt` (`owesPhrase`, `DestructiveDialog`, `AddMemberDialog`, `EditGroupDialog`, `RenameAccountDialog`).
- **Top app bar:** back, emoji + name, a "N members" count pill + description, **add-member** icon, overflow (**Edit group**, **Export PDF**, **Delete group** in error colour). A spinner replaces the overflow while exporting.
- **Stats strip** (`StatsStrip`, a card): Total spent · Expenses · Pending (sum of negative **account-merged** balances; "Settled" in the income colour when < 0.01). Two per row at `fontScale ≥ 1.3`.
- **Tabs:** M3 `PrimaryTabRow` (4 dp-rounded 3 dp indicator) over a swipeable `HorizontalPager`; `PrimaryScrollableTabRow` at `fontScale ≥ 1.3` so labels never wrap. Expenses, Members, Balances, Charts.
- **Plural wording:** `owesPhrase` makes a linked account (a settle-up party whose `memberIds.size > 1`, passed down as `pluralIds`) read as plural — "Rahul & Neha owe you", "The Bhagats owe Asha".

**Tab 1 — Expenses**  
`LazyColumn`: the **settle-up hero** (`SettleUpCard`): YOUR BALANCE "You owe / You're owed / You're settled up" + `MonoHero` amount, up to 3 of your payments (+N more), "Others still have ₹X to settle." when you're square; without "you" GROUP BALANCE "To settle in this group" + the suggested payments and a tip to set a name. Full-width **Settle up** (primary, when you're in a payment) or **View balances** (tonal) pill scrolls to Balances. Then **category filter chips** ("All" + each category that has expenses; shown with ≥ 2 categories; empty-filter state with "Show all"), then expenses grouped by day (`25 NOV 2026` mono header with the day's total). Each `ExpenseCard`: `CategoryTile`, description, "Paid by X · Category", and — with "you" set — a **you lent ₹X** (income) / **you borrowed ₹X** (expense) / not involved / no balance pill (`myExpenseImpact`), else a `/ person` hint; amount (mono) with a chevron; a 48 dp ⋮ (Edit / Delete → confirmation). Tapping the header row expands (150 ms) to:
- itemised → "BILL ITEMS · n" rows (name, a **Tax/fee** tag on adjustment lines, `itemShareLabel`, amount — red when negative) and, when an adjustment was split proportionally, a pending-tone banner;
- standard → "SPLIT BETWEEN n" rows: avatar, name, % (recomputed from amounts), amount.

**Speed-dial FAB** (Expenses tab only): 56 dp primary FAB whose + rotates to × (state "Menu open/closed"); **Scan bill** and **Add manually** actions (label pill + 48 dp tile = one tap target) slide in over a **60 % scrim** (tap to close). No members → "Add a member first" dialog.

**Tab 2 — Members**  
- Top pills: **Add member** (tonal) and **Link members** (outlined; only with ≥ 2 solo members).
- Solo member card: 44 dp tonal avatar, name + **You** badge, email, `BalancePill` ("Owed +₹X" / "Owes −₹X" / "Settled"), and a lock icon (in `membersWithExpenses`) or a remove button → "Remove member?".
- `LinkedAccountCard`: link tile, account name, "Settles as one · N members", rename (`RenameAccountDialog`) and unlink ("Unlink account?") icon buttons, the merged `BalancePill`, and nested member rows without individual balances.
- **Link members** is a `ModalBottomSheet` (`LinkMembersSheet`): account name (auto-fills "A & B" until edited), checkbox rows with avatars, "Link N members".
- `AddMemberDialog` stays open after each add (lists the members) until **Done**.

**Tab 3 — Balances**  
Sections, in order — what to do first, analysis after (so the settle-up button lands on the payments):
- **SETTLE UP** (+ "N payments" pill) — **Record a payment** (outlined pill, ≥ 2 parties), then debt cards (from → to avatars, `owesPhrase`, mono amount coloured for you, **Settle** `FilledTonalButton`), yours first; "All settled up!" card when none.
- The **payment sheet** (`PaymentSheet`, `ModalBottomSheet`): "Settle up" (pre-filled from a debt) or "Record a payment" (payer defaults to you); **Paid by → Paid to** pickers over the settle-up parties (`accountBalances`; a linked account is one party, recorded against its representative); a large mono amount field with a **Full ₹X** chip; live banners — "Partial payment — ₹X will still be owed.", over-payment, "Pick two different people."; date; **Record payment** → `recordPayment`.
- **SETTLED** — "X paid Y" rows with amount · date (mono) and **Undo** → "Remove this payment?" (Remove / Keep) → `deleteSettlement`.
- **TOTAL SPEND** — per-member share = sum of that member's `ExpenseSplit` amounts (settlement-independent). Row 1: name + the amber share; row 2: the "Paid ₹X − gets back ₹Y" formula (linked members: "Paid X · part of <account>"); expands to a per-expense breakdown.
- **WHO PAID WHAT** — one card, per member: amount paid, progress bar and %.

**Tab 4 — Charts**  
"Spending by category": `InteractivePieChart` with the exact total in the hole and a legend row (dot, name, amount, %) for **every** category. "Member balances" (per member, unmerged, non-zero only): `MemberBalanceChart` — signed amount (`+` owed / `−` owes) **and** an Owed / Owes badge on each bar, never colour alone. Empty state when there are no expenses.

**Dialogs:** AddMember, EditGroup (badge emoji ≤ 2 chars, name, description — currency is not editable per group), delete expense, delete group, export error, no-members, rename/unlink account, remove member. Destructive confirmations use `DestructiveDialog` (error-coloured button).

### AddExpenseScreen
Top bar: **✕** (discard — "Discard this expense?" / "Discard changes?" when `hasUnsavedChanges()`), "Add expense" / "Edit expense", and in edit mode a **delete** action (tonal icon button in the expense colour → "Delete expense?" → `AddExpenseViewModel.deleteExpense()`, which closes via `saved`). Full-screen spinner while `isInitializing`. Form:
- **Amount hero** (`MonoHero`, currency prefix) — or **TOTAL FROM ITEMS** (computed) when items exist.
- **Description \***, then **Paid by | Date** side by side (`PaidBySelector`, `ExpenseDateField`; stacked at `fontScale ≥ 1.3`; new expenses default to "you"), then **Category** (`CategoryGrid`: **3 × 3** radio tiles, 2 columns at `fontScale ≥ 1.3`).
- **Split:** one selector — **Equal | Percent | Amount | Itemised** (`FsSegmented`; wrapping chips at `fontScale ≥ 1.3`).
  - Equal / Percent / Amount → `MemberSplitSection`: "SPLIT AMONG · n of m" (+ "/ person" for Equal), a card of checkbox rows (avatar, name, exact cent share or a mono % / amount field).
  - **Itemised** → adds the first item (via "Replace split data?" only when an amount or custom splits would be lost); leaving it asks **"Remove bill items?"** → `onClearItems(type)` (DB-backed items are deleted on save; their total stays as the amount).
  - Items: the shared **`BillItemsSection`** (`ui/components/BillItemsSection.kt`, also used by Scan Bill): "BILL ITEMS · n" + total; the proportional setting (`ProportionalAdjustmentsToggle` — a switch row with an ⓘ button that opens an explanation dialog); then **one card listing every item as a one-line summary** (name — "Untitled item" in pending colour when blank —, who shares it: "Everyone" / names / "Asha 60% · …" / "Asha ×2" / "In proportion to everyone's items", and the amount). Tapping a line opens its **editor — one at a time** (`expandedId`, saveable); a newly added item opens automatically, scanned items start collapsed. The editor uses the dense `FsKit` controls (`CompactField` 40 dp, `MiniChip` / `MiniSegmented` 32 dp): name + collapse; mono amount (`/unit` in QUANTITY) + `= | % | Qty` (TalkBack: "Split equally / by percentage / by quantity"; hidden for proportional adjustment rows, which show `ProportionalSplitNote`); who shares it (`=` member chips, empty = everyone, "/ person"; `%` per-member fields + "Total x%"; `Qty` per-member `×` fields + "n × price = total"); then **Discount** and (in proportional mode) **Tax / fee** chips and **Remove**. **Add item** (outlined pill) below the card.
- Error banner; **sticky bottom Save pill** ("Save expense" / "Save changes", spinner while `isLoading`) that rides above the keyboard. Navigates back on `saved`.

### ScanBillScreen
Three phases; the top bar title/subtitle change ("Scan bill / AI receipt scanner" — "One-time setup" without a key; "Reading your bill / This takes a few seconds"; "Review & assign / Assign items to members").

**Phase 1 — Capture**  
Without a saved key (`hasApiKey == false`): **"Set up bill scanning"** (key tile, explanation, `ApiKeyForm` in a card; scrollable, `imePadding`). With a key: 96 dp document-scanner badge, "Scan a receipt or bill", **Take photo** (primary pill; requests `CAMERA`, then `TakePicture` into a FileProvider URI; disabled until the temp file exists) and **Choose from gallery** (tonal pill, `GetContent`), an error banner after a failed scan, and a **key status card** ("Gemini key saved · Stored on this phone only" + **Change** → `ApiKeyDialog` with `currentApiKey()`). Camera temp file `bill_*.jpg` is created in `cacheDir` on `Dispatchers.IO` and deleted in `DisposableEffect.onDispose`. The system camera is used on purpose (no in-app viewfinder).

**Phase 2 — Processing**  
Progress ring around a receipt icon, "Analysing your bill…".

**Phase 3 — Review & Assign**  
- TOTAL FROM ITEMS hero, Description, **Paid by | Date** (defaults to you; date defaults to the receipt's printed date when plausible — `receiptDateMillis`: not in the future, ≤ 1 year old), `CategoryGrid`.
- The shared `BillItemsSection` (see AddExpenseScreen): proportional switch + ⓘ, collapsed item summaries with one open editor, **Add item**.
- **Receipt total check** (`ReceiptTotalCheck`, only when `receiptTotal != null`): income banner "Items match the receipt total", or a pending banner "Items don't match the receipt" with the over/short hint. Advisory only.
- **Member summary** card — per-member totals from `memberTotals()` (pending colour) plus Total.
- Error banner; sticky **Save expense** pill.

In REVIEW, the top-bar back and system back (`BackHandler`) show "Discard this bill?" → `resetToCapture()`; other phases pop the screen. The REVIEW state is snapshotted (`encodeScanReview`) into `SavedStateHandle["scan_review"]` and restored after process death (a scan still in PROCESSING is not); leaving REVIEW clears it.

### ApiKeyForm / ApiKeyDialog *(component, `ApiKeyDialog.kt`)*
`ApiKeyForm(initialKey, onSaved, externalError)` — three numbered steps (open AI Studio → "Create API key" → paste here), a **Get a free key** tonal pill (opens `GeminiService.API_KEY_URL` via `LocalUriHandler`), a masked mono field with **Paste** (clipboard, through `cleanApiKey`, which strips whitespace / line breaks / quotes) and show/hide, **Verify & save** (calls `GeminiService.validateKey`; only invokes `onSaved` once Google accepts the key; inline error banner otherwise; key text is `rememberSaveable` because the user leaves for the browser), and a **privacy note** (the key stays on the phone and is only sent to Google). The caller persists the key. Used by:
- `ScanBillScreen` — the "Set up bill scanning" panel (key set up **before** a photo is taken), and the capture screen's **Change** key action.
- `ApiKeyDialog(currentKey, onSave, onDismiss)` — `AlertDialog` wrapper, pre-filled with the stored key, opened from HomeScreen's overflow menu.
Don't assume a key format — Google keys have started with `AIza` and with `AQ.`.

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
- The prompt restricts `category` to the original 7 values (FOOD, TRAVEL, UTILITIES, ENTERTAINMENT, SHOPPING, HEALTH, OTHER) — Gemini never returns DRINKS/BEVERAGES.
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

File: `util/PdfExporter.kt`

- `export(group, members, expenses, splits, balances, debts, settlements = [], expenseItems = [], itemShares = [], currencySymbol = currencySymbolFor(group.currencyCode)): Uri`. Callers pass the live app-wide symbol; the default is a legacy fallback.
- Output: `cacheDir/FairShare_<groupName with non-alphanumerics → _>.pdf`, returned as a FileProvider URI (`${packageName}.provider`, `cache-path`). `GroupScreen` shares it via `ACTION_SEND` chooser "Share Expense Report".
- Format: A4 (595 × 842 pt), 40 pt margins, the app's **light palette** (ink #18181B / #52525B / #71717A, emerald #00633F, income/expense/pending tones). Fonts: the bundled variable fonts loaded with `ResourcesCompat.getFont`, weight set per `Paint` via `fontVariationSettings = "'wght' N"` (titles Plus Jakarta Sans, text Instrument Sans, figures Spline Sans Mono). All amounts go through `formatMoney` (minus before the symbol, grouping, locale-independent) and percentages through `formatPercent`. Text that might overflow is shortened by measured width (`fit`).
- **Page 1 (summary):** emerald header band ("FairShare / Expense report", generated timestamp, "Amounts in ₹"), group emoji + name + description, period (mono), **KPI strip** (Total spent / Expenses / Members), **MEMBER BALANCES** table, **PAYMENTS TO SETTLE** (outstanding debts on expense-tone rows — "X owes Y", plural "owe" for linked accounts — then recorded settlements on income-tone rows "X paid Y · Settled <date>"), **SPENDING BY CATEGORY** (table: swatch, name, amount, % — and a donut with the exact total in the hole). If the category section doesn't fit under the balances it gets **its own page** (`drawCategorySection`), and the ledger starts one page later. Footer on every page.
- **Member balances table** receives **account-merged** balances: a linked account gets one row (Paid/Share summed over `MemberBalance.memberIds`) followed by an indented `· name` sub-row per member with their own Paid/Share and no Balance.
- **Share column** = sum of raw `ExpenseSplit.amount` for that member (`memberShareMap`), NOT derived from `netBalance`.
- **Ledger pages:** emerald band "Expense ledger · n expenses · Page p", columns Date (mono) / Description / Paid by / Category chip (the category's light tile colours) / Amount, sorted `date DESC`. Under each expense: split lines `· name`, %, amount; then for itemised expenses **BILL ITEMS** — each item two lines: `▸ name` (+ a **Tax / fee** tag for adjustment lines) and amount (red when negative), then a detail line: the shared `itemShareLabel()` (everyone → "All members (equal)"), prefixed with "In proportion to each person's items" for proportional adjustments or "qty × unit price" for QUANTITY items. Grand total at the end.
- **Page-break math:** `blockH = ROW_H (16) + splits × SPLIT_H (12) + [ITEM_LBL (11) + items × ITEM_H (21)]`; a new page starts when `y + blockH + GAP_H (7) > PH − 60`.
- `categoryColorInt` is `Category.color().toArgb()` — one palette for the app and the PDF.

---

## Charts

File: `ui/components/Charts.kt`

- `ChartEntry(label, value: Double, color)`.
- `InteractivePieChart(entries, modifier, chartSize = 220.dp, currencySymbol, holeColor = fs.card)` — donut on `Canvas` (inner radius 62 %). Tapping a slice (or its legend row) highlights it (others dim to 30 %, a gap separates it) and shows its amount, label and % in the hole; otherwise the hole shows the exact total. The legend lists every entry (dot, name, mono amount, %).
- `MemberBalanceChart(balances: List<Pair<name, net>>, currencySymbol)` — per row: name, signed amount (`+₹` / `−₹`), an Owed / Owes badge, and a bar scaled to the largest |balance| in the income / expense colour.

---

## Design System

Material 3, **light and dark** (follows the system; `FairShareTheme(darkTheme = isSystemInDarkTheme())`). **No dynamic colour** — the brand and the money tones never shift with the wallpaper. Splash stays dark.

### Colour (`theme/Color.kt`)
- `LightScheme` / `DarkScheme` — neutral zinc surfaces with **no green tint**; emerald only for primary actions, active states and money owed to you.

| Role | Light | Dark |
|---|---|---|
| primary / onPrimary | #00633F / #FFFFFF | #78DAA6 / #003822 |
| primaryContainer / on | #C6FFDB / #002112 | #0A5236 / #C6FFDB |
| secondary / container | #436651 / #C2E9CF | #A9CFB6 / #2B4E3B |
| tertiary (not used for money) | #8F3B3B | #FFB3B0 |
| error / container | #BA1A1A / #FFDAD6 | #FFB4AB / #7A161A |
| background = surface | #FAFAFA | #0B0B0D |
| surfaceContainerLowest … Highest | #FFFFFF, #F4F4F5, #EEEEF0, #E4E4E7, #D4D4D8 | #070708, #141416, #1A1A1D, #232327, #2E2E33 |
| onSurface / onSurfaceVariant | #18181B / #52525B | #F2F2F4 / #A8A8B0 |
| outline / outlineVariant | #71717A / #D4D4D8 | #6E6E78 / #36363C |

- **`MaterialTheme.fs`** (`FairShareColors` via `LocalFairShareColors`): fixed money tones, each a `ToneSet(color, onColor, container, onContainer)` — **income** (owed to you / settled), **expense** (you owe / borrowed), **pending** (unsettled / proportional adjustments) — plus `card` (light #FFFFFF, dark #141416), `cardBorder` (light hairline #E4E4E7, none in dark — white cards on #FAFAFA would otherwise vanish) and `isDark`. `toneFor(amount)` picks income / expense / null. Never colour-only: pair a tone with a sign, word or icon.
- **Tonal pairs** derived from a stored hue (any `avatarColor` in the DB works): `avatarColors(hue, dark)` (solid container + initial colour, ≥ 4.5:1) and `categoryTileColors(accent, dark)` (tinted tile + darker icon in light mode, ≥ 3:1). Checked by `TonalPairsTest`.

### Typography (`theme/Type.kt`)
Three bundled variable fonts (`res/font`, each weight a `FontVariation` instance):
- **Plus Jakarta Sans** — headlines and titles: headlineLarge 32 / headlineMedium 24 / headlineSmall 20 (Bold / SemiBold / SemiBold), titleLarge 20 Bold, titleMedium 16, titleSmall 14 SemiBold. No `displayLarge` on purpose.
- **Instrument Sans** — body and labels: bodyLarge 16 / bodyMedium 14 / bodySmall 13 Regular; labelLarge 14 / labelMedium 12 / labelSmall 11 SemiBold.
- **Spline Sans Mono** — **only** money, percentages and dates (never prose): `MonoHero` 28 Bold, `MonoAmount` 15 SemiBold, `MonoCaption` 12 Medium (all `tnum`). The font has no ₹ glyph; Android falls back for that one character.
- All styles have explicit line heights; text scales with the system font.

### Shape, spacing, motion (`theme/Shape.kt`)
`Radius`: sm 6 (badges), default 12 (inputs, item rows, icon tiles), md 16 (cards, FABs), lg 20 (hero cards), xl 28 (sheets, dialogs); `ShapeFull` for pills, chips, search, primary buttons. `Space`: 8 dp grid (4 dp micro-step), 16 dp page margin, 24 dp section gap, 88 dp FAB clearance. `Motion`: 150 ms EaseOut for chips / tabs / expanding cards; 250 ms decelerate `CubicBezierEasing(0.2, 0, 0, 1)` with a 60 % scrim for sheets and the speed-dial. Elevation is tonal (surface steps), not shadows.

### Kit (`ui/components/FsKit.kt`)
`FsCard` (standard card), `HeroCard` (surfaceContainer, 20 dp), `SectionLabel` (uppercase heading), `MemberAvatar`, `CategoryTile`, `TonePill`, `BalancePill` ("Owed +₹X" / "Owes −₹X" / "Settled"), `MoneyText`, `CountPill`, `PrimaryPillButton` / `TonalPillButton` / `OutlinedPillButton`, `FsSegmented` (M3 single-choice segmented row with TalkBack labels), `fsFieldColors()` (filled tonal fields, outline only when focused), `FieldLabel`, `MessageBanner` (tone banners), `EmptyState`, `Hairline`. Use these instead of styling raw `Box`es.

### Category colours (charts, tiles, PDF)
FOOD #EF5350 · TRAVEL #29B6F6 · UTILITIES #FFCA28 · ENTERTAINMENT #66BB6A · SHOPPING #7E57C2 · HEALTH #EC407A · DRINKS #FF7043 · BEVERAGES #26C6DA · OTHER #78909C. Icons are Material icons (`Category.icon()`); emojis are used only for the user-chosen group badge.

### Avatar colours
12-colour `avatarPalette`, assigned deterministically: `avatarPalette[abs(name.hashCode()) % 12]` via `nameToAvatarColor(name)`. Displayed through `avatarColors()` tonal pairs.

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

12. **Settle-up views use account-merged balances.** `simplifiedDebts`, the GroupScreen "PENDING" stat, the user's own balance (`myBalance`), `mergedBalancesPerGroup` (home), the Members-tab account cards and the PDF balance table all use `mergeBalancesByAccount` output. `calculateBalances` itself stays per member; per-person views (charts, total spend, member badges) use unmerged `balances`.

13. **Currency is app-wide.** Read it from `AppSettingsManager.currencyCode` (exposed as `currencySymbol` in each UI state). Do not reintroduce per-group currency display from `Group.currencyCode`.

14. **QUANTITY items store the total in the DB, but the form edits the unit price.** `ItemFormState.amount` is the unit price; `parsedAmount` (unit × Σqty) is what is saved; the edit loader divides back by Σqty.

15. **Dialog state must survive rotation.** Use `rememberSaveable` for dialog flags and typed text; keep confirmation targets as saveable **ids** looked up in live state (entities can't go in a Bundle; if the row disappears the dialog just closes). Forms with view-model state snapshot themselves into `SavedStateHandle` (see `FormStateJson.kt`).

16. **Accessibility conventions.** Every tappable thing is ≥ 48 dp (M3 `IconButton` / chips / `Tab`, `TapTarget` around small visuals, or `heightIn(min = MinTouchTarget)`), has a role (`clickable(role = …)`, `selectable(role = RadioButton/Tab)` for single choice, `toggleable(role = Checkbox/Switch)` for on/off), and is labelled (icon `contentDescription`, or `clearAndSetSemantics { contentDescription = … }` when the visible text is a symbol like `+/−` or `=`). Don't fade interactive text with `alpha` (it drops contrast below 4.5:1). Money is never shown by colour alone — pair income/expense tones with a sign, word or icon. Never put a fixed `height` around text — use `heightIn(min = …)` so it grows with the system font; layouts with several side-by-side labels switch to a wrapping/2-column layout at `LocalDensity.current.fontScale ≥ 1.3`. The one exception to 48 dp is the open bill-item editor's dense controls (`CompactField` 40 dp, `MiniChip` / `MiniSegmented` 32 dp, ≥ 6 dp apart), which repeat per line item.


17. **Colours come from the theme.** Use `MaterialTheme.colorScheme` and `MaterialTheme.fs` (income / expense / pending, card, cardBorder) — no hex colours in screens (the splash and the PDF palette are the only exceptions). Both light and dark must work; there's no dynamic colour. Mono (`MonoHero` / `MonoAmount` / `MonoCaption`) is for figures and dates only.

---

## Testing

- **Migration tests** (`data/db/MigrationTest.kt`, Robolectric): build old databases (v1 by hand, v9 from `app/schemas/9.json`), open them with `AppDatabase.build()` so every migration runs and Room validates the result against the entities, then check the data. Add a case for every new migration.
- Unit tests (JUnit 4.13.2, plain JVM): `data/model/AccountMergeTest.kt` (`BalanceMath.kt` is pure), `MoneyTest.kt` (cent allocation, no phantom balance after 30 equal splits, locale-independent parse/format under `Locale.GERMANY`), `ItemSplitCentsTest.kt` (itemised splits sum exactly incl. discounts, unassigned items rejected, QUANTITY edit round-trip), `MoneyRepairTest.kt` (`computeMoneyFixes`), `ui/screens/FormStateJsonTest.kt` (form snapshot round-trips, corrupt snapshots ignored), `ui/components/ApiKeyFormTest.kt` (`cleanApiKey`), `data/model/LegacyItemAssignmentsTest.kt` (`legacyItemShares`), `data/model/MeTest.kt` (name matching, linked-account balance, expense impact), `util/ExpenseDatesTest.kt` (picker ↔ local day across time zones, receipt-date validation) and `ui/screens/scan/ProportionalAdjustmentsTest.kt` (`ScanBillUiState.effectiveItems` / `memberTotals` / `totalMismatch` — proportional vs equal adjustments, discount sign, QUANTITY conversion, fallback), `data/model/MoneyFormatTest.kt` (`formatMoney` grouping, minus placement, rounding, locale independence; `formatPercent`) and `ui/theme/TonalPairsTest.kt` (avatar / category tile / money-tone contrast in both themes).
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
| Compose BOM | 2024.12.01 | ui, ui-graphics, material3, material-icons-extended, animation; ui-tooling (debug only) |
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
- **`formatCurrency` vs `formatCompact`** — `HomeScreen` has a private compact formatter (k / L / Cr for ₹/₨, k / M otherwise) for tight spots; `formatCurrency` uses full precision. Both are locale-independent.
- **Duplicate UI components** — resolved: `ItemFormState`, `BillItemsSection`, `PaidBySelector` and `CategoryGrid` are shared (`ui/screens/ItemFormState.kt`, `ui/components/BillItemsSection.kt`, `ui/components/ExpenseFormFields.kt`); the PDF reuses `Category.color()`. Remaining: the split math (`rawItemShares`) has one implementation, but the two screens still have separate (now small) bodies.
- **`expense_splits.percentage` is 0.0 for EQUAL, AMOUNT and itemised splits** — only meaningful for PERCENTAGE. All display/export code recalculates percentage from `amount / expense.amount * 100`.
- **API key stored as plaintext** — `ApiKeyManager` uses unencrypted `SharedPreferences`. Would need `EncryptedSharedPreferences` for a shared/enterprise deployment.
- **Schemas before v9 were never exported** — `MigrationTest` rebuilds v1 by hand and v9 from `app/schemas/9.json`. Future migrations: add a test that starts from the exported JSON of the previous version.
- **No instrumented (device) tests** — JVM unit tests plus Robolectric `MigrationTest` (real SQLite; v1 → current and v9 → v10, with Room's schema validation). Not covered: ViewModel validation paths and a backup ZIP round-trip.
