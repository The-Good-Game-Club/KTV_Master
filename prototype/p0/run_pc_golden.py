# -*- coding: utf-8 -*-
"""Run the existing PC pipeline offline (no download) on a local source file.

Produces the golden reference (stable-ts alignment) for a benchmark song.
"""
import sys, os, json, shutil, subprocess
from pathlib import Path
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
sys.path.insert(0, r'C:\Users\user\AppData\Local\Packages\PythonSoftwareFoundation.Python.3.13_qbz5n2kfra8p0\LocalCache\local-packages\Python313\site-packages')
os.chdir(r'C:\Users\user\Desktop\KTV_Master_v2')
sys.path.insert(0, r'C:\Users\user\Desktop\KTV_Master_v2')
import KTV

name = sys.argv[1]
lyrics_file = os.path.abspath(sys.argv[2])

base = Path(r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0\songs") / name
src = base / "source.mp4"
work = base / "work"
work.mkdir(parents=True, exist_ok=True)

lyrics = open(lyrics_file, encoding="utf-8").read()

# 1. extract audio wav 44.1k stereo
wav = work / "audio.wav"
subprocess.run(["ffmpeg", "-y", "-v", "error", "-i", str(src), "-vn", "-acodec", "pcm_s16le",
                "-ar", "44100", "-ac", "2", str(wav)], check=True)
print("wav ok", wav.stat().st_size, flush=True)

# 2. demucs
accomp, vocals = KTV.separate_audio(wav, work)
print("separated:", vocals.name, accomp.name, flush=True)

# 3. stable-ts align (golden)
ass = KTV.generate_karaoke(vocals, work, lyrics_text=lyrics, model_name="turbo")
print("golden written:", ass, flush=True)
print("SUMMARY:", work / "karaoke_summary.txt")
