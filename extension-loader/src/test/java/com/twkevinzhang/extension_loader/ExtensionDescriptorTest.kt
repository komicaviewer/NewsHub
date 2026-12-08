package com.twkevinzhang.extension_loader

import android.content.pm.ServiceInfo
import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.twkevinzhang.extension_api.ExtensionProtocol

@RunWith(RobolectricTestRunner::class)
class ExtensionDescriptorTest {
    @Test
    fun `accepts one isolated service with current metadata`() {
        val descriptor = ExtensionDescriptorValidator.fromServiceInfo(validService(), PROD_HOST)
        assertEquals("com.twkevinzhang.newshub.extension.hackernews", descriptor.packageName)
        assertEquals("com.twkevinzhang.newshub.extension.hackernews", descriptor.sourceId)
    }

    @Test
    fun `rejects a service that can run with extension app permissions`() {
        assertInvalid(validService().apply { flags = flags and ServiceInfo.FLAG_ISOLATED_PROCESS.inv() })
    }

    @Test
    fun `rejects isolated service process outside its package private namespace`() {
        assertInvalid(validService().apply { processName = ":shared" })
        assertInvalid(validService().apply { processName = "attacker.package:shared" })
    }

    @Test
    fun `rejects service without host signature bind permission`() {
        assertInvalid(validService().apply { permission = null })
    }

    @Test
    fun `rejects legacy or future protocol instead of negotiating fallback`() {
        assertInvalid(validService().apply { metaData.putInt(ExtensionProtocol.META_PROTOCOL, ExtensionProtocol.VERSION - 1) })
        assertInvalid(validService().apply { metaData.putInt(ExtensionProtocol.META_PROTOCOL, ExtensionProtocol.VERSION + 1) })
    }

    @Test
    fun `protocol v5 rejects every legacy manifest login field`() {
        listOf(
            ExtensionProtocol.META_NEEDS_LOGIN to true,
            ExtensionProtocol.META_LOGIN_URL to "https://login.example.com",
            ExtensionProtocol.META_LOGIN_HOSTS to "login.example.com",
        ).forEach { (key, value) ->
            assertInvalid(validService().apply {
                when (value) {
                    is Boolean -> metaData.putBoolean(key, value)
                    is String -> metaData.putString(key, value)
                }
            })
        }
    }

    @Test
    fun `service with dev permission is accepted by dev host`() {
        val descriptor = ExtensionDescriptorValidator.fromServiceInfo(
            validService(ExtensionProtocol.bindPermission(DEV_HOST)),
            DEV_HOST,
        )
        assertEquals("com.twkevinzhang.newshub.extension.hackernews", descriptor.sourceId)
    }

    @Test
    fun `service with prod permission is rejected by dev host`() {
        assertInvalid(validService(ExtensionProtocol.bindPermission(PROD_HOST)), DEV_HOST)
    }

    @Test
    fun `service with dev permission is rejected by prod host`() {
        assertInvalid(validService(ExtensionProtocol.bindPermission(DEV_HOST)), PROD_HOST)
    }

    private fun validService(bindPermission: String = ExtensionProtocol.BIND_PERMISSION) = ServiceInfo().apply {
        packageName = "com.twkevinzhang.newshub.extension.hackernews"
        name = "$packageName.HackerNewsService"
        processName = "$packageName:hackernews"
        exported = true
        permission = bindPermission
        flags = ServiceInfo.FLAG_ISOLATED_PROCESS
        metaData = Bundle().apply {
            putInt(ExtensionProtocol.META_PROTOCOL, ExtensionProtocol.VERSION)
            putString(ExtensionProtocol.META_SOURCE_ID, "com.twkevinzhang.newshub.extension.hackernews")
            putString(ExtensionProtocol.META_SOURCE_NAME, "Hacker News")
            putString(ExtensionProtocol.META_SOURCE_LANG, "en")
            putString(ExtensionProtocol.META_SOURCE_BASE_URL, "https://news.ycombinator.com")
        }
    }

    private fun assertInvalid(service: ServiceInfo, hostPackage: String = PROD_HOST) {
        try {
            ExtensionDescriptorValidator.fromServiceInfo(service, hostPackage)
            fail("Expected invalid Source service")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    private companion object {
        const val PROD_HOST = "com.twkevinzhang.newshub"
        const val DEV_HOST = "com.twkevinzhang.newshub.debug"
    }
}
