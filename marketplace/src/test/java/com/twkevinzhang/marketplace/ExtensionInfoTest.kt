package com.twkevinzhang.marketplace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import com.twkevinzhang.marketplace.data.AvailableSource
import com.twkevinzhang.marketplace.data.InstallState

class ExtensionInfoTest {
    private val raw = RepositoryDomain(
        id = "11111111-1111-1111-1111-111111111111",
        canonicalBaseUrl = "https://raw.githubusercontent.com/komicaviewer/extensions/main",
    )

    @Test fun `parses the published plain index and maps apk and icon under the raw base`() {
        val extensions = parseExtensionIndex(INDEX, raw)

        val eyny = extensions.single()
        assertEquals("com.twkevinzhang.newshub.extension.eyny", eyny.id)
        assertEquals("NewsHub: EYNY", eyny.name)
        assertEquals(8L, eyny.version)
        assertEquals("0.1.7", eyny.versionName)
        assertEquals("zh-TW", eyny.language)
        assertEquals(
            "https://raw.githubusercontent.com/komicaviewer/extensions/main/apk/newshub-eyny-v0.1.7.apk",
            eyny.apkUrl,
        )
        assertEquals(
            "https://raw.githubusercontent.com/komicaviewer/extensions/main/icon/com.twkevinzhang.newshub.extension.eyny.png",
            eyny.iconUrl,
        )
        assertEquals(listOf(AvailableSource("com.twkevinzhang.eyny", "EYNY", "zh-TW", "https://eyny.com")), eyny.sources)
        assertEquals(raw.id, eyny.repositoryDomainId)
    }

    @Test fun `GitHub contents repository maps apk under its virtual base and has no unauthenticated icon`() {
        val github = RepositoryDomain(
            id = "22222222-2222-2222-2222-222222222222",
            canonicalBaseUrl = "https://github.com/acme/private-repo",
            access = RepositoryAccessDescriptor.githubContents(),
        )
        val eyny = parseExtensionIndex(INDEX, github).single()
        assertEquals("https://github.com/acme/private-repo/apk/newshub-eyny-v0.1.7.apk", eyny.apkUrl)
        assertNull(eyny.iconUrl)
    }

    @Test fun `file names cannot leave the apk directory`() {
        val entry = INDEX.replace("newshub-eyny-v0.1.7.apk", "../../evil.apk")
        assertEquals(
            "https://raw.githubusercontent.com/komicaviewer/extensions/main/apk/..%2F..%2Fevil.apk",
            parseExtensionIndex(entry, raw).single().apkUrl,
        )
    }

    @Test fun `parses repo json`() {
        val metadata = parseRepoMetadata(
            """{"name":"NewsHub Extensions","iconUrl":"https://example.test/i.png","description":"d",""" +
                """"baseUrl":"https://example.test","website":"https://example.test/w","signingKeyFingerprint":"ab"}""",
        )
        assertEquals("NewsHub Extensions", metadata.name)
        assertEquals("https://example.test/i.png", metadata.iconUrl)
    }

    @Test fun `entries without package or apk and malformed files are rejected`() {
        assertThrows(RepositoryException::class.java) { parseExtensionIndex("""[{"pkg":"a"}]""", raw) }
        assertThrows(RepositoryException::class.java) { parseExtensionIndex("{", raw) }
        assertThrows(RepositoryException::class.java) { parseExtensionIndex("", raw) }
    }

    @Test fun `install state compares version codes only`() {
        assertEquals(InstallState.NOT_INSTALLED, installStateFor(null, 3))
        assertEquals(InstallState.UPDATE_AVAILABLE, installStateFor(2, 3))
        assertEquals(InstallState.INSTALLED, installStateFor(3, 3))
        assertEquals(InstallState.INSTALLED, installStateFor(4, 3))
    }

    private companion object {
        val INDEX = """
            [{"pkg":"com.twkevinzhang.newshub.extension.eyny","name":"NewsHub: EYNY","versionCode":8,
              "versionName":"0.1.7","lang":"zh-TW","apkName":"newshub-eyny-v0.1.7.apk",
              "iconName":"com.twkevinzhang.newshub.extension.eyny.png",
              "sha256":"5e1ce8bbf611d051f72e97af64aa02fcd926112064b84b8925c131c21d689abe",
              "sources":[{"id":"com.twkevinzhang.eyny","name":"EYNY","lang":"zh-TW","baseUrl":"https://eyny.com"}]}]
        """.trimIndent()
    }
}
