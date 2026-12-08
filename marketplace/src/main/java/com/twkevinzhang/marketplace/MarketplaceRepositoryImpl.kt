package com.twkevinzhang.marketplace

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.pm.PackageInfoCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import com.twkevinzhang.marketplace.data.ExtensionInfo
import com.twkevinzhang.marketplace.data.InstallState
import com.twkevinzhang.marketplace.data.RepoMetadata
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named

class MarketplaceRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    @Named("repositoryHttpClient") private val okHttpClient: OkHttpClient,
    private val credentialStore: RepositoryCredentialStore,
) : MarketplaceRepository {

    override suspend fun validateRepository(domain: RepositoryDomain, credential: RepositoryAccessCredential?) {
        val transport = transport(domain) { credential }
        val read: suspend () -> Unit = {
            withContext(Dispatchers.IO) {
                parseRepoMetadata(transport.fetchText(domain.fileUrl(REPO_METADATA_FILE)))
                parseExtensionIndex(transport.fetchText(domain.fileUrl(EXTENSION_INDEX_FILE)), domain)
            }
        }
        if (credential != null) credential.authorized(read) else read()
    }

    override suspend fun fetchRepoMetadata(domain: RepositoryDomain): RepoMetadata = withAccess(domain) { transport ->
        withContext(Dispatchers.IO) { parseRepoMetadata(transport.fetchText(domain.fileUrl(REPO_METADATA_FILE))) }
    }

    override suspend fun fetchExtensions(domain: RepositoryDomain): List<ExtensionInfo> = withAccess(domain) { transport ->
        withContext(Dispatchers.IO) {
            parseExtensionIndex(transport.fetchText(domain.fileUrl(EXTENSION_INDEX_FILE)), domain)
        }
    }

    override fun getInstallState(info: ExtensionInfo): InstallState {
        val installedVersion = try {
            PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(info.id, 0))
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
        return installStateFor(installedVersion, info.version)
    }

    override suspend fun downloadApk(domain: RepositoryDomain, info: ExtensionInfo): File {
        require(info.repositoryDomainId == domain.id) { "APK belongs to a different repository" }
        val destination = File(context.cacheDir, "${UUID.randomUUID()}.apk")
        return withAccess(domain) { transport ->
            repositoryFileOperation(destination, Dispatchers.IO) {
                destination.writeBytes(transport.fetchRequired(info.apkUrl.toHttpUrl(), MAX_APK_BYTES))
                destination
            }
        }
    }

    override suspend fun withRepositoryAccess(domain: RepositoryDomain, action: suspend () -> Unit) =
        withAccess(domain) { action() }

    private suspend fun <T> withAccess(domain: RepositoryDomain, action: suspend (RepositoryContentTransport) -> T): T {
        if (domain.state != RepositoryDomainState.ACTIVE) throw RepositoryException("Repository is not active")
        if (domain.access.kind != RepositoryAccessKind.GITHUB_CONTENTS) return action(transport(domain) { null })
        val credential = credentialStore.getCredential(domain) ?: throw RepositoryAccessRequiredException(
            domain.id, RepositoryAccessFailureReason.MISSING_CREDENTIAL)
        return credential.authorized { action(transport(domain) { credential }) }
    }

    private fun transport(domain: RepositoryDomain, credential: suspend () -> RepositoryAccessCredential?) =
        RepositoryContentTransport(
            baseClient = okHttpClient,
            canonicalBaseUrl = domain.canonicalBaseUrl,
            access = domain.access,
            domainId = domain.id,
            credentialProvider = credential,
        )

    private suspend fun RepositoryContentTransport.fetchText(url: HttpUrl): String =
        fetchRequired(url, MAX_INDEX_BYTES).toString(Charsets.UTF_8)

    private companion object {
        const val MAX_INDEX_BYTES = 4L * 1024 * 1024
        const val MAX_APK_BYTES = 64L * 1024 * 1024
    }
}
