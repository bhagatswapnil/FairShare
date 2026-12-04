package com.splitexpense.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.splitexpense.data.model.toCents
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.json.JSONObject
import org.junit.runner.RunWith
import java.io.File
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Upgrades hand-built old databases through every migration with the real [AppDatabase.build],
 * then reads them back. Room validates the migrated schema against the entities on open, so a
 * migration that leaves a column, index or foreign key different from the entity fails here —
 * not on a user's phone.
 *
 * The old schemas are reconstructed from the migrations (the app didn't export schemas before v9;
 * app/schemas/ now holds them from v9 on).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private companion object { const val TABLE_PLACEHOLDER = "\${TABLE_NAME}" }
    private val dbName = "migration-test.db"

    @Before fun clean() { context.deleteDatabase(dbName) }
    @After fun cleanUp() { context.deleteDatabase(dbName) }

    /** Creates [dbName] at [version] by running raw SQL, the way an old app version left it. */
    private fun createOldDatabase(version: Int, statements: List<String>) {
        val file = context.getDatabasePath(dbName).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            statements.forEach(db::execSQL)
            db.version = version
        }
    }

    /**
     * CREATE statements for [version] from Room's exported schema (app/schemas/, written since v9).
     * Gradle runs unit tests with the module directory as the working directory.
     */
    private fun exportedSchema(version: Int): List<String> {
        val json = File("schemas/com.splitexpense.data.db.AppDatabase/$version.json").readText()
        val entities = JSONObject(json).getJSONObject("database").getJSONArray("entities")
        return (0 until entities.length()).flatMap { i ->
            val entity = entities.getJSONObject(i)
            val indices = entity.optJSONArray("indices")
            val statements = listOf(entity.getString("createSql")) +
                (0 until (indices?.length() ?: 0)).map { indices!!.getJSONObject(it).getString("createSql") }
            statements.map { it.replace(TABLE_PLACEHOLDER, entity.getString("tableName")) }
        }
    }

    // ── Schema as of v1 (before settlements, items, isItemised, currencyCode, accounts) ──────────
    private val v1Schema = listOf(
        "CREATE TABLE groups (id TEXT NOT NULL, name TEXT NOT NULL, description TEXT NOT NULL, emoji TEXT NOT NULL, createdAt INTEGER NOT NULL, PRIMARY KEY(id))",
        "CREATE TABLE members (id TEXT NOT NULL, groupId TEXT NOT NULL, name TEXT NOT NULL, email TEXT NOT NULL, avatarColor INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(groupId) REFERENCES groups(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
        "CREATE INDEX index_members_groupId ON members (groupId)",
        "CREATE TABLE expenses (id TEXT NOT NULL, groupId TEXT NOT NULL, description TEXT NOT NULL, amount REAL NOT NULL, paidById TEXT NOT NULL, category TEXT NOT NULL, splitType TEXT NOT NULL, date INTEGER NOT NULL, notes TEXT NOT NULL, PRIMARY KEY(id), FOREIGN KEY(groupId) REFERENCES groups(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
        "CREATE INDEX index_expenses_groupId ON expenses (groupId)",
        "CREATE TABLE expense_splits (id TEXT NOT NULL, expenseId TEXT NOT NULL, memberId TEXT NOT NULL, amount REAL NOT NULL, percentage REAL NOT NULL, PRIMARY KEY(id), FOREIGN KEY(expenseId) REFERENCES expenses(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(memberId) REFERENCES members(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
        "CREATE INDEX index_expense_splits_expenseId ON expense_splits (expenseId)",
        "CREATE INDEX index_expense_splits_memberId ON expense_splits (memberId)"
    )

    private val v1Data = listOf(
        "INSERT INTO groups VALUES ('g1', 'Goa trip', '', '🏖️', 1000)",
        "INSERT INTO members VALUES ('a', 'g1', 'Asha', '', 1)",
        "INSERT INTO members VALUES ('b', 'g1', 'Bilal', '', 2)",
        "INSERT INTO members VALUES ('c', 'g1', 'Chen', '', 3)",
        // ₹100 split three ways the old way: 3 × 33.33 — a cent short.
        "INSERT INTO expenses VALUES ('e1', 'g1', 'Dinner', 100.0, 'a', 'FOOD', 'EQUAL', 2000, '')",
        "INSERT INTO expense_splits VALUES ('s1', 'e1', 'a', 33.33, 0)",
        "INSERT INTO expense_splits VALUES ('s2', 'e1', 'b', 33.33, 0)",
        "INSERT INTO expense_splits VALUES ('s3', 'e1', 'c', 33.33, 0)"
    )

    @Test
    fun v1_upgradesThroughEveryMigration_keepsData_andRepairsCents() = runBlocking {
        createOldDatabase(1, v1Schema + v1Data)

        val db = AppDatabase.build(context, dbName)
        try {
            // First query opens the DB: runs 1→…→current and validates the schema.
            val group = db.groupDao().getAllGroupsOnce().single()
            assertEquals("Goa trip", group.name)
            assertEquals("INR", group.currencyCode)                       // v5 default

            val members = db.memberDao().getAllMembersOnce()
            assertEquals(listOf("Asha", "Bilal", "Chen"), members.map { it.name })
            assertTrue(members.all { it.accountId == null })              // v7: everyone solo

            val expense = db.expenseDao().getExpenseById("e1")!!
            assertFalse(expense.isItemised)                               // v4 default

            // v9 repaired the leaked cent: splits now add up to the expense exactly.
            val splits = db.expenseSplitDao().getAllSplitsOnce()
            assertEquals(10_000L, splits.sumOf { it.amount.toCents() })

            // Tables added by later migrations exist and are usable.
            assertTrue(db.settlementDao().getAllSettlementsOnce().isEmpty())
            assertTrue(db.memberAccountDao().getAllAccountsOnce().isEmpty())
            assertTrue(db.expenseItemDao().getAllItemsOnce().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun v9_itemAssignmentJson_becomesShareRows() = runBlocking {
        createOldDatabase(9, exportedSchema(9) + listOf(
            "INSERT INTO groups VALUES ('g1', 'Flat', '', '🏠', 1000, 'INR')",
            "INSERT INTO members VALUES ('a', 'g1', 'Asha', '', 1, NULL)",
            "INSERT INTO members VALUES ('b', 'g1', 'Bilal', '', 2, NULL)",
            "INSERT INTO members VALUES ('c', 'g1', 'Chen', '', 3, NULL)",
            "INSERT INTO expenses VALUES ('e1', 'g1', 'Groceries', 100.0, 'a', 'SHOPPING', 'AMOUNT', 2000, '', 1)",
            "INSERT INTO expense_splits VALUES ('s1', 'e1', 'a', 50.0, 0)",
            "INSERT INTO expense_splits VALUES ('s2', 'e1', 'b', 30.0, 0)",
            "INSERT INTO expense_splits VALUES ('s3', 'e1', 'c', 20.0, 0)",
            // Legacy "[]" = everyone
            "INSERT INTO expense_items VALUES ('i1', 'e1', 'Rice', 60.0, '[]', 'EQUAL', 0)",
            // 'x' was a member who has since been deleted
            "INSERT INTO expense_items VALUES ('i2', 'e1', 'Wine', 20.0, '[\"a\",\"x\"]', 'EQUAL', 0)",
            "INSERT INTO expense_items VALUES ('i3', 'e1', 'Cheese', 10.0, '[{\"id\":\"a\",\"w\":60.0},{\"id\":\"b\",\"w\":40.0}]', 'PERCENTAGE', 0)",
            "INSERT INTO expense_items VALUES ('i4', 'e1', 'Eggs', 6.0, '[{\"id\":\"c\",\"w\":2.0}]', 'QUANTITY', 0)",
            // Corrupt JSON on an EQUAL row: the old readers treated it as everyone
            "INSERT INTO expense_items VALUES ('i5', 'e1', 'GST', 4.0, 'not json', 'EQUAL', 1)"
        ))

        val db = AppDatabase.build(context, dbName)
        try {
            val items = db.expenseItemDao().getAllItemsOnce().associateBy { it.id }
            assertEquals(5, items.size)
            assertEquals("PERCENTAGE", items.getValue("i3").splitMode)
            assertEquals(6.0, items.getValue("i4").amount, 0.0)
            assertTrue(items.getValue("i5").isAdjustment)

            val shares = db.expenseItemShareDao().getAllSharesOnce()
                .groupBy({ it.itemId }, { it.memberId to it.weight })
                .mapValues { (_, v) -> v.toMap() }
            assertEquals(mapOf("a" to 1.0, "b" to 1.0, "c" to 1.0), shares["i1"])
            assertEquals(mapOf("a" to 1.0), shares["i2"])                       // deleted 'x' dropped
            assertEquals(mapOf("a" to 60.0, "b" to 40.0), shares["i3"])
            assertEquals(mapOf("c" to 2.0), shares["i4"])
            assertEquals(mapOf("a" to 1.0, "b" to 1.0, "c" to 1.0), shares["i5"])

            // The new foreign keys work: deleting the item removes its shares.
            db.expenseItemDao().deleteItemsByIds(listOf("i1"))
            assertNull(db.expenseItemShareDao().getAllSharesOnce().firstOrNull { it.itemId == "i1" })
        } finally {
            db.close()
        }
    }

    @Test
    fun freshInstall_createsCurrentSchema() = runBlocking {
        val db = AppDatabase.build(context, dbName)
        try {
            assertTrue(db.groupDao().getAllGroupsOnce().isEmpty())
            assertNull(db.expenseDao().getExpenseById("nope"))
        } finally {
            db.close()
        }
    }
}
