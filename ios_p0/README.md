# KTV iOS P0 spike (2026-12-23)

Goal: feasibility only (Gate for an iOS FRS). Must prove on a real iPhone (iOS 26) before FRS:

1. demucs.cpp builds for iOS arm64 (static lib) and runs a 15.6 s clip in-app without jetsam
   (Android 1-thread peak RSS ~2.2 GB → iOS memory limit is the #1 kill risk).
2. Qwen3-ForcedAligner ONNX q8 + Silero VAD run via onnxruntime iOS (xcframework).
3. Signalsmith Stretch pitch-shift C++ builds for iOS.
4. Video encode / ASS subtitle burn path decision: FFmpegKitNext iOS xcframework (if buildable) vs AVFoundation + CoreGraphics rewrite.
5. Signing path: GitHub Actions macos-26 unsigned IPA → MacBook (macOS 12.7, SSH lung@100.64.98.4) → Sidelight (free Apple ID, 7-day) → iPhone.

## Steps
- [x] Step 0: workflow `ios_p0.yml` — build demucs.cpp iOS arm64 static lib (patched CMake: drop -march=native, OpenMP optional).
- [ ] Step 1: app harness (xcodegen SwiftUI + ObjC++ bridge) that runs 15.6 s clip in-process, reports ms + memory.
- [ ] Step 2: ORT iOS + Silero/aligner small test.
- [ ] Step 3: unsigned IPA via Actions → Sidelight → iPhone 26 → record results (ms / RSS / jetsam).
- [ ] Verdict → PASS → write iOS FRS; FAIL → stop.

## Result — STOPPED (LU 2026-12-23: 如果唔得就算了)

- toolchain worked: GitHub Actions macos-26 built `libdemucs_ios.a` (arm64, 1.1 MB, run 51385914283) and the SwiftUI harness unsigned IPA (80.5 MB, xcodegen + xcbuild; runs 51387093295, 51394629014, 51411167240 success).
- device tests: iPhone 12 (iPhone13,2, 3.6 GB RAM) died ~14-16 s in; iPad died ~22 s in; v2 log: `progress=0.31 (Time: decoder 2) rss=266MB` then log stops. v3 (avail_memory + 1% log + signal handlers) log not captured.
- exact cause UNCONFIRMED (no v3 last-log screenshot): most likely jetsam at the next large allocation (Android 1-thread demucs peak 2.2-2.3 GB RSS vs ~4 GB devices).
- DECISION: iOS P0 stopped; no iOS FRS. Harness/workflow kept for reference only; no further iOS work unless LU reopens.
