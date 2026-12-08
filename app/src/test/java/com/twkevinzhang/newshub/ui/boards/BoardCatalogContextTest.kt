package com.twkevinzhang.newshub.ui.boards

import org.junit.Assert.*
import org.junit.Test

class BoardCatalogContextTest {
    @Test fun `credential mutation suspends publication until the new credentials are installed`() {
        val registry = BoardCatalogContexts()
        val before = registry.activate("forum", "id")
        var cleared = false
        registry.mutate("forum") {
            assertFalse(registry.states.value.containsKey("forum"))
            cleared = true
        }
        assertTrue(cleared)
        assertNotEquals(before.epoch, registry.states.value.getValue("forum").epoch)
        registry.suspendContext("forum")
        assertTrue(registry.states.value.isEmpty())
        registry.resume("forum")
        assertEquals("id", registry.states.value.getValue("forum").identityKey)
    }
    @Test fun `same account state can rotate context and revoke old responses`() {
        val registry = BoardCatalogContexts()
        val first = registry.activate("forum", "identity-a")
        val next = registry.rotate("forum")
        assertNotEquals(first.epoch, next?.epoch)
        assertEquals("identity-a", next?.identityKey)
        registry.remove("forum")
        assertTrue(registry.states.value.isEmpty())
    }
    @Test fun `same source id under another identity has a separate context`() {
        val registry = BoardCatalogContexts()
        val first = registry.activate("forum", "identity-a")
        val second = registry.activate("forum", "identity-b")
        assertNotEquals(first, second)
    }
    @Test fun `auth expiry suspension resumes as a new anonymous generation`() {
        val registry = BoardCatalogContexts()
        val signedIn = registry.activate("forum", "id")
        registry.suspendForExpiredAuth("forum")
        assertFalse(registry.states.value.containsKey("forum"))

        val anonymous = registry.resumeAfterAuthExpiry("forum")

        assertNotNull(anonymous)
        assertNotEquals(signedIn.epoch, anonymous?.epoch)
        assertEquals(anonymous, registry.states.value["forum"])
    }
    @Test fun `auth expiry resume happens once per expiry`() {
        val registry = BoardCatalogContexts()
        registry.activate("forum", "id")
        registry.suspendForExpiredAuth("forum")
        registry.resumeAfterAuthExpiry("forum")
        registry.suspendContext("forum")

        assertNull(registry.resumeAfterAuthExpiry("forum"))
        assertFalse(registry.states.value.containsKey("forum"))
    }
    @Test fun `other suspensions are never resumed as anonymous`() {
        val registry = BoardCatalogContexts()
        registry.activate("forum", "id")
        registry.suspendContext("forum")

        assertNull(registry.resumeAfterAuthExpiry("forum"))
        assertTrue(registry.states.value.isEmpty())
    }
    @Test fun `a later suspension cancels a pending auth expiry resume`() {
        val registry = BoardCatalogContexts()
        registry.activate("forum", "id")
        registry.suspendForExpiredAuth("forum")
        registry.suspendContext("forum")

        assertNull(registry.resumeAfterAuthExpiry("forum"))
    }
}
