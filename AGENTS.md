# NewsHub Agent Instructions

## 任務分支
- 任務分支要開 worktree，路徑為 `~/Projects/NewsHub-worktree/{slug}`；slug 取分支名，`/` 換成 `-`（如 `fix/nav-arg` → `fix-nav-arg`）
- 任務分支從 dev 出發，合併回 dev 時不用發 PR。
- 正式版緊急修正：hotfix/* 從 main 出發，PR 合併回 main，再將 main 直接 merge 進 dev（不另發 PR）
- dev → main 使用 merge commit；main 每次釋出打版本 tag `vX.Y.Z`，versionCode 遞增
- 釋出 APK 建置時以 `-PAPP_VERSION_CODE` 傳入 versionCode（`app/build.gradle` 預設為 1，不寫死於檔案）；值 = `X*10000 + Y*100 + Z`，如 `v0.0.31` → `31`
- dev 發 PR 到 main 前，列出 temp/ 以外未合併的分支及其完成狀態，只詢問已完成且已驗證者是否納入
- dev 發 PR 到 main 時，應檢查 `README.md`、`CONTRIBUTING.md` 是否是最新狀態
- 已合併分支（含遠端）即刪除；釋出點以 tag 保存，不保留 release 分支

## 跨 repo 發版（NewsHub ↔ extensions-source）
- 預設樂觀：沒改 extension-api 時，兩個 repo 各自發版，不互相等待
- 改了 extension-api：
  1. NewsHub 先把 API 變更合併進 dev，extensions-source 再改釘該 commit hash
  2. 開發驗證一律走 dev App + extensions dev 市場
  3. 正式發布：新 extension 如有破壞性變更而造成使用者需要先升級 NewsHub 時，NewsHub 先打 tag 釋出，extensions-source 才合併 main。
- JitPack 只能釘選 dev 或 main 上的 commit；不得釘選任務分支的 commit（分支刪除、squash 後 hash 會消失，建置會壞）

## 安卓開發環境

- 所有開發變動的建置、安裝、執行與驗證，除非使用者明確要求其他環境，否則一律使用專案既有的 dev App 環境。
- 既有 dev App package 為 `tw.kevinzhang.newshub.debug`；沿用其開發資料及設定。不得因為 Gradle task 名稱含 `Debug`，就假設輸出的 APK 已使用 dev package；必須確認實際 application ID。
- 建置既有 dev App 時使用 `./gradlew -I scripts/dev/dev-app.init.gradle -PAPP_VERSION_NAME=0.0.1-dev :app:assembleDebug`（Windows 改用 `gradlew.bat`）。此組態保留 `.debug` package，官方來源改用 `komicaviewer/extensions` 的 `dev` 分支，extension package 帶 `.debug` 後綴。
- 未經使用者明確要求，不得安裝、更新或操作正式 App，也不得自行建立另一個 package 代替既有 dev App 進行交付或驗收。
- 覆蓋安裝前必須確認 APK 與目標 dev App 的 package 及實際簽章相符。預設使用使用者指定的 `~/.android/debug.keystore`；遵守全域規則的憑證指紋檢查。簽章不符時立即停止覆蓋，不得擅自卸載、清除資料、換 package 或更換金鑰來繞過檢查。
- 只有使用者明確指定其他環境時，才可在其授權範圍內例外執行；不得由「開始實作」、「驗證」或「直到完成」等一般授權推定可使用正式環境。

## adb 測試機
- 會改變 App 行為的變更，提交前先在測試機驗證；純建置／文件變更免測
- 使用測試機前取鎖：`~/.newshub-testdevice.lock` 寫入 session id 與時間；有鎖且未逾 30 分鐘就等待，逾時視為失效
- 持鎖期間每次安裝或測試前更新時間；驗證結束立即刪除鎖。只可刪除自己的鎖
- 可樂觀安裝含其他 commit 的版本，但回報驗證結果時須註明 APK 包含哪些額外變更
- 安裝前比對裝置上 App 的 Room 版本；目標 APK 版本較低時停止，回報使用者處理，不得自行清資料
  - 裝置版本：`adb exec-out "run-as tw.kevinzhang.newshub.debug dd if=databases/collection.db bs=1 skip=60 count=4 2>/dev/null" | xxd -p`（SQLite `user_version`，16 進位）
  - 目標版本：`data/src/main/java/tw/kevinzhang/data/domain/CollectionDatabase.kt` 的 `version`
