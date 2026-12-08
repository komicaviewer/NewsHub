package com.twkevinzhang.extension_loader

import java.security.MessageDigest

/** Generic contract checks applied to every installed extension package; no repository metadata is consulted. */
internal data class InstalledPackageArtifact(
    val splitSourcePaths: List<String>,
    val requestedPermissions: List<String> = emptyList(),
)

internal data class InstalledPackageMarker(
    val versionCode: Long,
    val sourceDir: String,
    val splitNames: List<String>,
    val splitSourceDirs: List<String>,
    val lastUpdateTime: Long,
    val currentSignerSha256: String,
)

internal data class VerifiedSigningIdentity(
    /** Oldest certificate in the signing history; stable across key rotation and used for identity keys. */
    val identitySignerSha256: String,
    val currentSignerSha256: String,
)

internal fun verifyPackageUnchangedAfterBind(
    initial: InstalledPackageMarker,
    current: InstalledPackageMarker,
) {
    require(current == initial) { "Extension package changed while binding" }
}

internal fun verifyInstalledPackageArtifact(artifact: InstalledPackageArtifact) {
    require(artifact.splitSourcePaths.isEmpty()) { "Split extension APKs are not supported" }
    require(artifact.requestedPermissions.isEmpty()) {
        "Extension package must not request Android permissions"
    }
}

internal fun verifyServiceSet(descriptors: List<ExtensionDescriptor>) {
    require(descriptors.isNotEmpty()) { "Extension package has no Source services" }
    require(descriptors.map(ExtensionDescriptor::sourceId).distinct().size == descriptors.size) {
        "Extension package has duplicate Source ids"
    }
    require(descriptors.map(ExtensionDescriptor::serviceClassName).distinct().size == descriptors.size) {
        "Extension package has duplicate Service classes"
    }
}

/**
 * [signingCertificateHistory] is in rotation order (original certificate first), as returned by
 * `SigningInfo.getSigningCertificateHistory()`.
 */
internal fun verifySigningIdentity(
    hasMultipleSigners: Boolean,
    signingCertificateHistory: List<ByteArray>,
    currentSigners: List<ByteArray>,
): VerifiedSigningIdentity {
    require(!hasMultipleSigners) { "Multi-signer extension packages are not supported" }
    val history = signingCertificateHistory.map(::certificateSha256)
    val current = currentSigners.map(::certificateSha256).toSet()
    require(current.size == 1) { "Extension must have exactly one current signer" }
    val currentSigner = current.single()
    require(currentSigner in history) { "Current signer is outside the signing history" }
    return VerifiedSigningIdentity(
        identitySignerSha256 = history.first(),
        currentSignerSha256 = currentSigner,
    )
}

internal fun certificateSha256(certificate: ByteArray): String =
    MessageDigest.getInstance("SHA-256")
        .digest(certificate)
        .joinToString("") { "%02x".format(it) }
