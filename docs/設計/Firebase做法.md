# 正式的朋友伺服器：Firebase 做法

更新：2026-12-30 23:30。專案由使用者在 12/30 建好（新加坡、Spark、只開匿名登入）。規則和 App 都已經對真的 Firebase 試過（模擬器，匿名帳號、假資料、測完刪除），結果在測試紀錄 S-002、S-003、U-021。**真的手機還沒試。**

## 為什麼用 Realtime Database
使用者的條件：不綁信用卡、不用付費服務。以下是官方頁面寫的（2026-12-30 查）：

| | Spark 免費額度 | 對 OnTime |
|---|---|---|
| Realtime Database | 同時連線 100、存 1 GB、每月下載 10 GB；一格文字最多 10 MB | 放得下 2 MB 的錄音，錄音不用另外找地方放 |
| Firestore | 每天 5 萬次讀、2 萬次寫；一份文件最多 1 MB | 錄音放不下 |
| Cloud Functions、Cloud Storage | 要 Blaze（綁信用卡） | 不用 |
| 匿名登入 | 每個 IP 每小時最多新增 100 個帳號 | 不收電話和信箱 |

來源：[定價](https://firebase.google.com/pricing)、[Realtime Database 限制](https://firebase.google.com/docs/database/usage/limits)、[登入限制](https://firebase.google.com/docs/auth/limits)。

用一般的 HTTPS（REST）連線，不加新的程式庫，以後 iOS 也能用同一份資料。放在 App 裡的只有「網頁 API 金鑰」和資料庫網址：這把金鑰只用來認專案，擋人靠下面的規則；伺服器金鑰（服務帳戶）不放進 App，也不放 GitHub。

## 最大的不同：伺服器不會算
測試用的 `relay/relay.py` 會自己收單、記得誰抽中、算貪睡幾次。Firebase 免費方案只會放資料、看權限。所以改成：

- **被叫的人自己的手機是帳本**（`remote/CloudBook.kt`，純 Kotlin，沒有網路）。規則和 `relay.py` 一樣，改的時候兩邊要一起改。
- 手機算好以後，替每位朋友各放一份「他看得到的」。朋友只讀得到自己那一份，看不到別人的內容。
- 對 App 其他地方來說什麼都沒變：`Remote.call` 底下換成 `remote/Cloud.kt`，同樣的路徑、同樣的回答。

這樣也比較穩：時間、抽籤、響鈴本來就都在自己的手機裡，伺服器壞了鬧鐘照樣響。

## 資料怎麼放
```
codes/{配對碼}                 owner, name, made              10 分鐘內有效，用過就刪
box/{我}/links/{朋友}          name, allow, block, code       我對這位朋友的決定
box/{我}/view/{朋友}           allow, tz, target, last,       這位朋友給我看的（他寫、我讀）：
                               pack, used, stats              幾點起床、收單了沒、結果、我的那一包收到沒
box/{我}/packs/{朋友}          ver, nick, remind              有一包驚喜在等我（只有一行，內容在 big）
box/{我}/notes/{朋友}/n0～n9   nick, text, sticker, voice,    留言，一位朋友最多 10 則
                               at, wake
big/{我}/{朋友}/pack           驚喜包的內容，含錄音           我收下就刪
big/{我}/{朋友}/n0～n9         語音留言                       我收下就刪
```
平常同步一次只讀 `box/{我}` 這一格，幾 KB；有還沒收的錄音才另外下載。

收下以後照「記號」刪（讀的時候要 `X-Firebase-ETag`，刪的時候帶 `if-match`），他剛好換了一包就不會刪到新的。**帶 `if-match` 的請求網址不能再加 `print=silent` 或 `shallow`**，Firebase 會回 400，整個請求都不算（R-166：「收到了」一直沒送成）。

## 誰能做什麼
寫在 `firebase/database.rules.json`，每一條都有測試（`firebase/test_rules.py`）：

- 沒有寫在規則裡的位置，誰都不能讀、不能寫。沒登入的人什麼都看不到。
- 配對碼：知道那一組的人才讀得到，不能列出全部；時間由伺服器寫，不能假造。只有給碼的人，和用它加成好友的人，才能刪掉它。
- 好友名單只有本人能改。朋友只能用我給的、還沒過期的配對碼把自己加進來一次，而且一開始一定是「還沒同意」。封鎖著的人改不了、也加不回來。他可以自己離開（刪除帳號要用到）；離開後想再加進來，一樣要你剛給的配對碼，而且從「還沒同意」重新開始，叫不到你。這一點規則擋不住也不必擋：匿名帳號重裝 App 就是新的人，真正的關卡是配對碼和你的同意。
- 驚喜包和留言：我同意、雙方都沒封鎖，才放得進來，也才看得到哪幾格留言還沒收走。欄位、型別、長度逐一限制，**沒有任何一格放得下時間，朋友改不了幾點響**。
- 我給朋友看的那一份只有我寫得進去，他也改不了。
- 不管什麼時候，雙方都能刪掉自己的東西。刪除帳號後一個字都不留。

## 做不到、要換做法的
1. **不能即時通知。** 送推播要伺服器金鑰。照舊每 15 分鐘背景同步，另外在睡前、響鈴前 30 分鐘和響鈴前 75 秒各同步一次。手機睡著時也收得到（A-016）。
2. **沒有人幫忙定時清資料。** 起床時間過 7 天的、放了 30 天沒用到的驚喜包，由雙方的手機清。**App 直接移除、沒有先按「中斷連線並刪除」的人，資料會一直留著**，要由專案的主人到主控台手動刪；隱私權政策要照實寫。
3. **不能限制每分鐘幾次。** 改用「一人一包、最多十則」擋住塞滿。免費額度用完，當月停止服務，不會收費；鬧鐘不靠它，照樣會響。

## 設定放在哪裡
主控台下載的 `google-services.json` 放在 `專案/app/`（不進版控、不放 GitHub）。建置時只拿裡面的資料庫網址和網頁 API 金鑰，沒有用 Google 的外掛和程式庫。
沒有這個檔案也能建置，朋友功能會寫「還沒開通」。組員要連同一個專案，就請使用者私下把這個檔案給他。

- 測試版的套件名稱（`com.example.myapplicationproject`）和正式版（`tw.ontimeteam.ontime`）不同，只登記了正式版。用 REST 連線不看套件名稱，兩個都連得上（U-021 試過）。
- **不要在 Google Cloud 主控台幫這把金鑰加「Android 應用程式」限制**：REST 連線不會附上套件名稱和簽章，加了兩個版本都會連不上。
- **不要把 Authentication 升級成「Identity Platform」，也不要打開它的「自動清除匿名帳號」（automatic clean-up）**：App 裡每個人的帳號都是匿名的，打開以後，超過 30 天的會被 Google 刪掉，那個人的好友就都不見了，要重新配對。這個選項要自己打開才有。出處：[Firebase 官方說明](https://firebase.google.com/docs/auth/android/anonymous-auth)（2026-12-31 讀的）。
- 跑手機端測試時會當作沒有這個檔案，不會在真的資料庫留下東西。要對真的跑，建置時加 `-PontimeReal`、測試時加 `-e server real`。

## 怎麼測
```
cd firebase
python -m unittest test_rules                 規則，對假伺服器
python fake_rtdb.py --port 8789               給手機測試用的假伺服器（要 adb reverse tcp:8789 tcp:8789）
RTDB=http://127.0.0.1:9000 python -m unittest test_rules     同一份測試，對 Google 官方的本機測試程式（4.11.2，要另外下載）
python test_real.py                           對真的專案試一輪，約一分鐘。匿名帳號和假資料，結束時都會刪掉
python test_real.py --slow                    另外等 10 分鐘，看配對碼會不會過期
```
手機上的 `FriendRoundTripDeviceTest` 兩種伺服器都能跑，加 `-e server firebase+http://127.0.0.1:8789` 就是這一種。

假伺服器只是照著寫的，可能比真的寬鬆。改了連線的程式（`Cloud.kt`），除了假伺服器，也要對真的跑一次 `FriendRoundTripDeviceTest`（`-PontimeReal`、`-e server real`）。伺服器說不行時，手機的紀錄會有一行 `OnTime: 朋友伺服器 400：…`，用 `tools/phone` 的「抓紀錄」看得到。

`CloudDeviceTest` 測只有 Firebase 才會遇到的事：通行證過期、伺服器停擺、免費用量用完、過期的資料、沒有網路時中斷連線。

## 重裝 App、換手機會怎樣
身分（匿名代號和通行證）只存在這支手機的 App 裡，不備份、換機也不帶走：複製成兩份的話，兩支手機會搶同一包驚喜。
- 直接更新 App：都在。
- 很久沒打開 App：都在。Google 的說明寫，通行證只有在帳號被刪除、被停用，或換了密碼、信箱時才會失效（[Manage User Sessions](https://firebase.google.com/docs/auth/admin/manage-sessions)，2026-12-31 讀的）；匿名帳號沒有密碼和信箱。
- 移除再裝、清除資料、換手機：好友和手機裡的資料都沒有了，要重新配對。伺服器上舊的那一份沒有人能再打開，朋友的名單上會同時有舊的和新的。放給舊的驚喜包會「成功」，但沒有人收得到。
- 先按「中斷連線並刪除伺服器上的資料」再移除，就不會留下舊的。
- 以後要帶著走：Google 登入（要多收信箱、多一種登入）或轉移碼。都是新功能，要使用者同意。

## 還沒做
1. 規則第 2 版要由使用者重貼，貼好再跑一次 `test_real.py`。
2. 真的手機連真的專案：手機 ↔ 模擬器兩個方向，再跟組員借一支。
3. 量前景和背景要多久才同步到，寫進測試紀錄。
