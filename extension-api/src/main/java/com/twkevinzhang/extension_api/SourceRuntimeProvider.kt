package com.twkevinzhang.extension_api

import java.util.UUID

/** Stable repository-domain UUID used by the repository bundled with NewsHub. */
const val BUILTIN_REPOSITORY_DOMAIN_ID = "00000000-0000-0000-0000-000000000001"

data class SourceIdentity(
    val packageName: String,
    /** Oldest certificate in the APK signing history; stable across key rotation. Identity keys must use this. */
    val signerSha256: String,
    val sourceId: String,
    /** Certificate currently signing the installed APK; the loader verifies it belongs to the signing history. */
    val currentSignerSha256: String = signerSha256,
    /** Canonical UUID of the identity domain; the loader always uses [BUILTIN_REPOSITORY_DOMAIN_ID]. */
    val repositoryDomainId: String = BUILTIN_REPOSITORY_DOMAIN_ID,
) {
    init {
        require(runCatching { UUID.fromString(repositoryDomainId).toString() == repositoryDomainId }.getOrDefault(false)) {
            "Repository domain id must be a canonical UUID"
        }
    }
}

object NetworkOperations {
    /** A bounded, Host-authorized source fetch. Raw sockets and arbitrary operation names are forbidden. */
    const val SOURCE_READ = "source_read"
}

/** Constructed by the Host; the loader never implements network or credential policy itself. */
interface HostBrokerProvider {
    fun brokerFor(identity: SourceIdentity): IHostBroker

    /** Revokes the network broker of an unbound or updated Source. */
    fun revoke(identity: SourceIdentity)
}
