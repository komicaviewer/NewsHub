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
import tw.kevinzhang.extension_api.NamedHostCapabilities
import tw.kevinzhang.extension_api.NetworkOperationPolicy
import tw.kevinzhang.extension_api.NetworkOperations
import tw.kevinzhang.extension_api.NetworkRequestRule
import tw.kevinzhang.extension_api.SourceNetworkPolicy
import tw.kevinzhang.extension_api.WebLoginUserAgentProvider
import tw.kevinzhang.extension_api.sha256
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class ExtensionIsolationE2ETest {
    @Test
    fun liveHealthFixtureMatchesPublishedV2NetworkPolicies() {
        assertTrue(SOURCE_POLICIES.all { it.policy.policyVersion == 2 })
        assertTrue(SOURCE_POLICIES.all { it.policy.operations.isEmpty() })
        assertEquals(
            PUBLISHED_POLICY_HASHES,
            SOURCE_POLICIES.associate { it.sourceId to it.policy.sha256() },
        )

        val gamer = SOURCE_POLICIES.single {
            it.sourceId == "tw.kevinzhang.newshub.extension.gamer"
        }.policy
        assertEquals(setOf("api.gamer.com.tw", "forum.gamer.com.tw"), gamer.exactHosts)

        val hackerNews = SOURCE_POLICIES.single {
            it.sourceId == "tw.kevinzhang.newshub.extension.hackernews"
        }.policy
        assertEquals(setOf("hacker-news.firebaseio.com"), hackerNews.exactHosts)

        val komica2Sora = SOURCE_POLICIES.single {
            it.sourceId == "tw.kevinzhang.komica2.sora"
        }.policy
        assertEquals(setOf("2cat.org", "2cat.uk"), komica2Sora.exactHosts)
        assertTrue("komica1.org" in komica2Sora.resourceExactHosts)
    }

    @Test
    fun installedServicesBindAndExecuteWithoutRepositoryMetadata() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val entryPoint = EntryPointAccessors.fromApplication(
            context,
            ExtensionManagementEntryPoint::class.java,
        )
        entryPoint.manager().refreshAllExtensionsAndAwait()
        withTimeout(20_000) {
            while (entryPoint.loader().sourcesFlow.value.size != SOURCE_POLICIES.size) delay(50)
        }

        val installed = entryPoint.manager().installedExtensions.value
        assertEquals(7, installed.size)
        assertEquals(SOURCE_POLICIES.size, installed.sumOf { it.sources.size })
        assertTrue(entryPoint.manager().quarantinedExtensions.value.isEmpty())

        val loadedSources = entryPoint.loader().sourcesFlow.value
        assertTrue(loadedSources.none { it.supportsCommentPagination })
        assertTrue(loadedSources.any { it.alwaysUseRawImage })
        assertTrue(loadedSources.any { !it.alwaysUseRawImage })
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
                SOURCE_POLICIES.filter { it.sourceId in expanded }.map { it.packageName }.toSet(),
            )
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            completePackageSourceIds(setOf("unknown.source"))
        }
    }

    internal fun completePackageSourceIds(sourceIds: Set<String>): Set<String> {
        val selected = SOURCE_POLICIES.filter { it.sourceId in sourceIds }
        require(selected.mapTo(linkedSetOf()) { it.sourceId } == sourceIds) {
            "Unknown Source requested by health profile"
        }
        val packages = selected.mapTo(linkedSetOf()) { it.packageName }
        return SOURCE_POLICIES.filter { it.packageName in packages }.mapTo(linkedSetOf()) { it.sourceId }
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

    private data class TestSourcePolicy(
        val packageName: String,
        val sourceId: String,
        val policy: SourceNetworkPolicy,
    )

    private companion object {
        fun requestRule(
            vararg hosts: String,
            pathPrefixes: Set<String> = setOf("/"),
            credentialed: Boolean = false,
        ) = NetworkRequestRule(
            exactHosts = hosts.toSet(),
            operation = NetworkOperationPolicy(
                name = NetworkOperations.SOURCE_READ,
                methods = setOf("GET"),
                pathPrefixes = pathPrefixes,
                credentialed = credentialed,
            ),
        )

        fun policy(
            requestRules: List<NetworkRequestRule>,
            resourceHosts: Set<String>,
            externalHosts: Set<String>,
            authHosts: Set<String> = emptySet(),
            namedCapabilities: Set<String> = setOf(
                NamedHostCapabilities.RESOURCE_READ,
                NamedHostCapabilities.EXTERNAL_LINK,
            ),
        ) = SourceNetworkPolicy(
            exactHosts = requestRules.flatMapTo(linkedSetOf(), NetworkRequestRule::exactHosts),
            // Version 2 represents request authorization exclusively through requestRules.
            // Keeping the legacy v1 operations map populated makes the loader reject the
            // otherwise correctly hashed policy before any extension can bind.
            operations = emptyMap(),
            namedCapabilities = namedCapabilities,
            policyVersion = 2,
            resourceExactHosts = resourceHosts,
            externalExactHosts = externalHosts,
            authExactHosts = authHosts,
            requestRules = requestRules,
        )

        fun hosts(vararg hosts: String): Set<String> = hosts.toSet()

        val SOURCE_POLICIES = listOf(
            TestSourcePolicy(
                "tw.kevinzhang.newshub.extension.eyny",
                "tw.kevinzhang.eyny",
                policy(
                    requestRules = listOf(
                        requestRule("eyny.com", "www.eyny.com", "www51.eyny.com", "www52.eyny.com", "www53.eyny.com", "www54.eyny.com", credentialed = true),
                    ),
                    resourceHosts = hosts("eyny.com", "www.eyny.com", "www51.eyny.com", "www52.eyny.com", "www53.eyny.com", "www54.eyny.com"),
                    externalHosts = hosts("eyny.com", "www.eyny.com", "www51.eyny.com", "www52.eyny.com", "www53.eyny.com", "www54.eyny.com"),
                    authHosts = hosts("eyny.com", "www.eyny.com", "www51.eyny.com", "www52.eyny.com", "www53.eyny.com", "www54.eyny.com"),
                    namedCapabilities = setOf(
                        NamedHostCapabilities.RESOURCE_READ,
                        NamedHostCapabilities.EXTERNAL_LINK,
                        NamedHostCapabilities.EYNY_CHALLENGE_PROOF,
                    ),
                ),
            ),
            TestSourcePolicy(
                "tw.kevinzhang.newshub.extension.gamer",
                "tw.kevinzhang.newshub.extension.gamer",
                policy(
                    requestRules = listOf(
                        requestRule(
                            "api.gamer.com.tw",
                            pathPrefixes = setOf("/community/v1/", "/mobile_app/forum/v3/"),
                        ),
                        requestRule(
                            "forum.gamer.com.tw",
                            pathPrefixes = setOf("/B.php", "/C.php", "/ajax/"),
                            credentialed = true,
                        ),
                    ),
                    resourceHosts = hosts("i2.bahamut.com.tw"),
                    externalHosts = hosts("forum.gamer.com.tw"),
                    authHosts = hosts("forum.gamer.com.tw", "user.gamer.com.tw", "www.gamer.com.tw"),
                ),
            ),
            TestSourcePolicy(
                "tw.kevinzhang.newshub.extension.hackernews",
                "tw.kevinzhang.newshub.extension.hackernews",
                policy(
                    requestRules = listOf(
                        requestRule("hacker-news.firebaseio.com", pathPrefixes = setOf("/v0/")),
                    ),
                    resourceHosts = hosts("avatars.githubusercontent.com"),
                    externalHosts = hosts("news.ycombinator.com"),
                ),
            ),
            TestSourcePolicy(
                "tw.kevinzhang.newshub.extension.komica",
                "tw.kevinzhang.komica.twocat",
                policy(
                    requestRules = listOf(
                        requestRule("2cat.org", "cat.2nyan.org", "eclair.nagatoyuki.org", "www.gomiga.org"),
                    ),
                    resourceHosts = hosts(
                        "2cat.org", "2cat.uk", "cat.2nyan.org", "eclair.nagatoyuki.org", "www.gomiga.org",
                    ),
                    externalHosts = hosts(
                        "2cat.org", "cat.2nyan.org", "eclair.nagatoyuki.org", "www.gomiga.org",
                    ),
                ),
            ),
            TestSourcePolicy(
                "tw.kevinzhang.newshub.extension.komica",
                "tw.kevinzhang.komica.sora",
                policy(
                    requestRules = listOf(requestRule(
                        "fenrisulfr.org", "gaia.komica1.org", "gita.komica1.org", "iris.komica1.org",
                        "komica.dbfoxtw.me", "msgirls.boguspix.com", "pixmicat.alica.idv.tw",
                        "sister.boguspix.com", "storysol.boguspix.com", "travel.voidfactory.com",
                        "www.karlsland.net",
                    )),
                    resourceHosts = hosts(
                        "fenrisulfr.org", "gaia.komica1.org", "gita.komica1.org", "iris.komica1.org",
                        "komica.dbfoxtw.me", "komica1.org", "msgirls.boguspix.com", "pixmicat.alica.idv.tw",
                        "sister.boguspix.com", "storysol.boguspix.com", "travel.voidfactory.com",
                        "www.karlsland.net",
                    ),
                    externalHosts = hosts(
                        "fenrisulfr.org", "gaia.komica1.org", "gita.komica1.org", "iris.komica1.org",
                        "komica.dbfoxtw.me", "msgirls.boguspix.com", "pixmicat.alica.idv.tw",
                        "sister.boguspix.com", "storysol.boguspix.com", "travel.voidfactory.com",
                        "www.karlsland.net",
                    ),
                ),
            ),
            TestSourcePolicy(
                "tw.kevinzhang.newshub.extension.komica",
                "tw.kevinzhang.akraft",
                policy(
                    requestRules = listOf(requestRule("www.akraft.net", pathPrefixes = setOf("/service/"))),
                    resourceHosts = hosts("www.akraft.net"),
                    externalHosts = hosts("www.akraft.net"),
                ),
            ),
            TestSourcePolicy(
                "tw.kevinzhang.newshub.extension.komica",
                "tw.kevinzhang.nagatoyuki",
                policy(
                    requestRules = listOf(requestRule("eclair.nagatoyuki.org", "selene.zawarudo.org", "www.gomiga.org")),
                    resourceHosts = hosts("eclair.nagatoyuki.org", "selene.zawarudo.org", "www.gomiga.org"),
                    externalHosts = hosts("eclair.nagatoyuki.org", "selene.zawarudo.org", "www.gomiga.org"),
                ),
            ),
            TestSourcePolicy(
                "tw.kevinzhang.newshub.extension.komica",
                "tw.kevinzhang.wtako",
                policy(
                    requestRules = listOf(requestRule("kemono.wtako.net", "rthost.win", "www.karlsland.net")),
                    resourceHosts = hosts("kemono.wtako.net", "rthost.win", "www.karlsland.net"),
                    externalHosts = hosts("kemono.wtako.net", "rthost.win", "www.karlsland.net"),
                ),
            ),
            TestSourcePolicy(
                "tw.kevinzhang.newshub.extension.komica2",
                "tw.kevinzhang.komica2.twocat",
                policy(
                    requestRules = listOf(requestRule("2cat.org", pathPrefixes = setOf("/touhoux/"))),
                    resourceHosts = hosts("2cat.org", "2cat.uk"),
                    externalHosts = hosts("2cat.org"),
                ),
            ),
            TestSourcePolicy(
                "tw.kevinzhang.newshub.extension.komica2",
                "tw.kevinzhang.komica2.sora",
                policy(
                    requestRules = listOf(requestRule("2cat.org", "2cat.uk")),
                    resourceHosts = hosts("2cat.org", "2cat.uk", "komica1.org"),
                    externalHosts = hosts("2cat.org", "2cat.uk"),
                ),
            ),
            TestSourcePolicy(
                "tw.kevinzhang.newshub.extension.komica2",
                "tw.kevinzhang.komica2.zawarudo",
                policy(
                    requestRules = listOf(
                        requestRule(
                            "majeur.zawarudo.org",
                            pathPrefixes = setOf("/demande", "/guro", "/hgame"),
                        ),
                    ),
                    resourceHosts = hosts("majeur.zawarudo.org"),
                    externalHosts = hosts("majeur.zawarudo.org"),
                ),
            ),
            TestSourcePolicy(
                "tw.kevinzhang.newshub.extension.mobile01",
                "tw.kevinzhang.mobile01",
                policy(
                    requestRules = listOf(
                        requestRule(
                            "www.mobile01.com",
                            pathPrefixes = setOf("/forumlist.php", "/topicdetail.php", "/topiclist.php"),
                        ),
                    ),
                    resourceHosts = hosts("attach2.mobile01.com", "www.mobile01.com"),
                    externalHosts = hosts("www.mobile01.com"),
                ),
            ),
            TestSourcePolicy(
                "tw.kevinzhang.newshub.extension.ptt",
                "tw.kevinzhang.newshub.extension.ptt",
                policy(
                    requestRules = listOf(
                        requestRule("www.ptt.cc", pathPrefixes = setOf("/bbs/"), credentialed = true),
                    ),
                    resourceHosts = hosts("i.imgur.com", "www.ptt.cc"),
                    externalHosts = hosts("www.ptt.cc"),
                    authHosts = hosts("www.ptt.cc"),
                    namedCapabilities = setOf(
                        NamedHostCapabilities.RESOURCE_READ,
                        NamedHostCapabilities.EXTERNAL_LINK,
                        NamedHostCapabilities.PTT_ADULT_CONSENT_STATUS,
                    ),
                ),
            ),
        )

        val PUBLISHED_POLICY_HASHES = mapOf(
            "tw.kevinzhang.eyny" to "50b0cfb205cbd9e658e176a91e5ba92ea4abd97a088427e5d1db0f1300efdf51",
            "tw.kevinzhang.newshub.extension.gamer" to "d83562d39c756463f9e5d1ed8028cfde5ba53abb821d5f3c2e45ec71bcefc5dc",
            "tw.kevinzhang.newshub.extension.hackernews" to "87ecb81f9a175c91143a1400997454dbe552f83c437154c5cc89558209654c24",
            "tw.kevinzhang.komica.twocat" to "950e16defa0919fd7aa9eca0ac7929c12a28734bb3b36d6676205bdfe8bcf762",
            "tw.kevinzhang.komica.sora" to "bb1286c07671815139a69081e1356b865e1236e789f6b62511e6a1d9b568eb7f",
            "tw.kevinzhang.akraft" to "2d2d298c9c47ec1d631c73e40010a4f3582059577d2bc805b3c536a483d7433a",
            "tw.kevinzhang.nagatoyuki" to "eef264703bf2d8e8daa00b1882b71f6c82a2b2bd3d7b7e596fbcb44a5cadfc14",
            "tw.kevinzhang.wtako" to "92741d5558334282df9cc240010ea3ef4a141ced4a5a135311802241f13b2c00",
            "tw.kevinzhang.komica2.twocat" to "692ca4fc6068b2aaec7375ab7e819d51c7a218f92402b77568ea9fd1ffd317a5",
            "tw.kevinzhang.komica2.sora" to "2e9f6788904a5f7546292b947af18d65569e2b4152c2a1b0f4aa2952e71da70f",
            "tw.kevinzhang.komica2.zawarudo" to "585d25644328939cbbed7183690c09749500806832831d34c82632527b3880f6",
            "tw.kevinzhang.mobile01" to "6d5f1c025d40a396d73b793ce4a3ff0a23f9495531b7163d2d271b7c5f9e0cdf",
            "tw.kevinzhang.newshub.extension.ptt" to "974635280b574bbf7ba5c4e48ce6eb7fa4ffc8f9b59dde456322b37037ef3edc",
        )
    }
}
