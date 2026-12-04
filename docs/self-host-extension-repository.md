---
meta:
  title: "How do I host a NewsHub extension repository?"
  navLabel: "Hosting an Extension Repository"
  category: "Extensions"
  contentType: "How-to"
  contentPlan: "docs/plans/third-party-extension-docs-plan.md"
---

# How do I host a NewsHub extension repository?

This guide publishes release APKs as a static repository that NewsHub can add by URL. Complete the extension tutorial first.

## Lay out the repository

Serve these files under one HTTPS base URL. The server must not redirect repository requests.

```text
repo.json
index.min.json
apk/<apkName>
icon/<iconName>
```

`repo.json` describes the repository:

```json
{
  "name": "Example Extensions",
  "description": "Extensions for Example News",
  "iconUrl": "https://example.com/icon.png",
  "website": "https://example.com"
}
```

`index.min.json` lists every extension. `apkName` and `iconName` are file names inside `apk/` and `icon/`:

```json
[
  {
    "pkg": "com.example.newshub.extension",
    "name": "Example News",
    "versionCode": 1,
    "versionName": "1.0.0",
    "lang": "en",
    "apkName": "example-v1.0.0.apk",
    "iconName": "com.example.newshub.extension.png",
    "sources": [
      { "id": "com.example.news", "name": "Example News", "lang": "en", "baseUrl": "https://api.example.com" }
    ]
  }
]
```

Increase `versionCode` for every release. NewsHub offers an update when the installed `versionCode` is lower than the index value.

## Host on GitHub

A public GitHub repository can serve the files directly. Add its raw base, for example `https://raw.githubusercontent.com/owner/repo/main`; `https://github.com/owner/repo` is read as its `main` branch.

A private GitHub repository is added as a GitHub repository with a fine-grained token that has Contents: read access, or through the signed-in GitHub account. Choose the branch and, if the files are not at the root, the subdirectory.

## Test installation

Add the base URL in NewsHub and test on a disposable emulator:

1. Refresh the repository
2. Install the extension
3. Confirm service binding and runtime descriptor acceptance
4. Load boards, summaries, and a thread
5. Complete login when the Source requires it
6. Publish a higher `versionCode` and verify the update

Sign every update with the same key; Android rejects an update signed by a different key.
