package com.splitexpense.data.model

import com.splitexpense.data.db.entity.Member
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MeTest {

    private val members = listOf(
        Member("a", "g", "Swapnil Bhagat"),
        Member("b", "g", "Priya", accountId = "acc"),
        Member("c", "g", "Rahul", accountId = "acc")
    )

    @Test
    fun findMe_ignoresCaseAndExtraSpaces() {
        assertEquals("a", findMe(members, "  swapnil   BHAGAT ")?.id)
        assertNull(findMe(members, "Swapnil"))          // partial names don't match
        assertNull(findMe(members, "   "))              // not set
    }

    @Test
    fun myBalance_isTheLinkedAccountsWhenLinked() {
        val merged = listOf(
            MemberBalance("a", "Swapnil Bhagat", 0, -50.0),
            MemberBalance("b", "Priya & Rahul", 0, 50.0, memberIds = listOf("b", "c"))
        )
        assertEquals(50.0, myBalance(findMe(members, "rahul"), merged)!!.netBalance, 0.0)
        assertEquals(-50.0, myBalance(findMe(members, "Swapnil Bhagat"), merged)!!.netBalance, 0.0)
        assertNull(myBalance(null, merged))
    }

    @Test
    fun myExpenseImpact_lentBorrowedOrNotInvolved() {
        assertEquals(66.67, myExpenseImpact("me", 100.0, 33.33, "me")!!, 0.0)    // paid 100, share 33.33
        assertEquals(-33.33, myExpenseImpact("x", 100.0, 33.33, "me")!!, 0.0)    // someone else paid
        assertEquals(100.0, myExpenseImpact("me", 100.0, null, "me")!!, 0.0)     // paid, not in split
        assertNull(myExpenseImpact("x", 100.0, null, "me"))                      // not involved
    }
}
