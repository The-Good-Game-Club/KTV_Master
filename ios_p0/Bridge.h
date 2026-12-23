#ifndef KTV_P0_BRIDGE_H
#define KTV_P0_BRIDGE_H

#ifdef __cplusplus
extern "C" {
#endif

// Runs demucs.cpp inference on interleaved stereo float samples (44.1 kHz).
// Returns 0 on success; writes a human-readable summary into outBuf.
int ktv_p0_demucs(const char *modelPath, const float *interleavedStereo,
                  int frames, char *outBuf, int outLen);

#ifdef __cplusplus
}
#endif

#endif
