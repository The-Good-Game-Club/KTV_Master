# AI Fine-Tune v1 決策（LU 2026-12-19）

1. Provider 只有 OpenAI-compatible API（例：opencode-go）。兩種模式：
   - **官方**：app 內隱藏 API key（開發者提供），**免費 3 次**（本地計數）；key 唔顯示畀用戶。
   - **自備**：用戶自己填 Base URL / Model / API key（Settings），**無限次**、自付。
2. 冇其他 provider（唔加 Gemini 專屬 preset）。
3. 保留現有 Result 儲存／分享可見；另加 acceptance 兩鍵：［完成］（accepted.txt）／［微調］（only then LLM input）。
4. Key 選擇維持喺 NewJob 製作前（原本版本）；AI 唔改 Key。AI 可修正「太快／太慢／錯時間」等 timing 問題。
5. 安全上限採用：max_ops 20、max_single_shift ±15s、max_ripple_shift ±10s、max_line_duration 30s。
6. 即時實作，version **1.1.0**（versionCode 2）；v1.0 舊版已 tag。

注意（技術限制，已告知 LU）：官方 key 嵌入 APK 可被拆出；3 次配額本地計（重裝可 reset），v1 接受。
