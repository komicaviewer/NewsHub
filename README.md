# NewsHub

一個整合多個討論板的 Android 閱讀器，讓你在同一個地方瀏覽巴哈姆特、PTT、Komica、Hacker News 等論壇的最新貼文。

<p align="center">
  <img src="docs/assets/screenshots/timeline.webp" width="240" alt="收藏集時間軸">
  <img src="docs/assets/screenshots/thread.webp" width="240" alt="閱讀討論串">
  <img src="docs/assets/screenshots/gallery.webp" width="240" alt="看圖器">
</p>

## 安裝方式

1. 前往 [Releases](../../releases) 頁面
2. 下載最新版本的 `.apk` 檔案
3. 在手機上開啟 `.apk` 並允許安裝未知來源的應用程式

## 使用流程

### 1. 從套件市集安裝論壇來源

NewsHub 本身不綁定任何論壇，每個論壇都是一個擴充套件。到底部的「Boards」分頁，點右上角「Marketplace」，安裝想看的論壇。安裝後，該論壇的看板會出現在 Boards 分頁，可以直接用「+」把看板加進收藏集。

<p align="center">
  <img src="docs/assets/screenshots/marketplace.webp" width="240" alt="套件市集">
  <img src="docs/assets/screenshots/boards.webp" width="240" alt="Boards 分頁">
</p>

### 2. 建立收藏集

收藏集把不同論壇的看板放進同一條時間軸，例如巴哈姆特的遊戲板、Hacker News 和 PTT 的 NBA 板。開啟側邊選單，點「New Collection」，輸入名稱、選個 Emoji，再點右下角挑選看板。挑選看板時可以按論壇、分類篩選，或直接搜尋所有來源的看板。

<p align="center">
  <img src="docs/assets/screenshots/new-collection.webp" width="240" alt="新增收藏集">
  <img src="docs/assets/screenshots/pick-boards.webp" width="240" alt="選擇看板">
  <img src="docs/assets/screenshots/drawer.webp" width="240" alt="側邊選單中的收藏集">
</p>

### 3. 瀏覽時間軸

收藏集的時間軸會合併所有看板的新貼文，上方的標籤可以只看某個論壇。右上角可以在兩種瀏覽方式間切換：

- **高密度掃讀**：標題、摘要與縮圖，一次看更多貼文
- **媒體優先瀏覽**：放大圖片與影音預覽

<p align="center">
  <img src="docs/assets/screenshots/timeline.webp" width="240" alt="高密度掃讀">
  <img src="docs/assets/screenshots/timeline-media.webp" width="240" alt="媒體優先瀏覽">
</p>

### 4. 閱讀討論串

點進貼文即可閱讀全文與回覆。

- 點擊引用（例如 `>>12345678`）會跳出預覽，也能跳到原文
- 每則回覆會標示「被 N 則引用」，方便追蹤討論脈絡
- 點擊圖片開啟看圖器，可左右滑動，或從下方縮圖列快速切換
- 右上角可以收藏貼文，或在瀏覽器開啟原文

<p align="center">
  <img src="docs/assets/screenshots/replies.webp" width="240" alt="回覆列表">
  <img src="docs/assets/screenshots/quote-preview.webp" width="240" alt="引用預覽">
  <img src="docs/assets/screenshots/gallery.webp" width="240" alt="看圖器">
</p>

### 5. 調整閱讀體驗

在「設定 → 閱讀體驗」可以調整時間軸預設樣式、回覆排列方式（依時間序或 FB 留言風格分層），以及貼文何時算已讀。設定頁也能查看閱讀紀錄與收藏的貼文。

<p align="center">
  <img src="docs/assets/screenshots/reading-settings.webp" width="240" alt="閱讀體驗設定">
</p>

### 6. AI 翻譯與總結

在設定頁填入自己的 OpenAI 相容服務（網址、Token、模型）後啟用；未設定時相關功能不會出現。

- 討論串與時間軸可翻成繁體中文，各來源可選取代原文或雙語對照
- 長討論串可一鍵總結

翻譯與總結會把貼文文字送到你填的服務，可能產生費用。

## 支援的論壇

官方套件市集目前提供：

| 套件            | 說明                          |
|---------------|-----------------------------|
| Gamer 巴哈姆特    | 哈啦區看板                       |
| PTT 批踢踢實業坊    | 各看板                         |
| Komica        | Sora、Nagatoyuki、Wtako 等 5 個來源 |
| Komica2       | Twocat、Sora、Zawarudo        |
| Mobile01      | 討論區                         |
| EYNY 伊莉討論區    | 討論區                         |
| X岛            | 匿名討論版                       |
| Hacker News   | Top / New / Best、Ask HN、Show HN |

也可以在 Marketplace 的「管理來源」加入第三方 repository，安裝社群提供的套件。

## 發佈自動化狀態

本專案不使用 GitHub Actions。推送 canonical `vMAJOR.MINOR.PATCH` tag 時，GCP
Cloud Build 的獨立 app-release trigger 會從該 tag 的精確 commit 建置 APK、以既有
production keystore 簽署、驗證版本／SHA-256／signer certificate，最後建立 GitHub
Release。Trigger 與 secrets 直接以 `gcloud` 管理。

Extension 發版是手動步驟，說明在 `komicaviewer/extensions-source`。目前沒有自動健康檢查。

## Roadmap

- 搜尋文章
- 資料備份與還原

## 開發者資訊

<details>
<summary>模組架構</summary>

```mermaid
graph TD
    extension-api[":extension-api"]
    extension-loader[":extension-loader"]
    data[":data"]
    marketplace[":marketplace"]
    app[":app"]

    app --> extension-loader
    app --> data
    app --> marketplace
    app --> extension-api
    extension-loader --> extension-api
    data --> extension-api
    marketplace --> extension-api
```

| 模組                  | 說明                                                               |
|---------------------|------------------------------------------------------------------|
| `:extension-api`    | 公開介面：`Source`、資料模型（`Board`、`ThreadSummary`、`Post`、`Paragraph` 等） |
| `:extension-loader` | 載入 APK 形式的擴充套件，提供 `ExtensionLoader`                              |
| `:data`             | Room 資料庫：收藏集、板塊訂閱、閱讀紀錄、收藏貼文                                      |
| `:marketplace`      | 讀取 repository index、下載 APK、追蹤安裝狀態              |
| `:app`              | UI（Jetpack Compose）、導航、Hilt 依賴注入                                 |

</details>

第三方擴充 APK 可以包含多個 `Source`。每個 `Source` 透過獨立的 isolated service 執行，所有網路請求由 NewsHub Host broker 代為發送。

第三方開發請依任務選擇文件：

- [建立第三方 extension](docs/third-party-extension.md)
- [自架 extension repository](docs/self-host-extension-repository.md)
- [查閱 extension bundle contract](docs/extension-bundles.md)
- [排解 extension 與 repository 問題](docs/extension-troubleshooting.md)

可直接複製的專案位於 [`samples/extension-starter`](samples/extension-starter)。
