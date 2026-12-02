package com.splitexpense.data.model

import com.splitexpense.data.db.entity.Member

// "Me" = the person using the app. Members are per group, so the user sets one app-wide name
// (AppSettingsManager.myName) and each group matches it to a member by name.

/** Case- and whitespace-insensitive form of a name, for matching "Swapnil " to "swapnil". */
fun normaliseName(name: String): String = name.trim().replace(Regex("\\s+"), " ").lowercase()

/** The member in [members] whose name matches [myName], or null (no name set / not in this group). */
fun findMe(members: List<Member>, myName: String): Member? {
    val target = normaliseName(myName)
    if (target.isEmpty()) return null
    return members.firstOrNull { normaliseName(it.name) == target }
}

/**
 * The settle-up balance that covers [me] — the merged account balance if they're linked (a couple
 * settles as one), otherwise their own. Positive = owed money; negative = owes money.
 */
fun myBalance(me: Member?, accountBalances: List<MemberBalance>): MemberBalance? =
    me?.let { m -> accountBalances.firstOrNull { m.id in it.memberIds } }

/** How one expense affects [meId]: what they paid minus their share (positive = they lent). */
fun myExpenseImpact(paidById: String, amount: Double, myShare: Double?, meId: String): Double? {
    val paid = if (paidById == meId) amount else 0.0
    if (paid == 0.0 && myShare == null) return null          // not involved
    return ((paid.toCents()) - (myShare ?: 0.0).toCents()).centsToAmount()
}
