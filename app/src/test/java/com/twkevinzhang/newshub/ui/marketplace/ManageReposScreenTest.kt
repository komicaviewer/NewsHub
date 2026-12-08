package com.twkevinzhang.newshub.ui.marketplace

import org.junit.Assert.assertEquals
import org.junit.Test
import com.twkevinzhang.marketplace.RepositoryAccessDescriptor
import com.twkevinzhang.marketplace.RepositoryDomain
import com.twkevinzhang.marketplace.RepositoryDomainState

class ManageReposScreenTest {
    @Test
    fun `management UI exposes access and all repository states in Chinese`() {
        val domain = RepositoryDomain(
            id = "99999999-9999-4999-8999-999999999999",
            canonicalBaseUrl = "https://repo.example.test/extensions",
        )
        assertEquals("正常", domain.stateLabel())
        assertEquals("已暫停", domain.copy(state = RepositoryDomainState.SUSPENDED).stateLabel())
        assertEquals("公開 HTTPS", domain.accessLabel())
        assertEquals(
            "GitHub private (main)",
            domain.copy(
                canonicalBaseUrl = "https://github.com/example/private-extensions",
                access = RepositoryAccessDescriptor.githubContents(),
            ).accessLabel(),
        )
    }
}
