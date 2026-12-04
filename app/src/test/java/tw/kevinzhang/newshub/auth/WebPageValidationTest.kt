package tw.kevinzhang.newshub.auth

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.kevinzhang.extension_api.NamedHostCapabilities
import tw.kevinzhang.extension_api.NetworkOperationPolicy
import tw.kevinzhang.extension_api.NetworkOperations
import tw.kevinzhang.extension_api.NetworkRequestRule
import tw.kevinzhang.extension_api.SourceNetworkPolicy

class WebPageValidationTest {
    private val policy = SourceNetworkPolicy(
        exactHosts = setOf("2cat.org", "2cat.uk"),
        operations = emptyMap(),
        namedCapabilities = setOf(NamedHostCapabilities.EXTERNAL_LINK),
        policyVersion = 2,
        resourceExactHosts = emptySet(),
        externalExactHosts = setOf("2cat.org"),
        authExactHosts = emptySet(),
        requestRules = listOf(
            NetworkRequestRule(
                exactHosts = setOf("2cat.org"),
                operation = NetworkOperationPolicy(NetworkOperations.SOURCE_READ, setOf("GET"), setOf("/hiso/")),
            ),
            NetworkRequestRule(
                exactHosts = setOf("2cat.uk"),
                operation = NetworkOperationPolicy(
                    NetworkOperations.SOURCE_READ,
                    setOf("GET"),
                    setOf("/"),
                    credentialed = true,
                ),
            ),
        ),
    )

    @Test fun `accepts request host that is not an external host`() {
        assertEquals("2cat.uk", validateWebPageUrl("https://2cat.uk/cellphone/?res=1", policy).host)
    }

    @Test fun `rejects host outside the signed policy`() {
        assertThrows(IllegalArgumentException::class.java) {
            validateWebPageUrl("https://evil.example/", policy)
        }
    }

    @Test fun `accepts plain http on an authorized host`() {
        assertEquals("http", validateWebPageUrl("http://2cat.uk/", policy).scheme)
    }

    @Test fun `rejects userinfo`() {
        assertThrows(IllegalArgumentException::class.java) { validateWebPageUrl("https://a:b@2cat.uk/", policy) }
    }

    @Test fun `requires the external link capability`() {
        assertThrows(IllegalArgumentException::class.java) {
            validateWebPageUrl("https://2cat.org/", policy.copy(namedCapabilities = emptySet()))
        }
    }

    @Test fun `referer must be https without credentials or fragment`() {
        assertEquals("https://komica1.org/", validateWebPageReferer("https://komica1.org/"))
        assertThrows(IllegalArgumentException::class.java) { validateWebPageReferer("http://komica1.org/") }
        assertThrows(IllegalArgumentException::class.java) { validateWebPageReferer("https://u:p@komica1.org/") }
        assertThrows(IllegalArgumentException::class.java) { validateWebPageReferer("https://komica1.org/#x") }
    }

    @Test fun `cookies are installed only for credentialed request rules`() {
        assertTrue(policy.isCredentialedRequest("https://2cat.uk/cellphone/?res=1".toHttpUrl()))
        assertFalse(policy.isCredentialedRequest("https://2cat.org/hiso/pixmicat.php".toHttpUrl()))
        assertFalse(policy.isCredentialedRequest("https://2cat.org/~futa/".toHttpUrl()))
    }
}
