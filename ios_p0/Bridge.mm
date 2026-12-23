#import <Foundation/Foundation.h>
#import <mach/mach.h>
#include <cstdio>
#include <cstring>
#include <string>
#include <chrono>
#include <Eigen/Core>
#include "model.hpp"
#include "tensor.hpp"
#include "Bridge.h"

static double ktv_rss_mb(void) {
    struct mach_task_basic_info info;
    mach_msg_type_number_t count = MACH_TASK_BASIC_INFO_COUNT;
    if (task_info(mach_task_self(), MACH_TASK_BASIC_INFO, (task_info_t)&info, &count) == KERN_SUCCESS) {
        return (double)info.resident_size / 1048576.0;
    }
    return -1.0;
}

extern "C" int ktv_p0_demucs(const char *modelPath, const float *stereo,
                             int frames, char *outBuf, int outLen) {
    try {
        auto t0 = std::chrono::steady_clock::now();
        Eigen::MatrixXf audio(2, frames);
        for (int i = 0; i < frames; i++) {
            audio(0, i) = stereo[2 * i];
            audio(1, i) = stereo[2 * i + 1];
        }
        double rss0 = ktv_rss_mb();
        demucscpp::demucs_model model{};
        bool ok = demucscpp::load_demucs_model(std::string(modelPath), &model);
        if (!ok) {
            snprintf(outBuf, outLen, "load_demucs_model failed rss=%.0fMB", ktv_rss_mb());
            return 2;
        }
        int ns = model.is_4sources ? 4 : 6;
        float lastP = 0.f;
        std::string lastMsg;
        auto cb = [&](float p, const std::string &m) { lastP = p; lastMsg = m; };
        Eigen::Tensor3dXf out = demucscpp::demucs_inference(model, audio, cb);
        auto t1 = std::chrono::steady_clock::now();
        double ms = std::chrono::duration<double, std::milli>(t1 - t0).count();
        double sum = 0.0;
        if (out.dimension(0) > 3) {
            for (int c = 0; c < 2; c++)
                for (int i = 0; i < frames; i += 97) sum += out(3, c, i);
        }
        snprintf(outBuf, outLen,
                 "OK ms=%.0f rss_before=%.0fMB rss_after=%.0fMB sources=%d frames=%d vocals_sum=%.4f progress=%.2f %s",
                 ms, rss0, ktv_rss_mb(), ns, frames, sum, lastP, lastMsg.c_str());
        return 0;
    } catch (const std::exception &e) {
        snprintf(outBuf, outLen, "EXC %s", e.what());
        return 3;
    } catch (...) {
        snprintf(outBuf, outLen, "EXC unknown");
        return 4;
    }
}
