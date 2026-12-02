package com.splitexpense.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class LegacyItemAssignmentsTest {

    private val group = listOf("a", "b", "c")

    @Test
    fun equal_emptyMeansEveryone() {
        assertEquals(group.map { it to 1.0 }, legacyItemShares("EQUAL", "[]", group))
    }

    @Test
    fun equal_explicitList_dropsUnknownAndDuplicateIds() {
        assertEquals(listOf("b" to 1.0, "a" to 1.0), legacyItemShares("EQUAL", """["b","x","a","b"]""", group))
    }

    @Test
    fun weighted_keepsPositiveWeightsOnly() {
        val json = """[{"id":"a","w":60},{"id":"b","w":0},{"id":"c","w":40}]"""
        assertEquals(listOf("a" to 60.0, "c" to 40.0), legacyItemShares("PERCENTAGE", json, group))
        assertEquals(listOf("a" to 60.0, "c" to 40.0), legacyItemShares("QUANTITY", json, group))
    }

    @Test
    fun malformedJson_equalIsEveryone_weightedIsNobody() {
        assertEquals(group.map { it to 1.0 }, legacyItemShares("EQUAL", "oops", group))
        assertEquals(emptyList<Pair<String, Double>>(), legacyItemShares("PERCENTAGE", "oops", group))
    }
}
