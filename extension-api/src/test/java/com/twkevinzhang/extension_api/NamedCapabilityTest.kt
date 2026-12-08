package com.twkevinzhang.extension_api

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class NamedCapabilityTest {
    @Test
    fun `EYNY proof accepts only the fixed bounded schema`() {
        val proof = EynyChallengeProof(
            host = "www.eyny.com",
            cookiePrefix = "9bd3f9c",
            nonce = 119_310,
            timestamp = "1784585056",
            challenge = "0979c1c29ad14faae09cf23af6e79666",
        )
        assertEquals("9bd3f9c", proof.cookiePrefix)

        assertEquals("www51.eyny.com", proof.copy(host = "www51.eyny.com").host)
        assertEquals("www54.eyny.com", proof.copy(host = "www54.eyny.com").host)
        assertEquals("www52.eyny.com", proof.copy(host = "www52.eyny.com").host)
        assertEquals("www53.eyny.com", proof.copy(host = "www53.eyny.com").host)

        assertInvalid { proof.copy(host = "attacker.example") }
        assertInvalid { proof.copy(host = "www55.eyny.com") }
        assertInvalid { proof.copy(host = "attacker.www54.eyny.com") }
        assertInvalid { proof.copy(cookiePrefix = "session") }
        assertInvalid { proof.copy(cookiePrefix = "9bd3f9c; Domain=attacker.example") }
        assertInvalid { proof.copy(nonce = 2_000_001) }
        assertInvalid { proof.copy(timestamp = "now") }
        assertInvalid { proof.copy(challenge = "not-hex") }
    }

    private fun assertInvalid(block: () -> Unit) {
        try {
            block()
            fail("Expected invalid capability payload")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }
}
