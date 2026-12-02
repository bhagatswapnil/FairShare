package com.splitexpense.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class ApiKeyFormTest {

    @Test
    fun cleanApiKey_stripsWhatComesAlongWhenCopying() {
        assertEquals("AIzaSyABC123", cleanApiKey("  AIzaSyABC123\n"))
        assertEquals("AIzaSyABC123", cleanApiKey("\"AIzaSyABC123\""))
        assertEquals("AIzaSyABC123", cleanApiKey("`AIzaSy ABC123`"))
        assertEquals("", cleanApiKey("   "))
    }
}
