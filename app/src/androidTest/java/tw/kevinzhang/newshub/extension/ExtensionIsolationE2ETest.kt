package tw.kevinzhang.newshub.extension

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tw.kevinzhang.extension_api.AuthSpec
import tw.kevinzhang.extension_api.AuthenticatedSource
import tw.kevinzhang.extension_api.BUILTIN_REPOSITORY_DOMAIN_ID
import tw.kevinzhang.extension_api.ImageQuality
import tw.kevinzhang.extension_api.WebLoginUserAgentProvider
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class ExtensionIsolationE2ETest {
    @Test
    fun installedServicesBindAndExecuteWithoutRepositoryMetadata() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val entryPoint = EntryPointAccessors.fromApplication(
            context,
            ExtensionManagementEntryPoint::class.java,
        )
        entryPoint.manager().refreshAllExtensionsAndAwait()
        withTimeout(20_000) {
            while (entryPoint.loader().sourcesFlow.value.size != SOURCES.size) delay(50)
        }

        val installed = entryPoint.manager().installedExtensions.value
        assertEquals(7, installed.size)
        assertEquals(SOURCES.size, installed.sumOf { it.sources.size })
        assertTrue(entryPoint.manager().quarantinedExtensions.value.isEmpty())

        val loadedSources = entryPoint.loader().sourcesFlow.value
        assertTrue(loadedSources.any { it.defaultTimelineImage == ImageQuality.ORIGINAL })
        assertTrue(loadedSources.any { it.defaultTimelineImage == ImageQuality.THUMBNAIL })
        val authenticated = loadedSources.filterIsInstance<AuthenticatedSource>()
        assertEquals(
            setOf(
                "tw.kevinzhang.eyny",
                "tw.kevinzhang.newshub.extension.gamer",
                "tw.kevinzhang.newshub.extension.ptt",
            ),
            authenticated.mapTo(linkedSetOf()) { it.id },
        )
        assertTrue(
            authenticated.joinToString { "${it.id}:needsLogin=${it.needsLogin}" },
            authenticated.none { it.needsLogin },
        )
        authenticated.forEach { source ->
            val auth = source.authSpec as AuthSpec.WebCookie
            assertTrue(auth.allowedHosts.isNotEmpty())
            assertTrue(auth.cookieOrigins.isNotEmpty())
            assertTrue(auth.cookieDomains.isNotEmpty())
        }
        val eyny = authenticated.single { it.id == "tw.kevinzhang.eyny" }
        assertTrue((eyny as WebLoginUserAgentProvider).webLoginUserAgent.isNotBlank())

        // Identity keys (session storage, Room source_identities) must stay on the builtin domain
        // and the single installed signer so existing user data keeps resolving.
        val hackerNews = entryPoint.loader().getSource("tw.kevinzhang.newshub.extension.hackernews")
            ?: error("Hacker News Source was not loaded")
        @Suppress("DEPRECATION")
        val hackerNewsInfo = context.packageManager.getPackageInfo(
            "tw.kevinzhang.newshub.extension.hackernews",
            PackageManager.GET_SIGNING_CERTIFICATES,
        )
        val identity = requireNotNull(hackerNews.sourceIdentity)
        assertEquals(BUILTIN_REPOSITORY_DOMAIN_ID, identity.repositoryDomainId)
        assertEquals(installedSignerSha256(hackerNewsInfo), identity.signerSha256)

        // Sora categories are in-memory constants. A successful response proves the explicit
        // Binder/PFD protocol executed extension code without relying on external network state.
        val sora = entryPoint.loader().getSource("tw.kevinzhang.komica.sora")
            ?: error("Sora Source was not loaded")
        val categories = withTimeout(10_000) { sora.getBoardCategories() }
        assertTrue(categories.isNotEmpty())
        assertEquals("tw.kevinzhang.newshub.extension.komica", sora.sourceIdentity?.packageName)
    }

    @Test
    fun partialHealthSelectionExpandsOnlyToItsPackageSources() {
        listOf("komica" to 5, "komica2" to 3).forEach { (bundle, count) ->
            val requested = setOf("tw.kevinzhang.$bundle.twocat")
            val expanded = completePackageSourceIds(requested)
            assertEquals(count, expanded.size)
            assertTrue(expanded.containsAll(requested))
            assertEquals(
                setOf("tw.kevinzhang.newshub.extension.$bundle"),
                SOURCES.filter { it.sourceId in expanded }.map { it.packageName }.toSet(),
            )
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            completePackageSourceIds(setOf("unknown.source"))
        }
    }

    internal fun completePackageSourceIds(sourceIds: Set<String>): Set<String> {
        val selected = SOURCES.filter { it.sourceId in sourceIds }
        require(selected.mapTo(linkedSetOf()) { it.sourceId } == sourceIds) {
            "Unknown Source requested by health profile"
        }
        val packages = selected.mapTo(linkedSetOf()) { it.packageName }
        return SOURCES.filter { it.packageName in packages }.mapTo(linkedSetOf()) { it.sourceId }
    }

    internal fun installedSignerSha256(packageInfo: android.content.pm.PackageInfo): String {
        val signingInfo = requireNotNull(packageInfo.signingInfo) { "Extension package has no signing identity" }
        require(!signingInfo.hasMultipleSigners()) { "Health fixture requires one current signer" }
        val current = signingInfo.apkContentsSigners.toList()
        require(current.size == 1) { "Health fixture requires one current signer" }
        return MessageDigest.getInstance("SHA-256")
            .digest(current.single().toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private data class TestSource(
        val packageName: String,
        val sourceId: String,
    )

    private companion object {
        val SOURCES = listOf(
            TestSource("tw.kevinzhang.newshub.extension.eyny", "tw.kevinzhang.eyny"),
            TestSource("tw.kevinzhang.newshub.extension.gamer", "tw.kevinzhang.newshub.extension.gamer"),
            TestSource("tw.kevinzhang.newshub.extension.hackernews", "tw.kevinzhang.newshub.extension.hackernews"),
            TestSource("tw.kevinzhang.newshub.extension.komica", "tw.kevinzhang.komica.twocat"),
            TestSource("tw.kevinzhang.newshub.extension.komica", "tw.kevinzhang.komica.sora"),
            TestSource("tw.kevinzhang.newshub.extension.komica", "tw.kevinzhang.akraft"),
            TestSource("tw.kevinzhang.newshub.extension.komica", "tw.kevinzhang.nagatoyuki"),
            TestSource("tw.kevinzhang.newshub.extension.komica", "tw.kevinzhang.wtako"),
            TestSource("tw.kevinzhang.newshub.extension.komica2", "tw.kevinzhang.komica2.twocat"),
            TestSource("tw.kevinzhang.newshub.extension.komica2", "tw.kevinzhang.komica2.sora"),
            TestSource("tw.kevinzhang.newshub.extension.komica2", "tw.kevinzhang.komica2.zawarudo"),
            TestSource("tw.kevinzhang.newshub.extension.mobile01", "tw.kevinzhang.mobile01"),
            TestSource("tw.kevinzhang.newshub.extension.ptt", "tw.kevinzhang.newshub.extension.ptt"),
        )
    }
}
