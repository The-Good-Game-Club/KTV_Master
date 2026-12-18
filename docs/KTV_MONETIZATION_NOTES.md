# KTV Android 商業模式筆記（2026-12-18）— 未實作

狀態：**只記錄，未實作**（LU 2026-12-18 決定：先上 Play closed testing，廣告／訂閱留 v1.1）。

## 已討論選項
| 選項 | 評價 |
|---|---|
| A. 5 首免費 → 月費訂閱解鎖（Play Billing，無廣告） | 阻力最低、最簡單、無第三方 SDK；本地計數可被重裝重置，要真防繞過需帳號/server |
| B. 免費額度後：每首睇一次 Rewarded 廣告解鎖（opt-in，15–30 s） | 零金錢阻力；需要 AdMob SDK、要連網；rewarded CPM 通常高過 banner |
| C. Progress 畫面 Banner（等 5–15 分鐘期間長期曝光） | 曝險最長：AdMob banner 預設 60 s refresh → 每個 job 可出 5–15 個 impression；非侵入 |
| D. Sidebar 廣告 | 否決：工具 app 低頻、收入微、破壞黑底 karaoke 畫面 |

## 廣告位置紀律（若做）
- 只可 app 內前景（唔用通知／背景出廣告）
- 唔可以 <30 s 人工刷新、唔可以誘導點擊
- Result／完成畫面唔放 interstitial（誤點風險）
- Rewarded 必須 opt-in、寫明獎勵（解鎖此歌）

## Play 合規（若加 AdMob）
- `AD_ID` permission（SDK 自帶）→ Data safety 更新（advertising ID／device info）
- EU：UMP consent form
- Privacy Policy 更新廣告揭露；內容評級問卷更新
- 維持非兒童 target audience

## eCPM / 地區（LU 提問）
- eCPM 由 **impression 用戶所在地** 決定（唔係 developer 地區）：HK／TW／SEA 的 advertiser demand 低過 US／UK／AU；差距常見 2–4× 級（[信心度: 60%]，只係經驗區間，非合約數據）
- Play 開發者國家／付款資料唔影響 eCPM；**用 VPN／假地區刷 impression = invalid traffic，AdMob 會封號** → 唔做
- 想高 eCPM = 擴英語市場（英文 UI、英文歌詞）或靠規模；唔係改地區
- 提醒：細 app＋HK 流量收入會偏低，只當補貼

## 待辦（如日後做）
1. LU：AdMob 帳號 → App `com.ggcktv.app` → App ID + Rewarded unit + Banner unit（公開識別碼，可貼）
2. Code：SharedPreferences 免費計數（5 次）＋ Rewarded gate ＋ Progress Banner；versionCode+1
3. 更新 Data safety / privacy / 評級；出 upload-key AAB
