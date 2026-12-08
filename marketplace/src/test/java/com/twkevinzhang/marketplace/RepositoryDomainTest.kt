package com.twkevinzhang.marketplace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RepositoryDomainTest {
    @Test fun `official repository defaults to the production raw base`() {
        assertEquals(
            "https://raw.githubusercontent.com/komicaviewer/extensions/main",
            RepositoryDomains.OFFICIAL_BASE_URL,
        )
        assertEquals(BuildConfig.OFFICIAL_REPOSITORY_BASE_URL, RepositoryDomains.official.canonicalBaseUrl)
        assertEquals(RepositoryDomainState.ACTIVE, RepositoryDomains.official.state)
    }

    @Test fun `public GitHub web URL becomes its raw main base`() {
        assertEquals(
            "https://raw.githubusercontent.com/acme/extensions/main",
            RepositoryDomain.create("https://github.com/acme/extensions/").canonicalBaseUrl,
        )
        assertEquals(
            "https://repo.example.test/dist",
            RepositoryDomain.create(" https://Repo.Example.test/dist/ ").canonicalBaseUrl,
        )
    }

    @Test fun `GitHub contents access keeps the repository URL`() {
        val domain = RepositoryDomain.create(
            "https://github.com/acme/private-repo",
            RepositoryAccessDescriptor.githubContents(),
        )
        assertEquals("https://github.com/acme/private-repo", domain.canonicalBaseUrl)
    }

    @Test fun `non HTTPS or ambiguous URLs are rejected`() {
        listOf(
            "http://repo.example.test",
            "https://repo.example.test:8443",
            "https://user@repo.example.test",
            "https://repo.example.test/?q=1",
        ).forEach { url ->
            assertThrows(url, RepositoryException::class.java) { RepositoryDomain.create(url) }
        }
        assertThrows(RepositoryException::class.java) {
            RepositoryDomain.create("https://repo.example.test", RepositoryAccessDescriptor.githubContents())
        }
    }
}
