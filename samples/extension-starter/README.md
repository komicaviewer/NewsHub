# NewsHub extension starter

This project is a copyable Android extension with one isolated Source service. The full tutorial is [`docs/third-party-extension.md`](../../docs/third-party-extension.md).

The starter pins `extension-api` to the reviewed JitPack commit in `gradle.properties`, and its manifest declares the protocol version of that commit. Run its tests and build the APK:

```bash
../../gradlew -p . :extension:testDebugUnitTest :extension:assembleDebug
```

To test an unpublished local API change, build `:extension-api:assembleDebug` in NewsHub and set `newshubDir` to that checkout. The local AAR overrides JitPack. Change every example identity before publishing.

| File | Shows |
|------|-------|
| `ExampleSource.kt` | Board search and opaque page tokens, thread summaries, thread content |
| `ExampleParser.kt` | Mapping site JSON to `extension-api` models without Android state |
| `BrokerNetworkAdapter.kt` | Sending every request through `SourceRuntime.network` |
| `ExampleExtensionService.kt` | Exposing the Source as an isolated service |
| `ExampleSourceTest.kt` | Testing the Source against a fake Host runtime |

The starter deliberately contains no Android permissions and no direct network client. `api.example.com` is fictional, so NewsHub shows a connection error for this Source until you point `ExampleApi` at a real site.
