# NewsHub — Agent Onboarding Guide

A multi-module Android app (Kotlin + Jetpack Compose + Hilt) that aggregates forum/imageboard content via a pluggable Source system. Think "Mihon for forums."

---

## Module Map

```
NewsHub/
├── app/                   # Main Android app (UI, navigation, ViewModels, DI wiring)
├── extension-api/         # Source API + bounded AIDL/PFD isolated-service protocol
├── extension-loader/      # Discovers, verifies, and binds isolated Source services
├── marketplace/           # Extension repo parsing, APK download, install state
└── data/                  # Room DB: user collections, board subscriptions, reading history, saved posts
```

---

## Key Abstractions

### Source (`extension-api`)
`com.twkevinzhang.extension_api.Source` — the plugin interface every news source must implement.
- `id`, `name`, `language`, `version`, `iconUrl`
- `getBoardCategories()`, `getBoardPage(request)`, `getThreadSummaries(board, page)`, `getThread(summary)`
- Board catalogs are source-owned and paged. An empty query returns the source's popular
  boards; non-empty queries search remotely or within that source's catalog.
- `onAttach(SourceRuntime)` — source-scoped network/auth capabilities supplied inside the isolated process
- `requiresLogin`, `loginUrl`, `loginPageLoadJs` — WebView auth support

### ExtensionLoader (`extension-loader`)
`ExtensionLoader` interface exposes:
- `sourcesFlow: StateFlow<List<Source>>` — **reactive**, auto-updates on APK install/uninstall
- `getAllSources()` / `getSource(id)` — convenience synchronous wrappers

`ExtensionLoaderImpl` combines:

1. APK extension sources from `ExtensionManager.installedExtensions`

### ExtensionManager (`extension-loader`)
Singleton. Queries the explicit `com.twkevinzhang.newshub.extension.SERVICE` contract, verifies Service flags, bind permission, Source metadata, and generic package/signer sanity (no split APKs, no requested Android permissions, exactly one current signer), then binds by explicit `ComponentName`. Any installed APK that satisfies this contract loads, including sideloaded ones; repository metadata is not consulted. `SourceIdentity` uses the builtin repository domain and the oldest certificate in the signing history. Extension code never loads into the Host process.

### ExtensionReceiver (`app`)
`@AndroidEntryPoint` BroadcastReceiver at `com.twkevinzhang.newshub.extension.ExtensionReceiver`. Listens for `PACKAGE_ADDED/REPLACED/REMOVED`, filters to NewsHub extensions, calls `ExtensionManager.notifyPackageChanged/Removed`.

