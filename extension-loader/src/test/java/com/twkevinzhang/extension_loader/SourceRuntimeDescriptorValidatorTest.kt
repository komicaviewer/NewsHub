package com.twkevinzhang.extension_loader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.twkevinzhang.extension_api.ExtensionProtocol
import com.twkevinzhang.extension_api.AuthSpec
import com.twkevinzhang.extension_api.ImageQuality
import com.twkevinzhang.extension_api.OAuthAuthDescriptor
import com.twkevinzhang.extension_api.OAuth1AuthDescriptor
import com.twkevinzhang.extension_api.SourceRuntimeDescriptor
import com.twkevinzhang.extension_api.WebCookieAuthDescriptor

class SourceRuntimeDescriptorValidatorTest {
    @Test fun `preserves flags icon complete authentication spec and optional user agent`() {
        val validated = validateSourceRuntimeDescriptor(validRuntime(), manifest())

        assertEquals(7, validated.sourceVersion)
        assertEquals("https://cdn.example.com/icon.png", validated.iconUrl)
        assertEquals(ImageQuality.ORIGINAL, validated.defaultTimelineImage)
        assertEquals(ImageQuality.THUMBNAIL, validated.defaultDetailImage)
        assertFalse(validated.needsLogin)
        val auth = validated.authSpec as AuthSpec.WebCookie
        assertEquals("https://login.example.com/sign-in?next=%2F", auth.loginUrl)
        assertEquals(setOf("login.example.com", "api.example.com"), auth.allowedHosts)
        assertEquals(setOf("https://login.example.com", "https://api.example.com/"), auth.cookieOrigins)
        assertEquals(setOf("example.com"), auth.cookieDomains)
        assertFalse(auth.javaScriptEnabled)
        assertEquals("NewsHub Extension Browser/1.0", validated.webLoginUserAgent)
        assertFalse(validated.supportsThreadSummaryPages)
    }

    @Test fun `validates provider neutral OAuth registration against bounded identifiers and scopes`() {
        val runtime = validRuntime().copy(
            webCookieAuth = null,
            webLoginUserAgent = null,
            oauthAuth = OAuthAuthDescriptor(
                providerId = "reddit",
                clientRegistrationId = "reddit.installed.default",
                scopes = setOf("identity", "read", "mysubreddits"),
            ),
            supportsThreadSummaryPages = true,
        )

        val validated = validateSourceRuntimeDescriptor(runtime, manifest())

        assertEquals(
            AuthSpec.OAuth(
                "reddit",
                "reddit.installed.default",
                setOf("identity", "read", "mysubreddits"),
            ),
            validated.authSpec,
        )
        assertTrue(validated.supportsThreadSummaryPages)
    }

    @Test fun `rejects identity version and authentication shape drift`() {
        val valid = validRuntime()
        listOf(
            valid.copy(protocolVersion = 1),
            valid.copy(sourceId = "other.source"),
            valid.copy(name = "Other"),
            valid.copy(language = "zh-TW"),
            valid.copy(sourceVersion = 0),
            valid.copy(needsLogin = true, webCookieAuth = null, webLoginUserAgent = null),
        ).forEach(::assertInvalid)
    }

    @Test fun `validates OAuth 1 registration without accepting secrets from an extension`() {
        val runtime = validRuntime().copy(
            webCookieAuth = null,
            webLoginUserAgent = null,
            oauth1Auth = OAuth1AuthDescriptor("plurk", "plurk-mobile"),
        )

        assertEquals(
            AuthSpec.OAuth1("plurk", "plurk-mobile"),
            validateSourceRuntimeDescriptor(runtime, manifest()).authSpec,
        )
        assertInvalid(runtime.copy(oauthAuth = OAuthAuthDescriptor("reddit", "reddit-installed", setOf("read"))))
    }

    @Test fun `accepts icon on any canonical https host`() {
        assertEquals(
            "https://images.other.example/icon.png",
            validateSourceRuntimeDescriptor(
                validRuntime().copy(iconUrl = "https://images.other.example/icon.png"),
                manifest(),
            ).iconUrl,
        )
    }

