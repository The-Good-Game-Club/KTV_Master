"""Fetch NetEase lyrics for a song id → plain line list (0_0)."""
import urllib.request, urllib.parse, json, re, sys, io

def fetch(song_id: int):
    url = f"https://music.163.com/api/song/lyric?id={song_id}&lv=-1&kv=-1&tv=-1"
    h = {"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64)", "Referer": "https://music.163.com/", "Cookie": "appver=2.0.2"}
    with urllib.request.urlopen(urllib.request.Request(url, headers=h)) as r:
        d = json.loads(r.read().decode())
    return d.get("lrc", {}).get("lyric", ""), d.get("tlyric", {}).get("lyric", "")

def clean(lrc: str):
    out = []
    for line in lrc.split("\n"):
        m = re.match(r"\[(\d+):(\d+)\.\d+\](.*)", line)
        if not m:
            continue
        txt = m.group(3).strip()
        if not txt:
            continue
        out.append(txt)
    return out

if __name__ == "__main__":
    sid = int(sys.argv[1])
    lrc, tlrc = fetch(sid)
    lines = clean(lrc)
    print("LINES:", len(lines))
    for l in lines[:60]:
        print(l)
