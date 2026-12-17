#!/usr/bin/env bash
P0B="C:/Users/user/Desktop/KTV_Master_v2/prototype/p0b"
K=/sdcard/Android/data/com.ktv.p0b/files/ktvtest
OF="$K/pipe/input.mp4=$P0B/pipe_inputs/input.mp4"
OF="$OF,$K/pipe/lyrics.txt=$P0B/pipe_inputs/lyrics.txt"
OF="$OF,$K/pipe/trans.txt=$P0B/pipe_inputs/trans.txt"
OF="$OF,$K/pipe/lang.txt=$P0B/pipe_inputs/lang.txt"
OF="$OF,$K/pipe/threads.txt=$P0B/pipe_inputs/threads.txt"
OF="$OF,$K/pipe/auto.txt=$P0B/pipe_inputs/auto.txt"
OF="$OF,$K/pipe/models/ggml-model-htdemucs-4s-f16.bin=C:/Users/user/Desktop/KTV_Master_v2/prototype/p0/models/ggml-model-htdemucs-4s-f16.bin"
OF="$OF,$K/align/models/audio_encoder_q8.onnx=C:/Users/user/Desktop/KTV_Master_v2/prototype/p0/models/qwen3fa_onnx_q8/audio_encoder_q8.onnx"
OF="$OF,$K/align/models/embed_tokens_q8.onnx=C:/Users/user/Desktop/KTV_Master_v2/prototype/p0/models/qwen3fa_onnx_q8/embed_tokens_q8.onnx"
OF="$OF,$K/align/models/model_q8.onnx=C:/Users/user/Desktop/KTV_Master_v2/prototype/p0/models/qwen3fa_onnx_q8/model_q8.onnx"
OF="$OF,$K/align/tok/bpe_vocab.txt=$P0B/align_inputs/tok/bpe_vocab.txt"
OF="$OF,$K/align/tok/bpe_merges.txt=$P0B/align_inputs/tok/bpe_merges.txt"
OF="$OF,$K/align/tok/korean_dict.txt=$P0B/align_inputs/tok/korean_dict.txt"
OF="$OF,$K/fonts/msjh.ttc=$P0B/align_inputs/fonts/msjh.ttc"
C="C:/Users/user/AppData/Local/Google/Cloud SDK/google-cloud-sdk/bin/gcloud.cmd"
"$C" firebase test android run --type robo --app "$P0B/app-debug.apk" \
  --device model=Frogger,version=36,locale=en,orientation=portrait \
  --timeout 30m --project ktv-p0b-20261216 --other-files "$OF" --async 2>&1 | tail -12
