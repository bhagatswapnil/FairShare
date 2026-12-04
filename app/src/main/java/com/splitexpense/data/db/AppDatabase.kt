package com.splitexpense.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.splitexpense.data.db.dao.*
import com.splitexpense.data.db.entity.*
import com.splitexpense.data.model.ExpenseMoneyRow
import com.splitexpense.data.model.MoneyRow
import com.splitexpense.data.model.computeMoneyFixes
import com.splitexpense.data.model.legacyItemShares

class Converters {
    @TypeConverter fun categoryToString(c: Category): String = c.name
    @TypeConverter fun stringToCategory(s: String): Category = Category.valueOf(s)
    @TypeConverter fun splitTypeToString(s: SplitType): String = s.name
    @TypeConverter fun stringToSplitType(s: String): SplitType = SplitType.valueOf(s)
}

@Database(
    entities = [Group::class, Member::class, Expense::class, ExpenseSplit::class,
                Settlement::class, ExpenseItem::class, MemberAccount::class, ExpenseItemShare::class],
    version = 10,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun groupDao(): GroupDao
    abstract fun memberDao(): MemberDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun expenseSplitDao(): ExpenseSplitDao
    abstract fun settlementDao(): SettlementDao
    abstract fun expenseItemDao(): ExpenseItemDao
    abstract fun memberAccountDao(): MemberAccountDao
    abstract fun expenseItemShareDao(): ExpenseItemShareDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS settlements (
                        id       TEXT NOT NULL PRIMARY KEY,
                        groupId  TEXT NOT NULL,
                        fromId   TEXT NOT NULL,
                        toId     TEXT NOT NULL,
                        fromName TEXT NOT NULL,
                        toName   TEXT NOT NULL,
                        amount   REAL NOT NULL,
                        date     INTEGER NOT NULL,
                        FOREIGN KEY (groupId) REFERENCES groups(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_settlements_groupId ON settlements(groupId)"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS expense_items (
                        id                 TEXT NOT NULL PRIMARY KEY,
                        expenseId          TEXT NOT NULL,
                        name               TEXT NOT NULL,
                        amount             REAL NOT NULL,
                        assignedMemberIds  TEXT NOT NULL DEFAULT '[]',
                        FOREIGN KEY (expenseId) REFERENCES expenses(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_expense_items_expenseId ON expense_items(expenseId)"
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE expenses ADD COLUMN isItemised INTEGER NOT NULL DEFAULT 0"
                )
                // Backfill: any expense that already has rows in expense_items is itemised.
                database.execSQL(
                    "UPDATE expenses SET isItemised = 1 WHERE id IN (SELECT DISTINCT expenseId FROM expense_items)"
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE groups ADD COLUMN currencyCode TEXT NOT NULL DEFAULT 'INR'"
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE expense_items ADD COLUMN split_mode TEXT NOT NULL DEFAULT 'EQUAL'"
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE expense_items ADD COLUMN is_adjustment INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS member_accounts (
                        id      TEXT NOT NULL PRIMARY KEY,
                        groupId TEXT NOT NULL,
                        name    TEXT NOT NULL,
                        FOREIGN KEY (groupId) REFERENCES groups(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_member_accounts_groupId ON member_accounts(groupId)"
                )
                database.execSQL("ALTER TABLE members ADD COLUMN accountId TEXT")
            }
        }

        /**
         * Data-only (no schema change): repairs money written before amounts were kept in exact
         * cents — rounds every amount to cents and removes the cent of rounding drift that equal /
         * itemised splits used to leave between an expense and its splits. See [computeMoneyFixes].
         */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(database: SupportSQLiteDatabase) {
                fun rows(sql: String) = database.query(sql).use { c ->
                    buildList { while (c.moveToNext()) add(MoneyRow(c.getString(0), c.getString(1), c.getDouble(2))) }
                }
                val expenses = database.query("SELECT id, amount, isItemised FROM expenses").use { c ->
                    buildList { while (c.moveToNext()) add(ExpenseMoneyRow(c.getString(0), c.getDouble(1), c.getInt(2) != 0)) }
                }
                val fixes = computeMoneyFixes(
                    expenses    = expenses,
                    splits      = rows("SELECT id, expenseId, amount FROM expense_splits"),
                    items       = rows("SELECT id, expenseId, amount FROM expense_items"),
                    settlements = rows("SELECT id, groupId, amount FROM settlements")
                )
                fun apply(table: String, changes: Map<String, Double>) = changes.forEach { (id, amount) ->
                    database.execSQL("UPDATE $table SET amount = ? WHERE id = ?", arrayOf<Any>(amount, id))
                }
                apply("expenses", fixes.expenses)
                apply("expense_splits", fixes.splits)
                apply("expense_items", fixes.items)
                apply("settlements", fixes.settlements)
            }
        }

        /**
         * Moves item assignments out of the `expense_items.assignedMemberIds` JSON column into the
         * `expense_item_shares` table (one row per member, see [ExpenseItemShare]). Legacy EQUAL `[]`
         * ("everyone") becomes explicit rows for every member of the group; ids of deleted members
         * are dropped ([legacyItemShares]). Order matters: the JSON is read first, then
         * `expense_items` is rebuilt without the column (SQLite before 3.35 — Android 8–11 — can't
         * DROP COLUMN), and only then is the shares table created, so dropping the old items table
         * can't cascade into it.
         */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                class Legacy(val itemId: String, val groupId: String, val mode: String, val json: String)
                val legacy = database.query(
                    "SELECT ei.id, e.groupId, ei.split_mode, ei.assignedMemberIds FROM expense_items ei " +
                        "INNER JOIN expenses e ON ei.expenseId = e.id"
                ).use { c ->
                    buildList { while (c.moveToNext()) add(Legacy(c.getString(0), c.getString(1), c.getString(2), c.getString(3))) }
                }
                val membersByGroup = database.query("SELECT id, groupId FROM members ORDER BY name ASC").use { c ->
                    buildList { while (c.moveToNext()) add(c.getString(1) to c.getString(0)) }
                }.groupBy({ it.first }, { it.second })

                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `expense_items_new` (`id` TEXT NOT NULL, `expenseId` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, `amount` REAL NOT NULL, `split_mode` TEXT NOT NULL, " +
                        "`is_adjustment` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`), FOREIGN KEY(`expenseId`) " +
                        "REFERENCES `expenses`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                database.execSQL(
                    "INSERT INTO expense_items_new (id, expenseId, name, amount, split_mode, is_adjustment) " +
                        "SELECT id, expenseId, name, amount, split_mode, is_adjustment FROM expense_items"
                )
                database.execSQL("DROP TABLE expense_items")
                database.execSQL("ALTER TABLE expense_items_new RENAME TO expense_items")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_items_expenseId` ON `expense_items` (`expenseId`)")

                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS `expense_item_shares` (`itemId` TEXT NOT NULL, `memberId` TEXT NOT NULL, " +
                        "`weight` REAL NOT NULL, PRIMARY KEY(`itemId`, `memberId`), " +
                        "FOREIGN KEY(`itemId`) REFERENCES `expense_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                        "FOREIGN KEY(`memberId`) REFERENCES `members`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_item_shares_itemId` ON `expense_item_shares` (`itemId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_item_shares_memberId` ON `expense_item_shares` (`memberId`)")

                legacy.forEach { item ->
                    legacyItemShares(item.mode, item.json, membersByGroup[item.groupId].orEmpty()).forEach { (memberId, weight) ->
                        database.execSQL(
                            "INSERT OR IGNORE INTO expense_item_shares (itemId, memberId, weight) VALUES (?, ?, ?)",
                            arrayOf<Any>(item.itemId, memberId, weight)
                        )
                    }
                }
            }
        }

        /** Every migration, in order. A missing step crashes on open (no destructive fallback). */
        internal val ALL_MIGRATIONS: Array<Migration> get() = arrayOf(
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
            MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10
        )

        const val DB_NAME = "split_expense_db"

        /** Builds the database with every migration — also used by the migration tests. */
        internal fun build(context: Context, name: String = DB_NAME): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, name)
                .addMigrations(*ALL_MIGRATIONS)
                .build()

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: build(context).also { INSTANCE = it }
            }
    }
}
