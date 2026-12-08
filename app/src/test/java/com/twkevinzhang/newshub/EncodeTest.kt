package com.twkevinzhang.newshub

import org.junit.Assert.assertEquals
import org.junit.Test

class EncodeTest {
    @Test
    fun `space is percent-encoded so navigation decodes it back to space`() {
        assertEquals("a%20b", "a b".encode())
    }

    @Test
    fun `literal plus stays distinguishable from space`() {
        assertEquals("a%2Bb", "a+b".encode())
    }
}
