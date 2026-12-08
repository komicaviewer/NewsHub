package com.twkevinzhang.newshub.ui.marketplace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.twkevinzhang.extension_loader.LocalExtension
import com.twkevinzhang.marketplace.RepositoryDomain
import com.twkevinzhang.marketplace.data.ExtensionInfo
import com.twkevinzhang.marketplace.data.RepoMetadata

class MarketplaceLocalExtensionsTest {

    private fun local(pkg: String) = LocalExtension(pkg, pkg, "1", emptyList(), emptyList())

    private fun group(vararg packages: String) = RepoGroup(
        domain = RepositoryDomain(
            id = "99999999-9999-4999-8999-999999999999",
            canonicalBaseUrl = "https://repo.example.test/extensions",
        ),
        metadata = RepoMetadata(name = "Repo"),
        extensions = packages.map { pkg ->
            ExtensionInfo(
                id = pkg,
                name = pkg,
                version = 1,
                versionName = "1",
                language = "zh-TW",
                iconUrl = null,
                apkUrl = "https://repo.example.test/extensions/apk/$pkg.apk",
            )
        },
    )

    @Test fun `package listed by any remote index is excluded`() {
        val result = localOnly(listOf(local("side.pkg"), local("eyny.pkg")), listOf(group("eyny.pkg")), loading = false)
        assertEquals(listOf("side.pkg"), result.map { it.pkgName })
    }

    @Test fun `all local shown when remote index empty`() {
        assertEquals(2, localOnly(listOf(local("a"), local("b")), emptyList(), loading = false).size)
    }

    @Test fun `nothing is local while remote groups are still loading`() {
        assertEquals(emptyList<LocalExtension>(), localOnly(listOf(local("eyny.pkg")), emptyList(), loading = true))
    }

    @Test fun `loaded groups still filter while a refresh is running`() {
        val result = localOnly(listOf(local("side.pkg"), local("eyny.pkg")), listOf(group("eyny.pkg")), loading = true)
        assertEquals(listOf("side.pkg"), result.map { it.pkgName })
    }

    @Test fun `empty state only when no local and no remote`() {
        assertTrue(showsEmptyState(emptyList(), emptyList()))
        assertFalse(showsEmptyState(listOf(local("a")), emptyList()))
        assertFalse(showsEmptyState(emptyList(), listOf(group("x"))))
    }
}
