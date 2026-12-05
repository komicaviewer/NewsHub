# NewsHub Agent Instructions

## 任務分支
- 任務分支要從 dev 出發，最後合併回 dev 再發 PR
- dev 發 PR 或是合併到 main 時，除了 temp/ 的分支之外，應該檢查有沒有遺漏的分支，詢問使用者是否要一起合併進入 dev 再發 PR 或合併

## 安卓開發環境

- 所有開發變動的建置、安裝、執行與驗證，除非使用者明確要求其他環境，否則一律使用專案既有的 dev App 環境。
- 既有 dev App package 為 `tw.kevinzhang.newshub.debug`；沿用其開發資料及設定。不得因為 Gradle task 名稱含 `Debug`，就假設輸出的 APK 已使用 dev package；必須確認實際 application ID。
- 建置既有 dev App 時使用 `./gradlew.bat -I scripts/dev/dev-app.init.gradle -PAPP_VERSION_NAME=0.0.1-dev :app:assembleDebug`。此組態保留 `.debug` package，官方來源改用 `komicaviewer/extensions` 的 `dev` 分支，extension package 帶 `.debug` 後綴。
- 未經使用者明確要求，不得安裝、更新或操作正式 App，也不得自行建立另一個 package 代替既有 dev App 進行交付或驗收。
- 覆蓋安裝前必須確認 APK 與目標 dev App 的 package 及實際簽章相符。預設使用使用者指定的 `~/.android/debug.keystore`；遵守全域規則的憑證指紋檢查。簽章不符時立即停止覆蓋，不得擅自卸載、清除資料、換 package 或更換金鑰來繞過檢查。
- 只有使用者明確指定其他環境時，才可在其授權範圍內例外執行；不得由「開始實作」、「驗證」或「直到完成」等一般授權推定可使用正式環境。

## adb pixel 7
- 經常發生搶用 pixel7 測試，造成互相覆蓋的情況。因此部署前應該確認 claude code 中是否有其他對話正在用 pixel 7 ，競合時以測試影響範圍小的任務為優先測試，兩個對話應互相協調。
