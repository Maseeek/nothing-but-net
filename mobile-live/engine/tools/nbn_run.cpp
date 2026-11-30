// Runs the engine over a raw planar YUV 4:2:0 file and prints what it decided, as JSON.
//   nbn_run <file.yuv> <width> <height> <fps> <lx> <ly> <rx> <ry> [--repeat N] [--trace] [--ratio R] [--rot D]
// Frames are read into memory first, so timings cover the engine only.
#include <chrono>
#include <algorithm>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <vector>

#include "nbn/engine.h"

int main(int argc, char** argv) {
    if (argc < 9) return 2;
    const int w = std::atoi(argv[2]), h = std::atoi(argv[3]);
    const double fps = std::atof(argv[4]);
    nbn::Config cfg;
    cfg.rimLeft = {std::strtof(argv[5], nullptr), std::strtof(argv[6], nullptr)};
    cfg.rimRight = {std::strtof(argv[7], nullptr), std::strtof(argv[8], nullptr)};
    int repeat = 1, rot = 0;
    bool trace = false;
    for (int i = 9; i < argc; i++) {
        if (!std::strcmp(argv[i], "--repeat")) repeat = std::atoi(argv[++i]);
        else if (!std::strcmp(argv[i], "--ratio")) cfg.ballToRim = std::strtof(argv[++i], nullptr);
        else if (!std::strcmp(argv[i], "--rot")) rot = std::atoi(argv[++i]);
        else if (!std::strcmp(argv[i], "--trace")) trace = true;
    }
    FILE* f = std::fopen(argv[1], "rb");
    if (!f) return 3;
    const size_t frameBytes = static_cast<size_t>(w) * h * 3 / 2;
    std::vector<std::vector<uint8_t>> frames;
    while (true) {
        std::vector<uint8_t> buf(frameBytes);
        if (std::fread(buf.data(), 1, frameBytes, f) != frameBytes) break;
        frames.push_back(std::move(buf));
    }
    std::fclose(f);

    std::vector<double> us;
    std::vector<nbn::Shot> shots;
    int cells = 0;
    for (int rep = 0; rep < repeat; rep++) {
        nbn::Engine e(cfg);
        for (size_t i = 0; i < frames.size(); i++) {
            nbn::FrameView v;
            v.y = frames[i].data();
            v.width = w;
            v.height = h;
            v.rowStride = w;
            v.rotation = rot;
            v.tNs = static_cast<int64_t>((i + 1) * 1e9 / fps);
            const auto a = std::chrono::steady_clock::now();
            const nbn::Output& o = e.step(v);
            const auto b = std::chrono::steady_clock::now();
            us.push_back(std::chrono::duration<double, std::micro>(b - a).count());
            if (trace && rep == 0) {
                std::fprintf(stderr, "%3zu phase %d vis %d ball %7.1f %7.1f r %.1f ev %d scene %d arc %d\n", i,
                             static_cast<int>(o.phase), o.ballVisible, o.ball.x, o.ball.y, o.ballRadius,
                             static_cast<int>(o.event), o.sceneChanged, o.hasArc);
            }
        }
        shots = e.shots();
        cells = e.gridCells();
    }
    double sum = 0;
    for (double d : us) sum += d;
    const double mean = us.empty() ? 0 : sum / us.size();
    std::sort(us.begin(), us.end());
    std::printf("{\"frames\":%zu,\"cells\":%d,\"mean_us\":%.3f,\"p50_us\":%.3f,\"p99_us\":%.3f,\"max_us\":%.3f,\"shots\":[",
                frames.size(), cells, mean, us[us.size() / 2], us[us.size() * 99 / 100], us.back());
    for (size_t i = 0; i < shots.size(); i++) {
        const auto& s = shots[i];
        std::printf("%s{\"made\":%d,\"u\":%.3f,\"entry\":%.1f,\"release\":%.1f,\"net\":%.3f,\"conf\":%.2f,\"latency_ms\":%.0f}",
                    i ? "," : "", s.made, s.crossU, s.entryDeg, s.releaseDeg, s.netMotion, s.confidence,
                    (s.decidedNs - s.tNs) / 1e6);
    }
    std::printf("]}\n");
}
