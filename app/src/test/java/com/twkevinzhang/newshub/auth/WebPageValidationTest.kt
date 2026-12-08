package com.twkevinzhang.newshub.auth

import okhttp3.Cookie
import okhttp3.HttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import com.twkevinzhang.extension_api.model.WebPageRequest

class WebPageValidationTest {
    private val sessionCookie = Cookie.Builder()
        .name("sid")
        .value("secret")
        .hostOnlyDomain("2cat.uk")
        .path("/")
        .build()
    private val requestedUrls = mutableListOf<HttpUrl>()
    private val sourceCookies: (HttpUrl) -> List<Cookie> = { url ->
        requestedUrls += url
        listOf(sessionCookie)
    }

    @Test fun `https page carries this Source's cookies`() {
        val grant = buildWebPageGrant(WebPageRequest("https://2cat.uk/cellphone/?res=1"), sourceCookies)

        assertEquals("https://2cat.uk/cellphone/?res=1", grant.url)
        assertEquals(listOf(sessionCookie), grant.cookies)
        assertEquals(listOf("https://2cat.uk/cellphone/?res=1"), requestedUrls.map(HttpUrl::toString))
    }

    @Test fun `any public https host is allowed`() {
        val grant = buildWebPageGrant(WebPageRequest("https://news.example.org/a"), sourceCookies)

        assertEquals("https://news.example.org/a", grant.url)
    }

    @Test fun `plain http page opens without cookies`() {
        val grant = buildWebPageGrant(WebPageRequest("http://2cat.uk/"), sourceCookies)

        assertEquals("http://2cat.uk/", grant.url)
        assertTrue(grant.cookies.isEmpty())
        assertTrue(requestedUrls.isEmpty())
    }

    @Test fun `non http schemes are rejected`() {
        listOf(
            "javascript:alert(1)",
            "intent://scan/#Intent;scheme=zxing;end",
            "file:///data/data/com.twkevinzhang.newshub/shared_prefs/x.xml",
            "content://media/external/images/1",
            "newshub-link://0123456789abcdef/1/token",
        ).forEach { url ->
            assertThrows(url, IllegalArgumentException::class.java) {
                buildWebPageGrant(WebPageRequest(url), sourceCookies)
            }
        }
        assertTrue(requestedUrls.isEmpty())
    }

    @Test fun `referer is validated and kept`() {
        val grant = buildWebPageGrant(
            WebPageRequest("https://2cat.uk/", referer = "https://komica1.org/"),
            sourceCookies,
        )
        assertEquals("https://komica1.org/", grant.referer)

        assertThrows(IllegalArgumentException::class.java) {
            buildWebPageGrant(WebPageRequest("https://2cat.uk/", referer = "http://komica1.org/"), sourceCookies)
        }
    }

    @Test fun `referer must be https without credentials or fragment`() {
        assertEquals("https://komica1.org/", validateWebPageReferer("https://komica1.org/"))
        assertThrows(IllegalArgumentException::class.java) { validateWebPageReferer("http://komica1.org/") }
        assertThrows(IllegalArgumentException::class.java) { validateWebPageReferer("https://u:p@komica1.org/") }
        assertThrows(IllegalArgumentException::class.java) { validateWebPageReferer("https://komica1.org/#x") }
    }
}
