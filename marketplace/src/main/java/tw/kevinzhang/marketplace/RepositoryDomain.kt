package tw.kevinzhang.marketplace

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import tw.kevinzhang.extension_api.BUILTIN_REPOSITORY_DOMAIN_ID
import java.io.IOException
import java.util.Locale
import java.util.UUID

/** User-controlled local state of a repository; it is never derived from repository content. */
enum class RepositoryDomainState { ACTIVE, SUSPENDED, REVOKED }

/**
 * An extension repository: a base URL serving `repo.json`, `index.min.json`, `apk/` and `icon/`,
 * how to reach it, and the user's local state.
 */
data class RepositoryDomain(
    val id: String,
    val canonicalBaseUrl: String,
    val state: RepositoryDomainState = RepositoryDomainState.ACTIVE,
    val access: RepositoryAccessDescriptor = RepositoryAccessDescriptor.publicHttps(),
) {
    init {
        require(UUID.fromString(id).toString() == id) { "Repository domain id must be a canonical UUID" }
        require(canonicalRepositoryBaseUrl(canonicalBaseUrl).toString().trimEnd('/') == canonicalBaseUrl) {
            "Repository base URL must be canonical"
        }
        if (access.kind == RepositoryAccessKind.GITHUB_CONTENTS) {
            requireGithubRepositoryBaseUrl(canonicalBaseUrl)
        }
    }

    val isBuiltin: Boolean get() = id == RepositoryDomains.OFFICIAL_ID

    val baseUrl: HttpUrl get() = "$canonicalBaseUrl/".toHttpUrlOrNull()
        ?: throw RepositoryException("Invalid repository base URL")

    companion object {
        /** A new user repository. A public `https://github.com/owner/repo` URL means its raw `main` branch. */
        fun create(url: String, access: RepositoryAccessDescriptor = RepositoryAccessDescriptor.publicHttps()) =
            RepositoryDomain(
                id = UUID.randomUUID().toString(),
                canonicalBaseUrl = canonicalRepositoryBaseUrl(
                    if (access.kind == RepositoryAccessKind.PUBLIC_HTTPS) githubWebToRawBase(url) else url,
                ).toString().trimEnd('/'),
                access = access,
            )
    }
}

internal class RepositoryException(message: String, cause: Throwable? = null) : IOException(message, cause)

internal fun canonicalRepositoryBaseUrl(value: String): HttpUrl {
    val parsed = value.trim().toHttpUrlOrNull()
        ?: throw RepositoryException("Invalid repository URL")
    if (parsed.scheme != "https" || parsed.username.isNotEmpty() || parsed.password.isNotEmpty() ||
        parsed.query != null || parsed.fragment != null || parsed.port != 443
    ) {
        throw RepositoryException("Repository URL must be a fixed HTTPS origin")
    }
    if (parsed.encodedPathSegments.any { it == "." || it == ".." }) {
        throw RepositoryException("Repository URL contains path traversal")
    }
    return parsed.newBuilder()
        .host(parsed.host.lowercase(Locale.ROOT))
        .encodedPath(parsed.encodedPath.trimEnd('/').ifEmpty { "/" })
        .build()
}

private fun githubWebToRawBase(url: String): String {
    val parsed = url.trim().toHttpUrlOrNull() ?: return url
    val segments = parsed.pathSegments.filter(String::isNotEmpty)
    if (parsed.host.lowercase(Locale.ROOT) != "github.com" || segments.size != 2) return url
    return "https://raw.githubusercontent.com/${segments[0]}/${segments[1]}/main"
}

object RepositoryDomains {
    const val OFFICIAL_ID = BUILTIN_REPOSITORY_DOMAIN_ID
    val OFFICIAL_BASE_URL: String = BuildConfig.OFFICIAL_REPOSITORY_BASE_URL

    val official = RepositoryDomain(id = OFFICIAL_ID, canonicalBaseUrl = OFFICIAL_BASE_URL)
}
