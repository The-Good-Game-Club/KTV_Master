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
