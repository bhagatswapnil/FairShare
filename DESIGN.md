# FairShare — Design Document

> UI / UX reference for the FairShare Android app (`com.splitexpense`), based on the captured screens in [`screenshots/`](screenshots/) and the theme sources in `app/src/main/java/com/splitexpense/ui/theme/`.
> Screens were captured on a 1080 × 2340 px emulator at 416 dpi (**1 dp ≈ 2.6 px**, ≈ 415 dp wide) with the demo seed from `screenshots/seed/` (user name "Swapnil", currency INR).
> Measurements in dp below are from code where the code has a value and from screenshots (marked ≈) where it doesn't.

---

## 1. Design principles

| Principle | How it shows up |
|---|---|
| **Graphite Mono** | A near-black, dark-only UI ("graphite" greys) with **every glyph in a monospace face**. Numbers line up in columns and amounts read like a ledger or receipt. |
| **Money first** | The largest and most colourful text on every screen is an amount: the summary banner, the YOUR BALANCE card, the ₹ amount field, the TOTAL FROM ITEMS block. |
| **Colour means something** | Colour is used for meaning, not decoration: **green = you're owed / positive / primary action**, **red = you owe / negative / destructive**, **amber = pending / needs attention / adjustments**. Everything else is greyscale. Category colours appear only on icons and charts. |
| **Personal by default** | Once the user sets their name, the app says "you": *You're owed ₹12438.81*, *you borrowed ₹616.67*, *Arjun owes you*, *Swapnil (you)*. |
| **Flat, outlined surfaces** | No shadows. Depth comes from three stepped surface greys plus 1 dp borders. |
| **Answer first, details later** | The settle-up card sits on top of the expense list. The Balances tab opens with SETTLE UP, and analysis comes after. Expense cards expand in place for the breakdown. |
| **Forgiving** | Every destructive action has a confirmation. Unsaved forms ask before discarding. Recorded payments can be undone. |

---

## 2. Screenshot index

| # | File | What it shows |
|---|---|---|
| 01 | `01_splash.png` | Splash: cream app-icon tile, wordmark, tagline, feature pills |
| 02 | `02_home.png` | Home: app bar, search, summary banner, group cards |
| 03 | `03_home_scrolled.png` | Home scrolled: settled group ("All settled ✓") |
| 04 | `04_home_menu.png` | Home overflow menu (Your name, Gemini API Key, Currency, Backup, Restore) |
| 05 | `05_dialog_your_name.png` | "Your name" dialog with member chips and match count |
| 06 | `06_dialog_api_key.png` | Gemini API key dialog (numbered steps, Get a free key, Verify & save) |
| 07 | `07_dialog_currency.png` | App Currency picker |
| 08 | `08_dialog_create_group.png` | Create Group dialog with emoji grid |
| 09 | `09_home_search.png` | Home search filtering |
| 10 | `10_group_expenses.png` | Group: stats strip, tabs, YOUR BALANCE card, expense cards grouped by day |
| 11 | `11_expense_itemised_expanded.png` | Itemised expense expanded (items, assignee labels, GST, discount) |
| 12 | `12_expense_split_expanded.png` | Standard expense expanded (per-member split %) |
| 13 | `13_expense_options_menu.png` | Expense ⋮ menu (Edit / Delete) |
| 14 | `14_group_empty.png` | Empty group: "No expenses yet" empty state |
| 15 | `15_group_speed_dial.png` | Speed-dial open on an empty group |
| 16 | `16_dialog_no_members.png` | "Add a member first" dialog |
| 17 | `17_dialog_add_member.png` | Add Members dialog (stays open, Done to close) |
| 18 | `18_group_options_menu.png` | Group overflow menu (Edit Group, Export PDF, Delete Group in red) |
| 19 | `19_dialog_edit_group.png` | Edit Group dialog |
| 20 | `20_group_members.png` | Members tab: solo members, linked account card, lock icons |
| 21 | `21_dialog_link_members.png` | Link Members dialog (checkboxes, auto-named "Arjun & Priya") |
| 22 | `22_dialog_rename_account.png` | Rename Account dialog |
| 23 | `23_group_balances.png` | Balances: SETTLE UP debts, SETTLED history, TOTAL SPEND |
| 24 | `24_group_balances_scrolled.png` | TOTAL SPEND rows incl. "part of Rahul & Neha" |
| 25 | `25_group_balances_who_paid.png` | WHO PAID WHAT bars with % |
| 26 | `26_balances_total_spend_expanded.png` | TOTAL SPEND row expanded to per-expense breakdown |
| 27 | `27_dialog_settle_up.png` | Settle up dialog pre-filled with the debt |
| 28 | `28_dialog_partial_payment.png` | Partial payment hint ("₹3248.98 will still be owed") |
| 29 | `29_dialog_remove_payment.png` | "Remove this payment?" (Undo) confirmation |
| 30 | `30_group_charts.png` | Charts: donut + legend, member balance bars |
| 31 | `31_charts_slice_selected.png` | Donut with a selected slice (others dimmed, value in hole) |
| 32 | `32_charts_member_balances.png` | MEMBER BALANCES horizontal bars |
| 33 | `33_group_speed_dial_open.png` | Speed-dial over a populated list |
| 34 | `34_add_expense.png` | Add Expense (blank): amount hero, description, paid by, date, category grid, split |
| 35 | `35_add_expense_split_equal.png` | Equal split with live ₹/person |
| 36 | `36_add_expense_split_percent.png` | Percent split inputs |
| 37 | `37_add_expense_split_amount.png` | Amount split inputs |
| 38 | `38_dialog_replace_split.png` | "Replace split data?" warning when switching to items |
| 39 | `39_add_expense_item_quantity.png` | Bill item in qty mode (/unit, × fields, units × price line) |
| 40 | `40_add_expense_items_equal.png` | Bill items: proportional toggle, equal-split chips, ₹/person |
| 41 | `41_add_expense_item_percent.png` | Bill item in % mode with "Total: 100.0% ✓" |
| 42 | `42_add_expense_adjustment_proportional.png` | Tax line ticked → "∝ Split in proportion to each person's items" |
| 43 | `43_add_expense_items_total.png` | TOTAL FROM ITEMS computed amount header |
| 44 | `44_dialog_discard_expense.png` | "Discard this expense?" |
| 45 | `45_edit_expense_loading.png` | Edit Expense initial loading state |
| 46 | `46_edit_expense_itemised.png` | Edit Expense (itemised) top of form |
| 47 | `47_edit_expense_items.png` | Edit Expense item rows |
| 48 | `48_dialog_date_picker.png` | Material date picker (future days blocked) |
| 49 | `49_paid_by_dropdown.png` | Paid By dropdown with avatars |
| 50 | `50_scan_bill_capture.png` | Scan Bill capture phase (Take Photo / Choose from Gallery) |
| 51 | `51_scan_bill_key_setup.png` | Scan Bill one-time key setup panel |
| 52 | `52_dialog_delete_expense.png` | Delete expense confirmation |
| 53 | `53_dialog_delete_group.png` | Delete group confirmation |
| 54 | `54_export_pdf_share.png` | PDF export → system share sheet |
| 55 | `55_pdf_report_page1.png` | PDF report, page 1 (rendered from the exported file) |