### Marketplace (`marketplace` module)
`MarketplaceRepository` interface, keyed by a `RepositoryDomain` (base URL + access + local state):
- `fetchRepoMetadata(domain)` / `fetchExtensions(domain)` — read the plain `repo.json` and
  `index.min.json` (see [Repository layout](#repository-layout))
- `validateRepository(domain, credential)` — reads both files before a repository is added
- `downloadApk(domain, info)` — plain download of `apk/<apkName>` to a cache file, then the
  system installer
- `getInstallState(info)` — compares the installed versionCode with the index versionCode;
  Android's installer itself rejects signature-mismatched updates

Public HTTPS repositories are read directly; private GitHub repositories are read through the
GitHub Contents API with a PAT or the signed-in GitHub account. Responses are bounded and
redirects are refused. The official repository base URL is `BuildConfig.OFFICIAL_REPOSITORY_BASE_URL`
(`newshubRepositoryBaseUrl`; the dev init script points it at the `dev` branch).

### RepoRepository (`app`)
Persists repositories in DataStore (`repo_settings`, key `repository_trust_domains_v1`; older
entries with removed trust fields still decode). Interface: `getRepositoryDomains()`,
`addRepositoryDomain`, `setRepositoryDomainState` (ACTIVE / SUSPENDED / REVOKED, user-controlled),
`addRepoUrl`, `removeRepoUrl`.

---

## Extension APK Service Contract

| Key | Value |
|-----|-------|
| `newshub.extension.protocol` | `3` |
| `newshub.extension.source_id` | Stable Source ID |
| `newshub.extension.source_name` | Display name |
| `newshub.extension.source_lang` | Language tag |
| `newshub.extension.source_base_url` | HTTPS base URL |

Every Source is one exported Service with `android:isolatedProcess="true"`, a
unique private process, and the Host-defined signature bind permission. APKs
declare no permissions.
See [`docs/extension-bundles.md`](docs/extension-bundles.md) for the complete
manifest, broker, and marketplace contract.

---

## Repository layout

```text
repo.json          {name, iconUrl, description, baseUrl, website, ...}
index.min.json     [{pkg, name, versionCode, versionName, lang, apkName, iconName, sources: [...]}]
apk/<apkName>
icon/<iconName>
```

---

## DI Wiring (Hilt)

| Module              | Provides                                                                                       |
|---------------------|------------------------------------------------------------------------------------------------|
| `ExtensionModule`   | `ExtensionLoader`                                                                              |
| `MarketplaceModule` | `Gson`, `MarketplaceRepository`                                                                |
| `DataModule`        | Collection/history/saved repositories, `SourceIdentityRepository`, Room DB (version 10) |
| `AppModule`         | `authDataStore`, `@Named("repoDataStore")`, `ImageLoader`, `ApplicationScope`                  |
| `RepoModule`        | `RepoRepository`                                                                               |
| `NetworkModule`     | Host-only broker `OkHttpClient`; never passed to extension code                                |

---

## UI Screens & Navigation

Navigation lives in `AppScreen.kt` + `AppNavigation.kt`. Bottom nav routes:

| Route | Screen | ViewModel |
|-------|--------|-----------|
| `collections` | CollectionTimelineScreen | CollectionTimelineViewModel |
| `boards` | BoardsScreen | BoardsViewModel |
| `marketplace` | Extension marketplace | — |
| `manage_repos` | Repository management | — |
| `settings` (nested graph) | SettingsScreen | — |

`settings` nested graph (startDestination: `settings_home`):

| Route | Screen | ViewModel |
|-------|--------|-----------|
| `settings_home` | SettingsScreen | — |
| `reading_preferences` | Reading preferences | — |
| `reading_history` | ReadingHistoryScreen | ReadingHistoryViewModel |
| `saved_posts` | SavedPostsScreen | SavedPostsViewModel |
| `saved_post_detail` | SavedPostDetailScreen | SavedPostDetailViewModel |
| `ai_settings` | AiSettingsScreen | AiSettingsViewModel |

Sub-screens (pushed on stack):
- `BoardPickerScreen` — paged, cross-source board search grouped by source, with source-owned
  categories, source filter chips, selected/popular landing content, and recent-result fallback
- `ThreadDetailScreen` — renders posts, comments, images; records reading history on load; supports save/unsave post (screenshots); per-thread novel reader (`NovelReader`) that reorders the original poster's long posts into chapters
- `AuthWebViewScreen` — WebView login for sources that require auth
- `CreateCollectionScreen`, `EditCollectionScreen`

`ThreadSummaryCard` — extracted to `ui/component/`, shared by `CollectionTimelineScreen`, `ReadingHistoryScreen`, and `SavedPostsScreen`.

---

## External Repos

| Repo | Purpose |
|------|---------|
| `komicaviewer/extensions-source` | Source code for third-party extensions (modelled after keiyoushi, **flat `src/<name>/`**, no language subdirs) |
| `komicaviewer/extensions` | Published `repo.json`, `index.min.json`, `apk/`, and `icon/` read by Marketplace |

Neither repository uses GitHub Actions. Publishing runs on GCP Cloud Build; the extension
release procedure is documented in the `komicaviewer/extensions-source` README.

---

## data Module — Room DB Schema

`CollectionDatabase` version 11. Identity-bearing tables use canonical
`sourceKey`, never a naked Source ID:

| Table | Entity | Purpose |
|-------|--------|---------|
| `collections` | `CollectionEntity` | User-created named collections |
| `source_identities` | `SourceIdentityEntity` | Package + oldest signing certificate + local Source ID |
| `board_subscriptions` | `BoardSubscriptionEntity` | Boards subscribed per collection and Source identity |
| `reading_history` | `ReadingHistoryEntity` | Thread read history keyed by Source identity + thread |
| `saved_posts` | `SavedPostEntity` | Bookmarked threads with contained opaque asset references |
| `post_read_states` | `PostReadEntity` | Posts that entered the read viewport, keyed by Source identity + thread + post |
| `thread_novel_modes` | `ThreadNovelModeEntity` | Threads the user switched to the novel reader, keyed by Source identity + thread |
| `ai_translations` | `AiTranslationEntity` | Cached translations keyed by Source identity + text hash + language |
| `ai_summaries` | `AiSummaryEntity` | Cached thread summaries |
| `ai_thread_translations` | `AiThreadTranslationEntity` | Per-thread translation switch |

AI calls go through `app/.../ai/` (`AiClient`, `Translator`, `Summarizer`) to the OpenAI-compatible service the user configures.

`ReadingHistoryEntity` and `SavedPostEntity` both mirror `ThreadSummary` fields. `previewContent` stored as JSON via `ParagraphListConverter` (Gson). Both expose `toThreadSummary()` for direct use with `ThreadSummaryCard`.

`CollectionRepositoryImpl` implements every repository interface (`CollectionRepository`, `ReadingHistoryRepository`, `SavedPostRepository`, `SourceIdentityRepository`, `ThreadNovelModeRepository`).

---

## Release environment guard

Release builds fail when dev environment values are set: a non-production
`newshubRepositoryBaseUrl` or a `newshubExtensionPackageSuffix`.

---

## Coding Conventions

- Language: Kotlin; UI: Jetpack Compose (Material 3)
- DI: Hilt (`@HiltViewModel`, `@Singleton`, `@AndroidEntryPoint`)
- Async: Kotlin Coroutines + `StateFlow` / `Flow`; no RxJava
- No mock DB in tests — integration tests use real Room in-memory DB
- `@Named` qualifiers used for multiple instances of the same type (DataStore, etc.)
- FileProvider authority: `${applicationId}.provider`
