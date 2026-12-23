#import <Foundation/Foundation.h>
#import <mach/mach.h>
#include <cstdio>
#include <cstdarg>
#include <cstring>
#include <string>
#include <chrono>
#include <signal.h>
#include <unistd.h>
#include <fcntl.h>
#include <Eigen/Core>
#include "model.hpp"
#include "tensor.hpp"
#include "Bridge.h"
#ifdef __APPLE__
#include <os/proc.h>
#endif

static FILE *gLog = nullptr;
static double gT0 = 0.0;
static char gSigPath[1024];

static double now_s(void) {
    return std::chrono::duration<double>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

static void L(const char *fmt, ...) {
    if (!gLog) return;
    fprintf(gLog, "t=%.1fs ", now_s() - gT0);
    va_list ap;
    va_start(ap, fmt);
    vfprintf(gLog, fmt, ap);
    va_end(ap);
    fputc('\n', gLog);
    fflush(gLog);
}

double ktv_p0_rss_mb(void) {
    struct mach_task_basic_info info;
    mach_msg_type_number_t count = MACH_TASK_BASIC_INFO_COUNT;
    if (task_info(mach_task_self(), MACH_TASK_BASIC_INFO, (task_info_t)&info, &count) == KERN_SUCCESS) {
        return (double)info.resident_size / 1048576.0;
    }
    return -1.0;
}

static double ktv_p0_avail_mb(void) {
#ifdef __APPLE__
    return (double)os_proc_available_memory() / 1048576.0;
#else
    return -1.0;
#endif
}

static void sig_handler(int sig) {
    if (gSigPath[0]) {
        int fd = open(gSigPath, O_WRONLY | O_CREAT | O_APPEND, 0644);
        if (fd >= 0) {
            char buf[128];
            int n = snprintf(buf, sizeof(buf), "SIGNAL %d (rss=%.0fMB)\n", sig, ktv_p0_rss_mb());
            if (n > 0) { ssize_t w = write(fd, buf, (size_t)n); (void)w; }
            close(fd);
        }
    }
    _exit(128 + sig);
}

extern "C" void ktv_p0_install_signal_log(const char *path) {
    if (path) {
        strncpy(gSigPath, path, sizeof(gSigPath) - 1);
        gSigPath[sizeof(gSigPath) - 1] = 0;
    }
    signal(SIGSEGV, sig_handler);
    signal(SIGABRT, sig_handler);
    signal(SIGBUS, sig_handler);
    signal(SIGILL, sig_handler);
    signal(SIGFPE, sig_handler);
}

extern "C" int ktv_p0_demucs(const char *modelPath, const float *stereo, int frames,
                             const char *logPath, char *outBuf, int outLen) {
    gLog = logPath ? fopen(logPath, "a") : nullptr;
    gT0 = now_s();
    try {
        L("begin frames=%d rss=%.0fMB avail=%.0fMB", frames, ktv_p0_rss_mb(), ktv_p0_avail_mb());
        Eigen::MatrixXf audio(2, frames);
        for (int i = 0; i < frames; i++) {
            audio(0, i) = stereo[2 * i];
            audio(1, i) = stereo[2 * i + 1];
        }
        L("audio_matrix_ready rss=%.0fMB avail=%.0fMB", ktv_p0_rss_mb(), ktv_p0_avail_mb());
        demucscpp::demucs_model model{};
        bool ok = demucscpp::load_demucs_model(std::string(modelPath), &model);
        if (!ok) {
            L("load_demucs_model FAILED rss=%.0fMB avail=%.0fMB", ktv_p0_rss_mb(), ktv_p0_avail_mb());
            snprintf(outBuf, outLen, "load_demucs_model failed rss=%.0fMB", ktv_p0_rss_mb());
            if (gLog) { fclose(gLog); gLog = nullptr; }
            return 2;
        }
        int ns = model.is_4sources ? 4 : 6;
        L("model_loaded sources=%d rss=%.0fMB avail=%.0fMB", ns, ktv_p0_rss_mb(), ktv_p0_avail_mb());
        float lastLogged = -1.f;
        auto cb = [&](float p, const std::string &m) {
            if (p - lastLogged >= 0.01f || p >= 0.999f) {
                lastLogged = p;
                L("progress=%.2f rss=%.0fMB avail=%.0fMB msg=%s", p, ktv_p0_rss_mb(), ktv_p0_avail_mb(), m.c_str());
            }
        };
        Eigen::Tensor3dXf out = demucscpp::demucs_inference(model, audio, cb);
        double ms = (now_s() - gT0) * 1000.0;
        double sum = 0.0;
        if (out.dimension(0) > 3) {
            for (int c = 0; c < 2; c++)
                for (int i = 0; i < frames; i += 97) sum += out(3, c, i);
        }
        L("inference_done ms=%.0f rss=%.0fMB avail=%.0fMB vocals_sum=%.4f", ms, ktv_p0_rss_mb(), ktv_p0_avail_mb(), sum);
        snprintf(outBuf, outLen, "OK ms=%.0f rss=%.0fMB sources=%d frames=%d vocals_sum=%.4f",
                 ms, ktv_p0_rss_mb(), ns, frames, sum);
        if (gLog) { fclose(gLog); gLog = nullptr; }
        return 0;
    } catch (const std::exception &e) {
        L("EXC %s rss=%.0fMB avail=%.0fMB", e.what(), ktv_p0_rss_mb(), ktv_p0_avail_mb());
        snprintf(outBuf, outLen, "EXC %s", e.what());
        if (gLog) { fclose(gLog); gLog = nullptr; }
        return 3;
    } catch (...) {
        L("EXC unknown rss=%.0fMB avail=%.0fMB", ktv_p0_rss_mb(), ktv_p0_avail_mb());
        snprintf(outBuf, outLen, "EXC unknown");
        if (gLog) { fclose(gLog); gLog = nullptr; }
        return 4;
    }
}
