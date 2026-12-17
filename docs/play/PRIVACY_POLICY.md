# KTV (com.ktv.app) — Privacy Policy

Last updated: 2026-12-17

KTV is an on-device karaoke video tool. **All audio/video processing happens entirely on your device.**
We do not operate any server, and we do not collect, store, transmit or share any personal data.

## What the app processes (on-device only)
- The video you select via Android's system file picker (SAF) is copied into the app's private storage and processed locally.
- Vocal separation (Demucs), lyrics forced alignment (Qwen3-ForcedAligner), subtitle burning (FFmpeg) and pitch shifting (Signalsmith Stretch) run entirely on your phone.
- Results are saved only to your chosen gallery location (`Movies/KTV`) or shared by you through Android's share sheet.
- Job files remain in the app's private storage until you delete the job or uninstall the app.

## Network access
The app requests the INTERNET permission for one optional feature only: the **"搜 LRC" (search lyrics)** button.
When you tap it, your search keywords (song title / artist) are sent to the public lyrics service `lrclib.net`
(API: `https://lrclib.net/api/search?q=...`) to find synced lyrics. No device identifier, account or other
personal data is attached. If you never tap that button, the app makes no network requests.

## Permissions
- INTERNET — only for the optional lyrics search described above.
- POST_NOTIFICATIONS — to show the foreground job progress notification.
- FOREGROUND_SERVICE / FOREGROUND_SERVICE_MEDIA_PROCESSING — to keep a long-running render alive while the screen is off.
- WAKE_LOCK — to prevent the CPU from sleeping during processing.

The app does **not** request storage/media permissions: input uses the system file picker and output uses MediaStore.

## Children's data
The app does not collect any data from anyone, including children.

## Changes
Any change to this policy will be published at this URL.

## Contact
Happy LU — <replace-with-your-contact-email>