**Not captured:** Scan Bill *Processing* and *Review & Assign* phases (they need a real Gemini call with the user's key; see §8.6 for the spec), the restore-backup confirmation (needs a file picked), backup toasts, the export-error dialog, and the remove-member confirmation (every seeded member has expenses, so all show the lock).

---

## 3. Colour

### 3.1 Core palette (`ui/theme/Color.kt`, "Graphite Mono")

| Token | Hex | Role |
|---|---|---|
| `Bg` | `#0D0D0D` | Page background, splash/window background, text on neon buttons |
| `Surface1` | `#141414` | App bars, stats strip, layer-1 cards |
| `Surface2` | `#1C1C1C` | Card interiors, dialogs, menus |
| `Surface3` | `#242424` | Text fields, chips, icon-button tiles, secondary buttons |
| `Border` | `#2E2E2E` | Default 1 dp stroke, dividers |
| `BorderHi` | `#3A3A3A` | Focused/selected stroke, speed-dial tiles |
| `Text1` | `#F5F5F5` | Primary text, group-screen FAB fill |
| `Text2` | `#BBBBBB` | Secondary text (descriptions, "Paid by …") |
| `Text3` | `#909090` | Hints, labels, section headers (≥ 4.86:1 on every surface) |
| `NeonGreen` | `#4AFF8C` | Positive balance, primary CTA, active tab indicator, selected chips/checkboxes |
| `NeonGreenDim` | `#1F4AFF8C` | Green tint (12 % alpha) behind "Settle" buttons, settled chips |
| `NeonRed` | `#FF5F5F` | Negative balance, "you borrowed", destructive actions, remove-item ✕ |
| `NeonRedDim` | `#1FFF5F5F` | Red tint behind the remove-item button and debtor avatars |
| `AmberAccent` | `#FFB830` | PENDING amounts, pending chips, TOTAL SPEND amounts, proportional toggle, linked-account icon |
| `AmberDim` | `#1FFFB830` | Amber tint behind the proportional-adjustments CTA and pending chips |

The `…Dim` tokens all use alpha `0x1F` (≈ 12 %), so tints keep the hue but never compete with text.

### 3.2 Material 3 scheme mapping (`Theme.kt`)

`FairShareTheme` always uses `darkColorScheme` (`GraphiteScheme`); there is no light theme.

| M3 role | Value | | M3 role | Value |
|---|---|---|---|---|
| primary / onPrimary | NeonGreen / Bg | | background / onBackground | Bg / Text1 |
| primaryContainer / on | `#0D2818` / NeonGreen | | surface / onSurface | Surface1 / Text1 |
| secondary / onSecondary | AmberAccent / Bg | | surfaceVariant / on | Surface2 / Text2 |
| secondaryContainer / on | `#2D1F00` / Amber | | surfaceContainer(Low/High) | Surface2 (Surface1 / Surface3) |
| tertiary / container | Text2 / Surface3 | | outline / outlineVariant | Border / BorderHi |
| error / errorContainer | NeonRed / `#2D0C0C` | | scrim | `#CC000000` (80 % black) |
| inverseSurface / inverseOnSurface | Text1 / Bg | | inversePrimary | `#006B30` |

### 3.3 Semantic usage

| Meaning | Colour | Examples |
|---|---|---|
| You're owed / positive / settled | NeonGreen | "You're owed ₹12438.81", "+₹19006.87", "Settled" stat, "you lent ₹2671.48", "All settled ✓", "(you)" suffix |
| You owe / negative | NeonRed | "You owe ₹5438.80", "₹-6248.98", "you borrowed ₹616.67", debtor names in debt rows |
| Pending / attention | AmberAccent | "₹31445.68 PENDING", "₹31.4k pending" chip, TOTAL SPEND figures, proportional-adjustments CTA, receipt-total mismatch warning |
| Destructive | NeonRed text | "Delete Group" menu item, Delete/Remove/Discard/Continue dialog buttons |
| Neutral / not involved | Text2 / Text3 | "You're settled up", "not involved" |

### 3.4 Category colours (`CategoryExtensions.kt` → `Category.color()`, shared with the PDF)

| Category | Icon (Material) | Colour |
|---|---|---|
| Food | Restaurant | `#EF5350` |
| Travel | Flight | `#29B6F6` |
| Utilities | Lightbulb | `#FFCA28` |
| Entertainment | Movie | `#66BB6A` |
| Shopping | ShoppingCart | `#7E57C2` |
| Health | Favorite | `#EC407A` |
| Drinks | LocalBar | `#FF7043` |
| Beverages | Coffee | `#26C6DA` |
| Other | Category | `#78909C` |

On expense cards the category icon is drawn in its colour on a ~15 % tint of the same colour in a rounded-square tile (see `10_group_expenses.png`). In the category grid, a selected tile gets a border and tint in the category colour (Food selected = red outline in `36_…`; Other = grey-blue in `34_…`).

### 3.5 Avatar colours

12 Material-600 colours, picked deterministically by `abs(name.hashCode()) % 12`:

`#E53935 #D81B60 #8E24AA #5E35B1 #3949AB #1E88E5 #039BE5 #00ACC1 #00897B #43A047 #7CB342 #F4511E`

Avatars are filled circles with the white first initial. In debt rows (Balances) the avatar is a **red-tinted ring** with a red initial, marking the debtor.

### 3.6 Brand / splash colours (hard-coded in `SplashScreen.kt`)

Background `#0D0D0D` with a faint grid. Icon tile is cream `#F2E8DE` (the adaptive-icon background). Icon glyph has an orange → pink gradient `#FF8040 → #FF3070`. This warm gradient is the **only** place the brand colour appears. Inside the app the accent is neon green.

### 3.7 Contrast

`Text3` was raised from `#808080` to `#909090` so hints pass WCAG AA (≥ 4.5:1) on Surface2/3. `screenshots/seed/contrast.py` checks the ratios. Interactive text is never faded with `alpha`.

---

## 4. Typography

**Every text style uses `FontFamily.Monospace`** (Droid Sans Mono / Noto Sans Mono on Android). This is the defining trait of the app. Sizes follow the Material 3 scale (raised 2–3 sp from an earlier, too-small set).

| Style | Size / weight / tracking | Typical use (from screenshots) |
|---|---|---|
| `displaySmall` | 36 sp Bold, −0.5 | Amount hero value ("0.00", "₹3233.50") |
| `headlineLarge` | 28 sp Bold, −0.5 | Splash wordmark (scaled up), YOUR BALANCE headline |
| `headlineMedium` | 24 sp SemiBold, −0.3 | Dialog titles ("Link Members", "Settle up") |
| `headlineSmall` | 21 sp SemiBold, −0.2 | Summary-banner figures |
| `titleLarge` | 20 sp Bold, −0.3 | App-bar titles ("FairShare", "Goa Trip"), group-card names |
| `titleMedium` | 16 sp SemiBold, −0.1 | Expense descriptions, member names, button labels |
| `titleSmall` | 14 sp SemiBold | Amounts in rows, tab labels (selected) |
| `bodyLarge` | 16 sp | Field input text |
| `bodyMedium` | 14 sp | Descriptions, dialog body |
| `bodySmall` | 13 sp | "Paid by …" lines, secondary row text |
| `labelLarge` | 13 sp Medium, +0.5 | Chips, small buttons |
| `labelMedium` | 12 sp Medium, +0.8 | **UPPERCASE section headers** ("ACTIVE GROUPS", "SETTLE UP", "PAID BY", "CATEGORY") |
| `labelSmall` | 11 sp Medium, +0.8 | Stat captions ("TOTAL SPENT", "PENDING"), app-bar subtitles |

**Typographic conventions**

- **Section headers and captions are UPPERCASE, tracked (+0.8 sp), in `Text3`**: `ACTIVE GROUPS`, `YOUR BALANCE`, `SPLIT AMONG`, `BILL ITEMS · 2 · ₹1440.00`.
- **App-bar subtitle** is an UPPERCASE tagline under the title: `TRACK & SETTLE SHARED COSTS`, `NEW TRANSACTION`, `AI-POWERED RECEIPT SCANNER`, `BEACH WEEK WITH THE GANG · 5 MEMBERS`.
- **Day headers** in the expense list are uppercase dates: `25 NOV 2026`.
- **Amounts** always use the currency symbol with no space and 2 decimals (`formatCurrency`): `₹1850.00`. The one exception is Home, which uses a compact format (`₹83.7k`, `₹1.5L` — Indian lakh) because space is tight.
- All text scales with the system font size. Nothing has a fixed height around text (`heightIn(min = …)`), and at `fontScale ≥ 1.3` multi-column rows (stats strip, category grid) switch to 2 columns.

---

## 5. Layout, spacing & shape

### 5.1 Grid & spacing

The base unit is **4 dp**. These are the most frequent values in the UI code:

| Value | Count | Typical use |
|---|---|---|
| 8 dp | 45 | Gaps between list cards, icon ↔ text, chip spacing |
| 16 dp | 39 | **Screen gutters on Home** and in forms, card inner padding |
| 12 dp | 37 | **Screen gutters on Group tabs**, card padding, field spacing |
| 10 dp / 6 dp | 32 / 31 | Compact padding inside rows, chips, pills |
| 4 dp / 2 dp | 22 / 18 | Title ↔ subtitle, label ↔ value |
| 20 dp / 24 dp | 21 / 9 | Section separation, dialog padding |
| 40 dp / 56 dp | — | Avatar/icon-tile size; FAB size |

Layout rhythm, measured from the screenshots:
- **Screen gutter** ≈ 16 dp on Home, add/edit forms and dialogs; ≈ 12 dp on Group tabs (wider cards for amounts).
- **Card-to-card gap** ≈ 8 dp. **Section gap** ≈ 20–24 dp, with an uppercase header between sections.
- **App bar** ≈ 78 dp below the status bar. 40 dp rounded-square icon-button tiles on Surface3 with ≥ 48 dp touch targets. A 1 dp `Border` divider below.
- **List rows**: at least 48 dp. Member/debt rows ≈ 64–72 dp. Expense cards grow with content (≈ 88 dp collapsed).

### 5.2 Corner radii

| Radius | Uses |
|---|---|
| `CircleShape` | Avatars, step numbers, radio/selected day in the date picker, settled-check badge |
| 4 dp / 6 dp | Chips, count pills ("3 txns", "4 groups"), progress bars, small tags |
| 8 dp | Text fields, category tiles' inner icon box, member chips, small buttons ("Undo", "Settle") |
| 10 dp / 12 dp | List cards (expenses, members, debts), icon-button tiles, speed-dial mini-buttons, segmented control |
| 14 dp / 16 dp | Large cards (group cards, YOUR BALANCE card, chart cards, amount hero, linked-account card), 56 dp FAB |
| 28 dp | Dialogs (M3 default), pill buttons ("Link", "Save", "Verify & save") |

### 5.3 Elevation & borders

The UI is **flat**. Cards are a lighter surface (Surface1/2) on `Bg` with a **1 dp `Border` stroke**. Emphasis comes from **coloured borders**, not shadows:
- YOUR BALANCE card: green border (owed) or red border (owe).
- Selected category tile / focused text field: category colour or NeonGreen border.
- Proportional-adjustments CTA: amber border on AmberDim.
- Dialogs sit on an 80 % black scrim (`#CC000000`).

### 5.4 Iconography

- **Material Icons Extended** (filled), ~40 in use, tinted `Text1`/`Text2` or a semantic colour. R8 strips the rest from release builds.
- **Emoji** are the group "avatars" (🏖️ 🏠 🍕 🎸, 12 options in the picker) in a 56 dp rounded tile on Surface3.
- Icon tiles: 40 dp rounded square (Surface3, 12 dp radius) with a 20–24 dp glyph.
- Symbols stand in for some words: `+/−` (discount switch), `=` `%` `qty` (item split modes), `×` (quantity), `∝` (proportional), `✓` (valid). Each has a spoken label via `clearAndSetSemantics`.

---

## 6. Motion

| Interaction | Motion |
|---|---|
| Screen push/pop | Horizontal slide, 300 ms (`AppNavigation`) |
| Splash → Home | Staged reveal (icon → title → tagline → pills; 300 + 200 + 200 ms, then a 1.4 s hold, ≈ 2.1 s total), splash fades out over 400 ms, Home has no enter transition |
| Speed-dial | Main FAB swaps ✚ ↔ ✕. Mini-actions *Scan Bill* / *Add Manually* use `fadeIn + slideInVertically` |
| Tabs | `HorizontalPager` (swipe or tap). The 2–3 dp green indicator follows the page |
| Expense card expand | Tap the header row. Chevron rotates (⌄ → ⌃) and details expand in place |
| Donut chart | Tapping a slice or legend row dims the other slices, adds a gap border, fills the legend row with a green tint, and swaps the centre label to the slice's amount/label/% |
| Dialogs / menus | M3 default fade + scale |
| Edit-mode load | Spinner for at least 300 ms (`MIN_INIT_MS`) so it doesn't flash |

---

## 7. Component catalogue

### 7.1 App bars
- **Home** (`02`): title "FairShare" (titleLarge) + uppercase subtitle, a ⋮ icon tile on the right, and a full-width **search field** below (Surface3, 8–10 dp radius, 🔍 leading icon, placeholder "search groups…", ✕ clear when filled).
- **Group** (`10`): back tile, emoji + group name, subtitle `DESCRIPTION · N MEMBERS` (ellipsised), then an **add-member** tile and a ⋮ tile. While a PDF exports, a spinner replaces the ⋮ icon.
- **Form / Scan screens** (`34`, `50`): back tile, title + uppercase subtitle that changes with mode or phase (`NEW TRANSACTION` / `EDIT TRANSACTION`, `AI-POWERED RECEIPT SCANNER` / `ONE-TIME SETUP`).

### 7.2 Summary banner (Home)
One rounded card with 4 stat columns split by 1 dp vertical dividers: **GROUPS** (Text1) · **TOTAL** (Text1) · **PENDING** (amber) · **YOU'RE OWED / YOU OWE / YOU Settled** (green/red/neutral). Values are compact (`₹51.3k`) above `labelSmall` captions.

### 7.3 Group card (Home)
- Top: emoji tile, name (titleLarge), description (Text2), personal line ("You're owed ₹12438.81" green / "You owe ₹5438.80" red / "You're settled up" Text1). Top-right: compact `₹83.7k` with `SPENT` caption.
- Divider, then footer: overlapping avatar stack (≈ 28 dp circles, −8 dp overlap), "N members", and a **status chip**: amber `₹31.4k pending` / green `All settled ✓` / grey `No expenses`.
- **Settled progress bar**: 4 dp track on Surface3, green fill = settled ÷ (settled + pending), "13% settled" right-aligned underneath.
- Groups with no members show only "0 members" and the grey chip.

### 7.4 Stats strip (Group)
Full-width Surface1 band with 3 equal columns and dividers: `TOTAL SPENT` · `EXPENSES` · `PENDING` (amber, or green "Settled"). Values use exact `formatCurrency`. At `fontScale ≥ 1.3` it wraps to 2 per row.

### 7.5 Tab row (Group)
Custom row: `EXPENSES · MEMBERS · BALANCES · CHARTS`. Uppercase labels, selected in Text1 and unselected in Text3, with a green underline indicator. Each tab is `selectable(role = Tab)` and ≥ 48 dp. Tabs share the width equally when the labels fit, otherwise the row scrolls.

### 7.6 Settle-up card (top of Expenses tab)
A Surface2 card with a 1 dp **green or red border**.
- Header: `YOUR BALANCE` in uppercase.
- Headline (headlineLarge, coloured): "You're owed ₹12438.81".
- Up to 3 lines like "Arjun owes you ₹6248.98".
- A full-width Surface3 button, **Settle up**, that scrolls the pager to Balances.

If no name is set it reads `GROUP BALANCE` / "₹X to settle", lists the suggested payments, and adds a tip to set your name.

### 7.7 Expense card
- Row: 48 dp category icon tile (category colour on tint), then a column with the description (titleMedium) / "Paid by X · Category" (Text2) / the personal impact line ("you borrowed ₹616.67" red, "you lent ₹2671.48" green), then the amount (titleSmall), a ⌄ chevron, and a 48 dp ⋮ button.
- **Expanded, itemised** (`11`): each item is a name over an assignee label ("Swapnil, Priya, Arjun", "Priya 60% · Neha 40%", "Swapnil ×2 · Rahul ×3", "Everyone") with the amount right-aligned. Discounts show as negative amounts.
- **Expanded, standard** (`12`): one row per member with their share and %.
- Cards are grouped under uppercase **day headers**, newest first.

### 7.8 Speed-dial FAB (Group, Expenses tab)
- Main button: **56 dp, 16 dp radius, `Text1` (white) fill** with a dark ✚. It turns into ✕ when open.
- Mini-actions: a label pill (Surface2 / BorderHi outline) plus a 48 dp icon tile (Surface2, BorderHi border, 12 dp radius). Scan Bill has a green scan icon, Add Manually a ✎. Label and tile form one tap target.
- With no members, either action opens "Add a member first" (`16`).
- *The Home FAB is a 56 dp NeonGreen square with a dark ✚.*

### 7.9 Member rows & linked account card (Members tab, `20`)
- Top CTAs: two outlined Surface2 buttons, **+ Add Member** and **⛓ Link Members**, in green text. Link only shows with ≥ 2 solo members.
- **Member row**: 40 dp avatar, name ("Swapnil" + green "(you)"), right-aligned balance badge (green `+₹…` / red `₹-…`), and a 40 dp Surface3 tile with a 🔒 (can't delete — has expenses) or ✕ (remove).
- **Linked account card**: an outer bordered card with an amber link icon, account name, `SETTLES AS ONE · 2 MEMBERS` caption, merged balance, and ✎ rename / ⛓̸ unlink tiles. The member rows inside are nested and carry no individual balance.

### 7.10 Balances components (`23`–`26`)
- **Section header + count pill**: `SETTLE UP … [3 txns]`, `SETTLED … [1]` (green pill).
- **Record a payment**: full-width outlined ghost button with a ＋.
- **Debt row**: debtor avatar ring (red), then "**Arjun** owes **you**" (debtor red, creditor green, verb Text2), the amount in red underneath, and a **Settle** button on the right (green text + ✓ icon on NeonGreenDim, green outline, 8 dp radius).
- **Settlement row**: green ✓ ring, "Priya paid you", "₹5000.00 · 27 Nov", and a grey outlined **Undo** button.
- **Total spend row**: avatar, name, explanation line ("Paid ₹12180.00 + owes ₹6248.98", "Paid ₹2400.00 · part of Rahul & Neha"), the effective cost in **amber**, and a chevron. Expanded, it shows a per-expense list (`26`).
- **Who paid what**: avatar, name, a proportional green bar on a Surface3 track, the amount, and a %.

### 7.11 Charts (`30`–`32`)
- **Card**: Surface2, 16 dp radius, uppercase header (`SPENDING BY CATEGORY`).
- **Donut** (220 dp): category-coloured slices, centre hole on `Bg` showing `₹83664` / `TOTAL` (or the selected slice). The legend below has a dot, label, amount and %. The selected row gets a green tint and border.
- **Member balances**: horizontal bars, first name on the left, then a green (owed) or red (owes) bar scaled to the max |balance|, then the amount (no decimals).

### 7.12 Form fields (Add/Edit Expense, dialogs)
- **Amount hero** (`34`): large bordered card with `AMOUNT` caption, green `₹`, and the 36 sp value. With bill items it becomes **TOTAL FROM ITEMS / ₹3233.50 / "Auto-calculated from bill items below"** (`43`).
- **Text fields**: M3 outlined style on Surface3, 8 dp radius, floating label ("Description \*", "Account name \*"). Border goes Border → NeonGreen when focused. Leading icons where helpful (📄 description, 📅 date).
- **Paid By selector**: full-width field with avatar, name and ▾. The dropdown menu (`49`) lists avatar + name rows.
- **Date field**: 📅 "Today" or "Mon, 23 Nov 2026" with ⌄. Opens the M3 date picker (`48`) with the selected day in a green circle, Cancel / **OK** (green), and future days blocked.
- **Category grid**: 4 × 48 dp+ radio tiles (icon over label, Surface2, 10 dp radius). The selected tile uses the category colour for border and tint. 2 columns at large font scale. Long labels truncate ("Entertainmen").
- **Segmented control** (split type): Surface2 track. The selected segment is a raised `Bg` pill with a BorderHi outline and bold Text1. Unselected segments are Text3.
- **Member split rows**: green-outlined checkbox, avatar, name, and a trailing value (₹/person in Equal, `%` / `₹` input boxes in Percent/Amount). A header hint shows `₹480.00/person`.

### 7.13 Bill item row (shared by Add Expense and Scan Bill, `39`–`42`)
- A bordered card per item:
  - Line 1: index ("1."), name field, red ✕ remove tile (NeonRedDim).
  - Line 2: amount field (`/unit` suffix in qty mode) and the `+/−` discount switch tile.
- "☐ Tax, fee or discount" checkbox (shown when proportional mode is on).
- **Split-mode segmented control** `=` / `%` / `qty`. The selected segment is solid **NeonGreen with dark text**, which is stronger than the split-type control.
- Mode body:
  - `=`: "For:" chips. A selected chip has a green border, green text and tint. Below it, a `₹450.00/person` hint.
  - `%`: per-member input boxes with a trailing `%`, and "Total: 100.0% ✓" (green) or the "must equal 100%" hint.
  - `qty`: per-member boxes with `×`, and a "3.00 units × ₹180.00 = ₹540.00" summary.
- Adjustment rows in proportional mode replace the split controls with "∝ Split in proportion to each person's items" (`42`).
- **Proportional-adjustments CTA**: an amber-bordered AmberDim card with an amber checkbox and the title "Split tax, charges & discounts proportionally". Its sub-line shows status ("No tax/fee/discount lines marked — tick them below" or "2 lines split by each person's share of the items").

### 7.14 Buttons

| Variant | Look | Used for |
|---|---|---|
| **Primary** | NeonGreen fill, `Bg` text, pill (28 dp) or 12 dp radius, ≥ 48 dp tall | Save, Link, Verify & save, Record payment (dialog), Add Member (dialog when enabled) |
| **Primary-light** | `Text1` (white) fill, dark text | Take Photo, Save Expense, group FAB |
| **Secondary / outlined** | Surface2/3 fill, 1 dp Border, Text1 or green text | Choose from Gallery, Add Member / Link Members, Record a payment, Add Item, Settle up (card) |
| **Tinted** | NeonGreenDim fill + green outline + green text | Settle (debt rows), Get a free key |
| **Text** | No container, Text1 or green or red text | Dialog Cancel / Keep / Done, Delete / Remove / Discard (red) |
| **Disabled** | Surface3 fill, Text3 label | "Add Member" with an empty name, "Verify & save" with an empty key |
| **Icon tile** | 40 dp Surface3 rounded square, 48 dp touch target | Back, ⋮, add-member, remove, rename, unlink, lock |

### 7.15 Chips & pills
- **Status chips** (Home group cards): 6 dp radius, 1 dp border + 12 % tint in amber / green / grey.
- **Count pills**: small outlined `labelSmall` pills ("4 groups", "3 txns", "1").
- **Member chips** (item `=` mode, Your-name dialog): 8 dp radius. Selected = green border/text/tint. Unselected = Surface3 with Text1.
- **Feature pills** (splash): Surface2, Text3, 6 dp radius.

### 7.16 Dialogs
- M3 `AlertDialog` on Surface2, 28 dp radius, 24 dp padding, title in headlineSmall/Medium, body in bodyMedium Text2. Actions are right-aligned: dismiss as a text button (Text1), confirm as a green pill, or as **red text** when destructive.
- Warning dialogs add a leading icon above the title (⚠ amber in "Replace split data?", 👤+ green in "Add a member first").
- Destructive copy names the thing and the consequence: *"Cashew & souvenirs" (₹1850.00) will be permanently deleted.* / *All expenses, members, and settlements will be permanently deleted. This cannot be undone.*
- Add Members **stays open** after each add and closes only on **Done**.
- All dialog flags and typed text survive rotation (`rememberSaveable`).

### 7.17 Menus
M3 `DropdownMenu` on Surface2 with leading icons. Destructive items are red with a red icon ("Delete Group"). The Home menu shows the current value inline ("Your name · Swapnil").

### 7.18 Empty, loading & error states
- **Empty group** (`14`): centred 🧾 emoji, "No expenses yet" (titleMedium), "Tap + to add your first expense" (Text3).
- **All settled**: green "All settled up!" empty state in SETTLE UP. Home chip reads `All settled ✓`.
- **Loading**: a centred NeonGreen circular spinner (`45`). Scan PROCESSING shows a full-screen spinner with "Analyzing your bill… / This takes a few seconds". Home backup/restore shows a "Working… / Please wait" dialog.
- **Errors**: inline red error banner above Save on forms and the scan screen, the "Error" dialog for backup/export, and inline field errors in the API-key form.

---

## 8. Screens & flows

### 8.1 Splash (`01`)
A dark grid background with a centred 120 dp cream icon tile, "FairShare" in large mono, and the tagline "Split bills. Not friendships." (Text2). Feature pills ("Fair splits · Settle up · PDF export") sit near the bottom. It runs ≈ 2.1 s, then goes to Home.

### 8.2 Home (`02`–`09`)
Top to bottom: app bar and search, summary banner, a "Which member are you?" prompt (only when no name is set), `ACTIVE GROUPS · n groups`, then the group cards. The FAB (bottom-right, green) opens **Create Group** (`08`): name, description, and a 4-column emoji grid of 48 dp radio tiles with a green border on the selected one.
The overflow menu (`04`) leads to:
- **Your name** (`05`): text field, live "Found in N of M groups", member-name chips.
- **Gemini API Key** (`06`): numbered steps, **Get a free key** (opens AI Studio), password field with paste and show/hide, **Verify & save**.
- **Currency** (`07`): dropdown of 12 currencies; "applies to every group".
- **Backup Data** and **Restore Backup** (file picker → "Restore Backup?" confirmation).

### 8.3 Group (`10`–`33`)
- The app bar, stats strip and tabs stay fixed. Tabs are swipeable.
- **Expenses**: settle-up card → day-grouped expense cards → speed-dial FAB.
- **Members**: CTAs → solo rows and linked-account cards. Link / Rename / Unlink dialogs.
- **Balances**: SETTLE UP (Record a payment + debt rows) → SETTLED history → TOTAL SPEND → WHO PAID WHAT. **Payment dialog** (`27`/`28`):
  - Fields: PAID BY / PAID TO dropdowns of settle-up parties (a linked account is one party), an amount pre-filled with the debt, and a DATE.
  - Hints under the amount: "Partial payment — ₹X will still be owed" or that the extra will be owed back.
  - Actions: Cancel and **Record payment** (green).
- **Charts**: interactive donut, member-balance bars.
- **Group menu** (`18`): Edit Group (`19`: emoji ≤ 2 chars, name, description), Export PDF (→ share sheet, `54`), Delete Group (red, `53`).

### 8.4 Add / Edit Expense (`34`–`49`)
- A single scrolling form: amount hero → Description → PAID BY (defaults to "you") → DATE → CATEGORY → SPLIT TYPE → SPLIT AMONG → BILL ITEMS (OPTIONAL) → error banner → **Save Expense** (white primary button with 💾).
- Adding the first bill item when an amount exists (or in edit mode) asks **"Replace split data?"** (`38`). The confirm action is red "Continue".
- With items: the amount becomes TOTAL FROM ITEMS, the split controls hide, and the proportional CTA and item rows appear (`39`–`43`).
- Leaving with changes asks **"Discard this expense?"** (`44`) or "Discard changes?" in edit mode, with *Keep editing* / *Discard* (red).
- Edit mode title is "Edit Expense / EDIT TRANSACTION", the button reads "Save Changes", and the screen shows a short spinner while loading (`45`).

### 8.5 Scan Bill — capture & setup (`50`, `51`)
- **Capture**: a centred 72 dp icon tile (green scanner glyph), "Scan a receipt or bill", and helper text ("AI will extract items automatically. Requires internet connection."). Then **Take Photo** (white primary, 📷) and **Choose from Gallery** (outlined, 🖼).
- **One-time setup** (no key): a key icon tile, "Set up bill scanning", an explanation, 3 numbered steps with green circled numerals, a green-outlined **Get a free key ↗**, an API-key field with paste and show tiles, a disabled **Verify & save**, and a footnote saying where to change it later.

### 8.6 Scan Bill — processing & review (spec, not captured)
- **Processing**: full-screen spinner, "Analyzing your bill…", title "Analyzing… / READING YOUR BILL".
- **Review & Assign** ("ASSIGN ITEMS TO MEMBERS"), in order:
  - Description, category grid, Paid By, Date (defaults to the receipt date).
  - Proportional CTA, then bill item rows (same component as §7.13) and **Add Item**.
  - **Receipt total check**: a green "Items match the receipt total" line, or an amber warning "Items add up to X, but the receipt total is Y (Z short/over)" with a hint.
  - **Member Summary** panel with per-member totals in amber and a TOTAL.
  - Save.
- Back asks "Discard this bill?".

### 8.7 PDF report (`55`)
A4, light print palette. The UI's dark theme is **not** carried over; the report stays monospace for numbers.
- **Header**: black bar with "FairShare / Expense Report" and the timestamp.
- **Group block**: emoji + bold group name, description, period.
- **Stats**: three light-grey stat chips (Total Spent / Expenses / Members).
- **Member balances table**: Member / Paid / Share / Balance. Linked accounts get indented `· name` sub-rows. Balances are green `+₹` or red `-₹`.
- **Payments to settle**: red-tint rows "X owes Y" for open debts, green-tint rows "X paid Y (Settled)" for payments.
- **Spending by category**: a legend with colour squares, amount and %, plus a donut with the total in the hole.
- **Page 2+**: an expense-detail table with split lines and BILL ITEMS sub-sections. A footer "FairShare · Expense Report · Page n" on every page.
- Print colours: ink greys, green `#1A7D3A`, red `#C0392B`, category colours as in the app.

---

## 9. Content & voice

- **Second person once a name is set**: "You're owed", "You owe", "you lent", "you borrowed", "Arjun owes you", "Priya paid you", "Swapnil (you)".
- **Short, plain microcopy**: "No expenses yet", "Tap + to add your first expense", "All settled up!".
- **Confirmations state the consequence**: "What you've entered so far will be lost.", "Removing it puts the amount back as owed.", "This cannot be undone."
- **Numbers**: currency symbol + 2 decimals, no thousands separators (`₹83663.50`). Home uses a compact format (k / L). Percentages use 0 decimals in charts and 1 decimal in the % total hint (`100.0%`). Dates: `25 NOV 2026` (list headers), `27 Nov` (rows), `Mon, 23 Nov 2026` (date field).
- **Currency** is app-wide and display-only. Changing it relabels every amount.

---

## 10. Accessibility

- **Touch targets**: everything tappable is ≥ 48 dp (`TapTarget` / `MinTouchTarget` wrap small visuals like 40 dp icon tiles and chevrons).
- **Roles**: `Role.Tab` for tabs, `RadioButton` for category/emoji/split-mode tiles, `Checkbox` / `Switch` for toggles (the discount switch is announced "Discount, switch"), and button roles for the speed-dial ("Menu open/closed").
- **Labels**: every icon button has a `contentDescription` ("Options for Cashew & souvenirs", "Arjun has expenses and can't be removed", "Rename account"). Symbol-only labels (`=`, `%`, `qty`, `+/−`) are overridden with spoken text ("Split equally / by percentage / by quantity").
- **Contrast**: Text3 ≥ 4.86:1. No `alpha` fading of interactive text. Neon accents on near-black are well above 7:1.
- **Font scaling**: no fixed heights around text. 2-column fallbacks at `fontScale ≥ 1.3`. Tab labels never wrap (the row scrolls instead).
- **State restoration**: dialogs and forms survive rotation and process death (`rememberSaveable`, `SavedStateHandle` snapshots).

---

## 11. Observations & recommendations (from this capture pass)

Things the screenshots show that are worth a look. None of them blocks anything.

1. **Negative amount sign placement is inconsistent.**
   - Members tab badges show `₹-6248.98` (`20`). The PDF shows `-₹6248.98` (`55`).
   - Prose uses "You owe ₹…".
   - Recommend `−₹6248.98` everywhere, with a real minus sign and the sign before the symbol.
2. **Subject–verb agreement for linked accounts.** "Rahul & Neha **owes** you" (`10`, `23`) should read "owe" when the debtor is an account with ≥ 2 members.
3. **Two FAB styles.** Home uses a NeonGreen FAB and Group uses a white (`Text1`) one. If the difference is intentional (green = create group, white = add expense), document it. Otherwise pick one; green matches the primary-action rule.
4. **Truncation.**
   - "Entertainment" truncates to "Entertainmen" in the 4-column category grid (`34`) and in the donut centre label (`31`).
   - The Group subtitle hides the member count ("BEACH WEEK WITH THE GANG ·…", `10`).
   - Consider a smaller label style for the grid, and putting the member count first or on its own line.
5. **Expense card wrapping.** "Paid by Priya · Shopping" and "you borrowed ₹616.67" each wrap onto two lines (`10`) because the amount, chevron and ⋮ take ≈ 45 % of the width. Moving the amount under the description, or dropping the chevron (the whole header row already toggles), would keep each card to three lines.
6. **Rounding mismatches across views.**
   - The donut centre shows `₹83664` while the stats strip shows `₹83663.50` (`30`).
   - The PDF legend shows `(73%)` for Travel while the app legend shows `74%`.
   - Use the same rounding rule in both places.
7. **Speed-dial has no scrim** (`33`). The mini-labels sit directly over expense amounts. A light `Bg` scrim (≈ 60 %) behind the open speed-dial would improve legibility and focus.
8. **Member-balance bars rely on colour alone** (`32`). Owed and owes are distinguished only by green or red, and the amounts are unsigned. Add a `+`/`−` sign or "owed / owes" text for colour-blind users.
9. **Edit-mode loading spinner is barely visible** (`45`): a small green arc on `Bg`. A larger stroke, or a skeleton of the form, would read better. This matters little since it shows for ≈ 300 ms.
10. **Two segmented-control styles.** Split type uses a subtle dark pill (`35`) and item split mode uses a solid green pill (`40`). Both are fine on their own, but one shared component would make the form feel more consistent.

---

## 12. Reproducing the screenshots

The helper scripts live in `screenshots/seed/`:

| Script | Purpose |
|---|---|
| `seed_db.sh [name]` | Replaces the debug app's DB with the demo seed (`make_seed_backup.py` → SQL). Sets `my_name` and INR and keeps an existing Gemini key. **Only run it if the data is missing**: check Home for Goa Trip, Flat 302, Office Lunch Club and Weekend Gig. |
| `make_seed_backup.py` | Builds the demo groups, members, linked account, expenses (equal / % / amount / itemised), and settlements |
| `shot.sh <name>` | `adb shell screencap` → `adb pull` → `screenshots/<name>.png` |
| `ui.sh` / `ui.sh tap <text> [n]` | Dumps uiautomator nodes with centre coordinates, or taps a node by text or content-desc |
| `contrast.py` | WCAG contrast check for the palette |

Capture tips learned in this pass:
- Wait ≥ 2 s after a navigation or dialog open before `screencap`. The emulator sometimes returns a stale frame right after a transition (it happened with `34`, `16`, `53`, `54`), and a tiny scroll nudge forces a redraw.
- `ui.sh tap MEMBERS` also matches the group subtitle ("… · 5 MEMBERS"), so tap tabs by coordinate.
