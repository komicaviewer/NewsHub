package com.twkevinzhang.extension_loader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.twkevinzhang.extension_api.ExtensionProtocol

class InstalledExtensionVerifierTest {
    @Test fun `rejects split APKs and every requested Android permission`() {
        verifyInstalledPackageArtifact(InstalledPackageArtifact(splitSourcePaths = emptyList()))

        assertTrue(
            runCatching {
                verifyInstalledPackageArtifact(InstalledPackageArtifact(splitSourcePaths = listOf("config.arm64_v8a.apk")))
            }.isFailure,
        )
        val permissionError = runCatching {
            verifyInstalledPackageArtifact(
                InstalledPackageArtifact(
                    splitSourcePaths = emptyList(),
                    requestedPermissions = listOf("android.permission.INTERNET"),
                ),
            )
        }.exceptionOrNull()
        assertTrue(permissionError?.message.orEmpty().contains("must not request Android permissions"))
    }

    @Test fun `service set needs at least one Source and no duplicate ids or classes`() {
        val descriptor = descriptor("example.source", "example.extension.ExampleService")
        verifyServiceSet(listOf(descriptor, descriptor("other.source", "example.extension.OtherService")))

        assertTrue(runCatching { verifyServiceSet(emptyList()) }.isFailure)
        assertTrue(runCatching { verifyServiceSet(listOf(descriptor, descriptor)) }.isFailure)
        assertTrue(
            runCatching {
                verifyServiceSet(listOf(descriptor, descriptor("other.source", descriptor.serviceClassName)))
            }.isFailure,
        )
    }

    @Test fun `package replacement marker rejects every bind-time drift`() {
        val initial = InstalledPackageMarker(
            versionCode = 9,
            sourceDir = "/data/app/example/base.apk",
            splitNames = emptyList(),
            splitSourceDirs = emptyList(),
            lastUpdateTime = 1_800_000_000_000L,
            currentSignerSha256 = "b".repeat(64),
        )
        verifyPackageUnchangedAfterBind(initial, initial)
        listOf(
            initial.copy(versionCode = 10),
            initial.copy(sourceDir = "/data/app/replaced/base.apk"),
            initial.copy(splitNames = listOf("config")),
            initial.copy(splitSourceDirs = listOf("/data/app/replaced/config.apk")),
            initial.copy(lastUpdateTime = initial.lastUpdateTime + 1),
            initial.copy(currentSignerSha256 = "d".repeat(64)),
        ).forEach { changed ->
            assertTrue(runCatching { verifyPackageUnchangedAfterBind(initial, changed) }.isFailure)
        }
    }

    @Test fun `certificate digest is lowercase zero-padded SHA-256 hex`() {
        // Pins the encoding persisted in session storage keys and Room source_identities rows.
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            certificateSha256("abc".toByteArray()),
        )
    }

    @Test fun `identity signer of a non-rotated APK is its single current signer`() {
        val cert = "current-cert".toByteArray()

        val identity = verifySigningIdentity(false, listOf(cert), listOf(cert))

        assertEquals(certificateSha256(cert), identity.identitySignerSha256)
        assertEquals(identity.currentSignerSha256, identity.identitySignerSha256)
    }

    @Test fun `identity signer of a rotated APK is the oldest certificate in history`() {
        val original = "original-cert".toByteArray()
        val rotated = "rotated-cert".toByteArray()

        val identity = verifySigningIdentity(false, listOf(original, rotated), listOf(rotated))

        assertEquals(certificateSha256(original), identity.identitySignerSha256)
        assertEquals(certificateSha256(rotated), identity.currentSignerSha256)
    }

    @Test fun `rejects multi-signer, missing, plural, or out-of-history current signers`() {
        val cert = "cert".toByteArray()
        listOf(
            { verifySigningIdentity(true, emptyList(), listOf(cert)) },
            { verifySigningIdentity(false, listOf(cert), emptyList()) },
            { verifySigningIdentity(false, listOf(cert), listOf(cert, "other".toByteArray())) },
            { verifySigningIdentity(false, listOf("other".toByteArray()), listOf(cert)) },
        ).forEach { check ->
            assertTrue(runCatching { check() }.isFailure)
        }
    }

    private fun descriptor(sourceId: String, serviceClass: String) = ExtensionDescriptor(
        packageName = "example.extension",
        serviceClassName = serviceClass,
        processName = "example.extension:source",
        sourceId = sourceId,
        name = "Example",
        lang = "en",
        baseUrl = "https://example.com",
        protocol = ExtensionProtocol.VERSION,
    )
}
