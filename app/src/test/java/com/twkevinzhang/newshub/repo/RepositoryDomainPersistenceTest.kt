package com.twkevinzhang.newshub.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import com.twkevinzhang.marketplace.RepositoryAccessDescriptor
import com.twkevinzhang.marketplace.RepositoryAccessKind
import com.twkevinzhang.marketplace.RepositoryCredentialBinding
import com.twkevinzhang.marketplace.RepositoryDomain
import com.twkevinzhang.marketplace.RepositoryDomainState
import com.twkevinzhang.marketplace.RepositoryDomains

class RepositoryDomainPersistenceTest {
    @Test fun `entries persisted with signed metadata fields still decode`() {
        val fingerprint = "a".repeat(64)
        val persisted = """[
            {"id":"${RepositoryDomains.OFFICIAL_ID}","canonicalBaseUrl":"https://raw.githubusercontent.com/komicaviewer/extensions/main","trustMode":"BUILTIN_PINNED","state":"ACTIVE","rootThreshold":1,"rootKeyFingerprints":["$fingerprint"],"accessKind":"PUBLIC_HTTPS","accessBinding":"NONE","repositoryPath":""},
            {"id":"00000000-0000-4000-8000-000000000010","canonicalBaseUrl":"https://repo.example.test/extensions","trustMode":"USER_PINNED","state":"SUSPENDED","rootThreshold":1,"rootKeyFingerprints":["$fingerprint"]},
            {"id":"00000000-0000-4000-8000-000000000011","canonicalBaseUrl":"https://github.com/org/repo","trustMode":"USER_PINNED","state":"EXPIRED","rootThreshold":2,"rootKeyFingerprints":["$fingerprint","${"b".repeat(64)}"],"accessKind":"GITHUB_CONTENTS","accessRevision":"release/stable"},
            {"id":"00000000-0000-4000-8000-000000000012","canonicalBaseUrl":"https://revoked.example.test","trustMode":"USER_PINNED","state":"REVOKED","rootThreshold":1,"rootKeyFingerprints":["$fingerprint"]}
        ]"""

        val decoded = decodeRepositoryDomains(persisted)

        assertEquals(RepositoryDomains.OFFICIAL_ID, decoded[0].id)
        assertEquals(
            RepositoryDomain("00000000-0000-4000-8000-000000000010", "https://repo.example.test/extensions",
                RepositoryDomainState.SUSPENDED),
            decoded[1],
        )
        assertEquals(RepositoryDomainState.ACTIVE, decoded[2].state)
        assertEquals(RepositoryAccessKind.GITHUB_CONTENTS, decoded[2].access.kind)
        assertEquals("release/stable", decoded[2].access.revision)
        assertEquals(RepositoryCredentialBinding.MANUAL_PAT, decoded[2].access.credentialBinding)
        assertEquals(3, decoded.size) // a source revoked by an older version is dropped
    }

    @Test fun `an unreadable entry does not hide the others`() {
        val persisted = """[
            {"id":"not-a-uuid","canonicalBaseUrl":"https://broken.example.test","state":"ACTIVE"},
            {"id":"00000000-0000-4000-8000-000000000010","canonicalBaseUrl":"http://insecure.example.test","state":"ACTIVE"},
            {"id":"00000000-0000-4000-8000-000000000011","canonicalBaseUrl":"https://repo.example.test","state":"ACTIVE"}
        ]"""

        assertEquals(listOf("00000000-0000-4000-8000-000000000011"), decodeRepositoryDomains(persisted).map { it.id })
        assertEquals(emptyList<RepositoryDomain>(), decodeRepositoryDomains("not json"))
    }

    @Test fun `domain records round trip every state and access binding without credentials`() {
        val domains = RepositoryDomainState.entries.mapIndexed { index, state ->
            RepositoryDomain(
                id = "00000000-0000-4000-8000-${(index + 10).toString().padStart(12, '0')}",
                canonicalBaseUrl = "https://repo$index.example.test/extensions",
                state = state,
            )
        } + RepositoryDomain(
            id = "00000000-0000-4000-8000-000000000099",
            canonicalBaseUrl = "https://github.com/example/private-extensions",
            access = RepositoryAccessDescriptor.githubContents("release", "套件/repo", RepositoryCredentialBinding.GITHUB_ACCOUNT),
        )

        val encoded = encodeRepositoryDomains(domains)

        assertEquals(domains, decodeRepositoryDomains(encoded))
        assertFalse(encoded.contains("token", ignoreCase = true))
        assertFalse(encoded.contains("root", ignoreCase = true))
    }
}
