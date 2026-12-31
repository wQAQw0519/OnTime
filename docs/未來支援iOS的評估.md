# 未來支援 iOS 的評估

更新：2026-12-28。目前只做 Android。這一頁只整理「之後如果要做 iOS，需要什麼、會卡在哪裡」，沒有實作，也沒有實測。

## 結論
- 做得到，但要另外寫一套 iOS 畫面，並且需要 Mac 和付費的開發者帳號。這兩項都超出目前「0 元、只有 Windows 電腦」的條件，所以現在不做。
- 現在能先做的準備只有一件：**伺服器的資料格式不要綁死 Android**。這件事已列入設計原則（見最後一節）。

## 需要什麼
| 項目 | 說明 | 來源 |
|---|---|---|
| 開發者帳號 | Apple Developer Program 每年 99 美元。免費帳號只能看文件和用測試版工具，要上架或用進階功能就要付費。 | [Apple Developer Program](https://developer.apple.com/programs/)、[會員內容](https://developer.apple.com/programs/whats-included/) |
| 電腦 | 編譯與上傳 iOS App 要用 Xcode，Xcode 只在 Mac 上執行。 | [Xcode](https://developer.apple.com/xcode/) |
| 鬧鐘能力 | iOS 26 起有 AlarmKit，第三方 App 可以排真正的鬧鐘，並顯示在鎖定畫面和動態島；要先取得使用者授權。更早的版本（iOS 18 以前）沒有這個框架。 | [AlarmKit 文件](https://developer.apple.com/documentation/alarmkit) |
| 推播 | 用 Firebase 傳推播到 iPhone，要先在 Apple 開發者帳號建立 APNs 驗證金鑰並上傳到 Firebase；測試要用實體 iPhone。 | [FCM：Apple 平台入門](https://firebase.google.com/docs/cloud-messaging/ios/get-started) |

## 會卡在哪裡
1. **「解完遊戲才能關鬧鐘」不一定做得到。** AlarmKit 的響鈴畫面由系統提供，官方文件列的是排程、暫停、繼續、取消這些操作。能不能在鬧鐘響著的同時強制使用者先完成 App 裡的遊戲，官方文件沒有寫可以，需要拿實機驗證。這是 OnTime 的核心玩法，驗證前不能承諾 iOS 版功能相同。
2. **新框架還不穩。** Apple 開發者論壇上有開發者回報 AlarmKit 鬧鐘在系統更新後不響、或鎖屏時延遲（[討論一](https://developer.apple.com/forums/thread/809398)、[討論二](https://developer.apple.com/forums/thread/825427)）。這些是使用者回報，不是 Apple 的正式說明，只代表要預留測試時間。
3. **自訂鈴聲、錄音鈴聲、匯入音樂** 在 iOS 的鬧鐘裡能用到什麼程度，要另外查證，這一頁沒有查。
4. **推播一樣受 0 元限制。** 免費方案沒有可以放伺服器金鑰的地方（見 [伺服器與交通資料評估](伺服器與交通資料評估.md)），iOS 版也送不了即時推播。

## 程式能共用多少
- Kotlin Multiplatform 可以讓 Android 和 iOS 共用邏輯（例如起床時間算式、驚喜包規則、資料格式），畫面各自寫；官方也有「把現有 Android App 帶到 iOS」的教學。[Kotlin Multiplatform：讓 Android App 在 iOS 上運作](https://kotlinlang.org/docs/multiplatform/multiplatform-integrate-in-existing-app.html)、[Android 官方：加入共用模組](https://developer.android.com/kotlin/multiplatform/migrate)
- OnTime 現在的畫面是 Android 的 XML 版面，iOS 不能直接用，要重寫。
- 純邏輯（`utils/WakePlan.kt`、`WakeRules`、`TimeCalculator` 等）沒有用到 Android 專屬功能的部分，之後可以搬進共用模組。實際能搬多少要到時候逐檔檢查，這裡不估百分比。

## 現在就遵守的設計原則（為了之後不重做伺服器）
- 伺服器上的資料用一般的文字、數字、時間（UTC 毫秒＋時區名稱），不放 Android 專屬的東西（例如通知頻道、鈴聲檔的裝置路徑、Android 權限狀態）。
- 鈴聲、小遊戲、難度用代號（例如 `rooster`、`math`、`easy`），由各平台自己對應到資源。
- 使用者與好友用伺服器發的代號識別，不用裝置識別碼。
- 「朋友只能決定怎麼叫，不能改時間」這類規則寫在伺服器的資料規則，不只寫在 App 裡，這樣不管哪個平台都繞不過去。
