package com.twkevinzhang.newshub.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiConfigTest {
    private val config = AiConfig("https://a.example", "t", "m")

    @Test
    fun validated_normalizesUrl() {
        val result = config.copy(baseUrl = " https://a.example/v1/ ").validated()

        assertEquals("https://a.example", result?.baseUrl)
    }

    @Test
    fun validated_keepsPathPrefixAndTrimsFields() {
        val result = AiConfig("https://a.example/api/v1", " t ", " m ", " id ", " secret ").validated()

        assertEquals(AiConfig("https://a.example/api", "t", "m", "id", "secret"), result)
    }

    @Test
    fun validated_rejects() {
        listOf(
            config.copy(baseUrl = "http://a.example"),
            config.copy(baseUrl = "a.example"),
            config.copy(baseUrl = "https://a.example?key=1"),
            config.copy(baseUrl = "https://user:pass@a.example"),
            config.copy(baseUrl = "https://user@a.example"),
            config.copy(baseUrl = "https://:pass@a.example"),
            config.copy(token = " "),
            config.copy(token = "t\nx"),
            config.copy(model = ""),
            config.copy(cfClientId = "id"),
            config.copy(cfClientSecret = "secret"),
        ).forEach { assertNull(it.baseUrl, it.validated()) }
    }

    @Test
    fun toString_hidesSecrets() {
        val text = AiConfig("https://a.example", "tok-1", "m", "cf-id-1", "cf-secret-1").toString()

        listOf("tok-1", "cf-id-1", "cf-secret-1").forEach { assertFalse(text.contains(it)) }
    }

    @Test
    fun corruptStoredPayload_isDisabled() {
        val undecryptable = AiConfigStore({ error("bad tag") }, {}, {})
        val garbage = AiConfigStore({ "not json" }, {}, {})

        assertNull(undecryptable.config.value)
        assertNull(garbage.config.value)
    }

    @Test
    fun save_persistsNormalizedConfigAndClearRemovesIt() {
        var stored: String? = null
        fun store() = AiConfigStore({ stored }, { stored = it }, { stored = null })
        val first = store()

        assertTrue(first.save(AiConfig("https://a.example/v1", "t", "m", "id", "secret")))

        val expected = AiConfig("https://a.example", "t", "m", "id", "secret")
        assertEquals(expected, first.config.value)
        assertEquals(expected, store().config.value)

        first.clear()
        assertNull(first.config.value)
        assertNull(stored)
    }

    @Test
    fun save_returnsFalseForInvalidConfigOrFailedWrite() {
        val invalid = AiConfigStore({ null }, { error("must not write") }, {})
        val failing = AiConfigStore({ null }, { error("disk full") }, {})

        assertFalse(invalid.save(config.copy(token = "")))
        assertFalse(failing.save(config))
        assertNull(failing.config.value)
    }
}
