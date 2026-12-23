#ifndef KTV_P0_BRIDGE_H
#define KTV_P0_BRIDGE_H

#ifdef __cplusplus
extern "C" {
#endif

double ktv_p0_rss_mb(void);
int ktv_p0_demucs(const char *modelPath, const float *interleavedStereo,
                  int frames, const char *logPath, char *outBuf, int outLen);
void ktv_p0_install_signal_log(const char *path);

#ifdef __cplusplus
}
#endif

#endif
