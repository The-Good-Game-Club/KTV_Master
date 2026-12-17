// Pitch shift (semitone) for a PCM16 WAV file via Signalsmith Stretch (MIT).
#include <jni.h>
#include <cstdio>
#include <cstdint>
#include <cstring>
#include <vector>
#include <string>
#include "signalsmith-stretch/signalsmith-stretch.h"

using Stretch = signalsmith::stretch::SignalsmithStretch<float>;

static uint32_t rd32(const unsigned char *p) { return p[0] | (p[1] << 8) | (p[2] << 16) | ((uint32_t) p[3] << 24); }
static uint16_t rd16(const unsigned char *p) { return (uint16_t)(p[0] | (p[1] << 8)); }
static void wr32(unsigned char *p, uint32_t v) { p[0]=v&255; p[1]=(v>>8)&255; p[2]=(v>>16)&255; p[3]=(v>>24)&255; }
static void wr16(unsigned char *p, uint16_t v) { p[0]=v&255; p[1]=(v>>8)&255; }

struct WavData { int channels=0, sr=0; size_t frames=0; std::vector<std::vector<float>> ch; };

static bool readWav(const char *path, WavData &w) {
    FILE *f = fopen(path, "rb");
    if (!f) return false;
    fseek(f, 0, SEEK_END); long sz = ftell(f); fseek(f, 0, SEEK_SET);
    if (sz < 44) { fclose(f); return false; }
    std::vector<unsigned char> b((size_t)sz);
    if (fread(b.data(), 1, (size_t)sz, f) != (size_t)sz) { fclose(f); return false; }
    fclose(f);
    if (memcmp(b.data(), "RIFF", 4) || memcmp(b.data() + 8, "WAVE", 4)) return false;
    int fmt = 0, bits = 0, ch = 0, sr = 0;
    size_t dataOff = 0, dataLen = 0;
    size_t p = 12;
    while (p + 8 <= b.size()) {
        uint32_t ln = rd32(b.data() + p + 4);
        if (!memcmp(b.data() + p, "fmt ", 4) && ln >= 16) {
            fmt = rd16(b.data() + p + 8);
            ch = rd16(b.data() + p + 10);
            sr = (int) rd32(b.data() + p + 12);
            bits = rd16(b.data() + p + 22);
            if (fmt == 0xFFFE && ln >= 40) fmt = rd16(b.data() + p + 8 + 24);
        } else if (!memcmp(b.data() + p, "data", 4)) {
            dataOff = p + 8; dataLen = ln; break;
        }
        p += 8 + ln + (ln & 1);
    }
    if ((fmt != 1 && fmt != 3) || (bits != 16 && bits != 32) || ch < 1 || ch > 2 || !dataOff) return false;
    if (fmt == 1 && bits != 16) return false;
    if (fmt == 3 && bits != 32) return false;
    if (dataOff + dataLen > b.size()) dataLen = b.size() - dataOff;
    int bps = bits / 8;
    w.channels = ch; w.sr = sr; w.frames = dataLen / (bps * ch);
    w.ch.assign(ch, std::vector<float>(w.frames));
    const unsigned char *d = b.data() + dataOff;
    for (size_t i = 0; i < w.frames; i++) {
        for (int c = 0; c < ch; c++) {
            const unsigned char *q = d + bps * (i * ch + c);
            if (fmt == 3) {
                float f; memcpy(&f, q, 4);
                w.ch[c][i] = f;
            } else {
                int16_t v = (int16_t) rd16(q);
                w.ch[c][i] = v / 32768.0f;
            }
        }
    }
    return true;
}

static bool writeWav(const char *path, const WavData &w) {
    uint32_t dataLen = (uint32_t)(w.frames * w.channels * 2);
    unsigned char h[44];
    memcpy(h, "RIFF", 4); wr32(h + 4, 36 + dataLen); memcpy(h + 8, "WAVEfmt ", 8);
    wr32(h + 16, 16); wr16(h + 20, 1); wr16(h + 22, (uint16_t) w.channels);
    wr32(h + 24, (uint32_t) w.sr); wr32(h + 28, (uint32_t)(w.sr * w.channels * 2));
    wr16(h + 32, (uint16_t)(w.channels * 2)); wr16(h + 34, 16);
    memcpy(h + 36, "data", 4); wr32(h + 40, dataLen);
    FILE *f = fopen(path, "wb");
    if (!f) return false;
    fwrite(h, 1, 44, f);
    for (size_t i = 0; i < w.frames; i++) {
        for (int c = 0; c < w.channels; c++) {
            float v = w.ch[c][i];
            if (v > 1.0f) v = 1.0f;
            if (v < -1.0f) v = -1.0f;
            int s = (int) (v * 32767.0f);
            unsigned char b2[2]; wr16(b2, (uint16_t)(int16_t) s);
            fwrite(b2, 1, 2, f);
        }
    }
    fclose(f);
    return true;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_ktv_app_PitchShift_shift(JNIEnv *env, jclass, jstring inPath, jstring outPath, jfloat semitones) {
    const char *ip = env->GetStringUTFChars(inPath, nullptr);
    const char *op = env->GetStringUTFChars(outPath, nullptr);
    std::string sin(ip), sout(op);
    env->ReleaseStringUTFChars(inPath, ip);
    env->ReleaseStringUTFChars(outPath, op);

    WavData w;
    if (!readWav(sin.c_str(), w)) return -1;
    int ch = w.channels, sr = w.sr, len = (int) w.frames;
    if (len <= 0) return -3;

    WavData o;
    o.channels = ch; o.sr = sr; o.frames = w.frames;
    o.ch.assign(ch, std::vector<float>(w.frames));

    Stretch st;
    st.presetDefault(ch, sr);
    st.setTransposeSemitones(semitones, 8000.0f / sr);

    std::vector<float *> ip2(ch), op2(ch);
    for (int c = 0; c < ch; c++) { ip2[c] = w.ch[c].data(); op2[c] = o.ch[c].data(); }

    bool ok = st.exact(ip2.data(), len, op2.data(), len);
    if (!ok) return -4;
    if (!writeWav(sout.c_str(), o)) return -2;
    return 0;
}