    @Test fun `rejects URLs hosts origins domains and user agents outside canonical surface`() {
        val auth = requireNotNull(validRuntime().webCookieAuth)
        listOf(
            validRuntime().copy(iconUrl = "http://cdn.example.com/icon.png"),
            validRuntime().copy(iconUrl = "https://203.0.113.5/icon.png"),
            validRuntime().copy(webCookieAuth = auth.copy(loginUrl = "https://evil.example/sign-in")),
            validRuntime().copy(webCookieAuth = auth.copy(allowedHosts = setOf("Login.example.com"))),
            validRuntime().copy(webCookieAuth = auth.copy(cookieOrigins = setOf("https://login.example.com/path"))),
            validRuntime().copy(webCookieAuth = auth.copy(cookieOrigins = setOf("https://login.example.com?query=1"))),
            validRuntime().copy(webCookieAuth = auth.copy(cookieDomains = setOf("evil.example"))),
            validRuntime().copy(webLoginUserAgent = "valid\r\nInjected: yes"),
            validRuntime().copy(webLoginUserAgent = "x".repeat(513)),
        ).forEach(::assertInvalid)
    }

    @Test fun `rejects user agent without authentication`() {
        assertInvalid(
            validRuntime().copy(
                needsLogin = false,
                webCookieAuth = null,
                webLoginUserAgent = "Browser/1.0",
            ),
        )
    }

    @Test fun `rejects ambiguous or unbounded OAuth descriptors`() {
        val validOAuth = OAuthAuthDescriptor(
            providerId = "reddit",
            clientRegistrationId = "reddit.installed.default",
            scopes = setOf("identity", "read"),
        )
        listOf(
            validRuntime().copy(oauthAuth = validOAuth),
            validRuntime().copy(
                webCookieAuth = null,
                webLoginUserAgent = null,
                oauthAuth = validOAuth.copy(providerId = "Reddit"),
            ),
            validRuntime().copy(
                webCookieAuth = null,
                webLoginUserAgent = null,
                oauthAuth = validOAuth.copy(clientRegistrationId = "bad registration"),
            ),
            validRuntime().copy(
                webCookieAuth = null,
                webLoginUserAgent = null,
                oauthAuth = validOAuth.copy(scopes = emptySet()),
            ),
            validRuntime().copy(
                webCookieAuth = null,
                webLoginUserAgent = null,
                oauthAuth = validOAuth.copy(scopes = setOf("read scope")),
            ),
            validRuntime().copy(
                webCookieAuth = null,
                oauthAuth = validOAuth,
                webLoginUserAgent = "Browser/1.0",
            ),
        ).forEach(::assertInvalid)
    }

    private fun assertInvalid(runtime: SourceRuntimeDescriptor) {
        assertTrue(runCatching { validateSourceRuntimeDescriptor(runtime, manifest()) }.isFailure)
    }

    private fun validRuntime() = SourceRuntimeDescriptor(
        protocolVersion = ExtensionProtocol.VERSION,
        sourceId = "example.source",
        name = "Example",
        language = "en",
        sourceVersion = 7,
        iconUrl = "https://cdn.example.com/icon.png",
        defaultTimelineImage = ImageQuality.ORIGINAL,
        defaultDetailImage = ImageQuality.THUMBNAIL,
        needsLogin = false,
        webCookieAuth = WebCookieAuthDescriptor(
            loginUrl = "https://login.example.com/sign-in?next=%2F",
            allowedHosts = setOf("login.example.com", "api.example.com"),
            cookieOrigins = setOf("https://login.example.com", "https://api.example.com/"),
            cookieDomains = setOf("example.com"),
            javaScriptEnabled = false,
        ),
        webLoginUserAgent = "NewsHub Extension Browser/1.0",
    )

    private fun manifest() = ExtensionDescriptor(
        packageName = "org.example.extension",
        serviceClassName = "org.example.extension.SourceService",
        processName = "org.example.extension:source",
        sourceId = "example.source",
        name = "Example",
        lang = "en",
        baseUrl = "https://api.example.com",
        protocol = ExtensionProtocol.VERSION,
    )
}
