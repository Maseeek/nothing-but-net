#include "nbn/engine.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace nbn {
namespace {

// The ball is always about this many grid cells in radius, whatever the resolution.
constexpr float kCellsPerRadius = 3.0f;

// The watched zone around the rim, in rim widths.
constexpr float kZoneSide = 5.5f;
constexpr float kZoneAbove = 6.0f;
constexpr float kZoneBelow = 2.6f;

// Background model (sigma-delta). Threshold never drops below kMinDiff luma levels.
constexpr uint8_t kMinDiff = 20;
constexpr uint8_t kMaxDev = 70;
constexpr float kSceneChange = 0.30f;

// Net, in rim coordinates.
constexpr float kNetTop = 0.12f, kNetBottom = 0.75f;
constexpr float kExitV = 0.85f;        // below the net
constexpr float kMissV = 0.35f;        // too far below the rim to bounce back up and in
constexpr float kExitSlack = 0.10f;    // how far outside the rim a made ball may come out
constexpr float kMissSlack = 0.15f;
constexpr float kEdge = 0.12f;
constexpr float kSlackSlope = 0.15f;   // a made ball keeps drifting as it falls
constexpr int64_t kAttemptNs = 900'000'000;
constexpr int64_t kQuietNs = 600'000'000;
constexpr int64_t kAnglesNs = 2'500'000'000;
constexpr float kNetMoved = 0.05f;
constexpr int64_t kConfirmNs = 250'000'000;

constexpr float kGravity = 9.81f;
constexpr float kPi = 3.14159265f;

inline float sq(float a) { return a * a; }
inline bool insideRim(float u) { return u > -0.02f && u < 1.02f; }
inline float distance(Vec2 a, Vec2 b) { return std::sqrt(sq(a.x - b.x) + sq(a.y - b.y)); }

}  // namespace

Engine::Engine(const Config& config) { reset(config); }

void Engine::reset(const Config& config) {
    cfg_ = config;
    shots_.clear();
    shots_.reserve(512);
    runs_.resize(kMaxRuns);
    parent_.resize(kMaxRuns);
    blobs_.resize(kMaxBlobs);
    out_ = Output{};
    setRim(config.rimLeft, config.rimRight);
}

void Engine::setRim(Vec2 left, Vec2 right) {
    if (left.x > right.x) std::swap(left, right);
    rimL_ = left;
    rimR_ = right;
    rimW_ = std::max(6.f, distance(left, right));
    ballR_ = cfg_.ballToRim * rimW_;
    rotation_ = -1;  // forces a new grid on the next frame
    primed_ = false;
    attempt_ = Attempt{};
    pending_ = Pending{};
    angles_ = Angles{};
    for (auto& t : tracks_) t.alive = false;
    quietUntil_ = 0;
    lastT_ = 0;
}

// ---- coordinates -------------------------------------------------------------------------------

Vec2 Engine::toUpright(float bx, float by) const {
    switch (rotation_) {
        case 90: return {height_ - 1 - by, bx};
        case 180: return {width_ - 1 - bx, height_ - 1 - by};
        case 270: return {by, width_ - 1 - bx};
        default: return {bx, by};
    }
}

Vec2 Engine::toBuffer(Vec2 p) const {
    switch (rotation_) {
        case 90: return {p.y, height_ - 1 - p.x};
        case 180: return {width_ - 1 - p.x, height_ - 1 - p.y};
        case 270: return {width_ - 1 - p.y, p.x};
        default: return p;
    }
}

Vec2 Engine::cellToUpright(float gx, float gy) const {
    return toUpright(x0_ + gx * step_, y0_ + gy * step_);
}

Vec2 Engine::uprightToCell(Vec2 p) const {
    const Vec2 b = toBuffer(p);
    return {(b.x - x0_) / step_, (b.y - y0_) / step_};
}

// u runs 0..1 between the two rim points. v is the vertical distance below the rim line in rim
// widths, so negative is above the rim.
void Engine::toRim(Vec2 p, float& u, float& v) const {
    const float dx = std::max(1.f, rimR_.x - rimL_.x);
    u = (p.x - rimL_.x) / dx;
    const float tc = std::clamp(u, -0.25f, 1.25f);
    v = (p.y - (rimL_.y + tc * (rimR_.y - rimL_.y))) / rimW_;
}

// ---- grid --------------------------------------------------------------------------------------

void Engine::buildGrid(const FrameView& f) {
    width_ = f.width;
    height_ = f.height;
    rotation_ = ((f.rotation % 360) + 360) % 360;
    rowStride_ = f.rowStride;
    pixelStride_ = f.pixelStride;
    step_ = std::max(1.f, ballR_ / kCellsPerRadius);
    cellR_ = ballR_ / step_;

    const Vec2 c{(rimL_.x + rimR_.x) / 2, (rimL_.y + rimR_.y) / 2};
    const Vec2 a = toBuffer({c.x - kZoneSide * rimW_, c.y - kZoneAbove * rimW_});
    const Vec2 b = toBuffer({c.x + kZoneSide * rimW_, c.y + kZoneBelow * rimW_});
    const float minX = std::clamp(std::min(a.x, b.x), 0.f, width_ - 1.f);
    const float maxX = std::clamp(std::max(a.x, b.x), 0.f, width_ - 1.f);
    const float minY = std::clamp(std::min(a.y, b.y), 0.f, height_ - 1.f);
    const float maxY = std::clamp(std::max(a.y, b.y), 0.f, height_ - 1.f);
    x0_ = minX;
    y0_ = minY;
    cols_ = std::max(1, static_cast<int>((maxX - minX) / step_) + 1);
    rows_ = std::max(1, static_cast<int>((maxY - minY) / step_) + 1);
    paddedCols_ = (cols_ + 31) & ~31;

    colOffset_.resize(cols_);
    rowOffset_.resize(rows_);
    for (int i = 0; i < cols_; i++) {
        colOffset_[i] = std::min(width_ - 1, static_cast<int>(x0_ + i * step_)) * pixelStride_;
    }
    for (int i = 0; i < rows_; i++) {
        rowOffset_[i] = std::min(height_ - 1, static_cast<int>(y0_ + i * step_)) * rowStride_;
    }

    const size_t n = static_cast<size_t>(paddedCols_) * rows_;
    cur_.assign(n, 0);
    bg_.assign(n, 0);
    dev_.assign(n, 0);
    mask_.assign(n, 0);
    net_.assign(n, 0);
    netCells_.clear();
    for (int gy = 0; gy < rows_; gy++) {
        for (int gx = 0; gx < cols_; gx++) {
            float u, v;
            toRim(cellToUpright(gx, gy), u, v);
            // The net tapers towards the bottom.
            const float inset = 0.06f + 0.16f * v;
            if (v > kNetTop && v < kNetBottom && u > inset && u < 1 - inset) {
                netCells_.push_back(gy * paddedCols_ + gx);
                net_[gy * paddedCols_ + gx] = 1;
            }
        }
    }
    primed_ = false;
}

void Engine::sample(const FrameView& f) {
    const int32_t* off = colOffset_.data();
    const int n = cols_;
    // Sampled rows are far apart in memory, so most of the cost is cache misses. Ask for the next
    // row while reading this one.
    for (int r = 0; r < rows_; r++) {
        const uint8_t* row = f.y + rowOffset_[r];
        const uint8_t* ahead = f.y + rowOffset_[std::min(r + 1, rows_ - 1)];
        uint8_t* dst = cur_.data() + static_cast<size_t>(r) * paddedCols_;
        int i = 0;
        for (; i + 4 <= n; i += 4) {
            __builtin_prefetch(ahead + off[i]);
            dst[i] = row[off[i]];
            dst[i + 1] = row[off[i + 1]];
            dst[i + 2] = row[off[i + 2]];
            dst[i + 3] = row[off[i + 3]];
        }
        for (; i < n; i++) dst[i] = row[off[i]];
    }
}

// Sigma-delta background: an integer running median (bg) and spread (dev) per cell. Vector types
// are the GCC/Clang extension, so the same code becomes NEON, SSE2 or AVX2.
int Engine::updateBackground() {
    typedef uint8_t V __attribute__((vector_size(32), may_alias, aligned(1)));
    const int n = paddedCols_ * rows_;  // a multiple of 32
    const uint8_t* cur = cur_.data();
    uint8_t* bg = bg_.data();
    uint8_t* dev = dev_.data();
    uint8_t* mask = mask_.data();
    const V minDiff = V{} + kMinDiff, maxDev = V{} + kMaxDev, one = V{} + 1, tooBig = V{} + 85;
    int set = 0;
    for (int i = 0; i < n;) {
        V tally{};
        const int stop = std::min(n, i + 32 * 255);
        for (; i < stop; i += 32) {
            const V c = *reinterpret_cast<const V*>(cur + i);
            const V b = *reinterpret_cast<const V*>(bg + i);
            const V d = *reinterpret_cast<const V*>(dev + i);
            // Comparisons give 0xFF, which is -1, so subtracting one adds 1.
            const V up = reinterpret_cast<V>(c > b), down = reinterpret_cast<V>(c < b);
            const V diff = ((c - b) & up) | ((b - c) & down);
            const V threshold = d > minDiff ? d : minDiff;
            const V moved = reinterpret_cast<V>(diff > threshold) & one;
            *reinterpret_cast<V*>(mask + i) = moved;
            tally += moved;
            *reinterpret_cast<V*>(bg + i) = b - up + down;
            const V tripled = reinterpret_cast<V>(diff > tooBig) | (diff + diff + diff);
            const V next = d - reinterpret_cast<V>(tripled > d) + reinterpret_cast<V>(tripled < d);
            *reinterpret_cast<V*>(dev + i) = next < maxDev ? next : maxDev;
        }
        for (int k = 0; k < 32; k++) set += tally[k];
    }
    return set;
}

// ---- blobs -------------------------------------------------------------------------------------

int Engine::findRuns() {
    int count = 0;
    for (int r = 0; r < rows_; r++) {
        const uint8_t* m = mask_.data() + static_cast<size_t>(r) * paddedCols_;
        int x = 0;
        while (x < paddedCols_) {
            uint64_t word;
            std::memcpy(&word, m + x, 8);
            if (word == 0) {
                x += 8;
                continue;
            }
            const int end = x + 8;
            while (x < end) {
                if (!m[x]) {
                    x++;
                    continue;
                }
                const int start = x;
                while (x < paddedCols_ && m[x]) x++;
                if (count == kMaxRuns) return count;
                runs_[count++] = {static_cast<int16_t>(start), static_cast<int16_t>(x - 1),
                                  static_cast<int16_t>(r), 0};
            }
            x = (x + 7) & ~7;
        }
    }
    return count;
}

void Engine::findCandidates() {
    candidateCount_ = 0;
    const int n = findRuns();
    if (n == 0) return;

    auto find = [this](int a) {
        while (parent_[a] != a) a = parent_[a] = parent_[parent_[a]];
        return a;
    };
    int prevBegin = 0, prevEnd = 0, i = 0;
    while (i < n) {
        const int y = runs_[i].y;
        const int begin = i;
        int p = prevBegin;
        const bool adjacent = prevEnd > prevBegin && runs_[prevBegin].y == y - 1;
        while (i < n && runs_[i].y == y) {
            parent_[i] = i;
            if (adjacent) {
                while (p < prevEnd && runs_[p].x1 < runs_[i].x0 - 1) p++;
                for (int q = p; q < prevEnd && runs_[q].x0 <= runs_[i].x1 + 1; q++) {
                    const int a = find(q), b = find(i);
                    if (a != b) parent_[std::max(a, b)] = std::min(a, b);
                }
            }
            i++;
        }
        prevBegin = begin;
        prevEnd = i;
    }

    int blobCount = 0;
    for (int k = 0; k < n; k++) {
        const int root = find(k);
        Run& run = runs_[k];
        if (root == k) {
            if (blobCount == kMaxBlobs) {
                run.label = -1;
                continue;
            }
            run.label = static_cast<int16_t>(blobCount);
            blobs_[blobCount++] = {0, 0, 0, 1 << 20, -1, 1 << 20, -1};
        } else {
            run.label = runs_[root].label;
        }
        if (run.label < 0) continue;
        Blob& b = blobs_[run.label];
        const int len = run.x1 - run.x0 + 1;
        b.area += len;
        b.sumX += (run.x0 + run.x1) * len / 2;
        b.sumY += run.y * len;
        b.minX = std::min<int>(b.minX, run.x0);
        b.maxX = std::max<int>(b.maxX, run.x1);
        b.minY = std::min<int>(b.minY, run.y);
        b.maxY = std::max<int>(b.maxY, run.y);
    }

    const float ideal = kPi * cellR_ * cellR_;
    for (int k = 0; k < blobCount && candidateCount_ < kMaxCandidates; k++) {
        const Blob& b = blobs_[k];
        if (b.area < 0.25f * ideal || b.area > 2.8f * ideal) continue;
        const int w = b.maxX - b.minX + 1, h = b.maxY - b.minY + 1;
        const int longSide = std::max(w, h), shortSide = std::min(w, h);
        // Motion blur stretches the ball, but not beyond about 2.4:1.
        if (longSide > 2.4f * shortSide + 1) continue;
        if (b.area < 0.45f * w * h) continue;
        Candidate& c = candidates_[candidateCount_++];
        c.p = cellToUpright(static_cast<float>(b.sumX) / b.area,
                            static_cast<float>(b.sumY) / b.area);
        c.r = std::sqrt(b.area / kPi) * step_;
        c.used = false;
    }
}

// When the ball's blob has merged with something else that moves (the net, the rim, a hand), look
// for the best ball-sized disc in the mask near where the ball should be.
bool Engine::discFit(Vec2 around, float searchPx, Candidate& out) const {
    const Vec2 c = uprightToCell(around);
    const int R = std::max(2, static_cast<int>(std::lround(cellR_)));
    const int S = std::clamp(static_cast<int>(std::lround(searchPx / step_)), 1, 6);
    const int outer = R + 2;
    const int cx = static_cast<int>(std::lround(c.x)), cy = static_cast<int>(std::lround(c.y));
    const int half = S + outer;
    constexpr int kMaxHalf = 32;
    if (half > kMaxHalf || R > 12) return false;

    const int size = 2 * half + 1;
    int prefix[(2 * kMaxHalf + 1) * (2 * kMaxHalf + 2)];
    for (int j = 0; j < size; j++) {
        int* row = prefix + j * (size + 1);
        row[0] = 0;
        const int gy = cy - half + j;
        for (int k = 0; k < size; k++) {
            const int gx = cx - half + k;
            const bool in = gx >= 0 && gx < cols_ && gy >= 0 && gy < rows_;
            row[k + 1] = row[k] + (in ? mask_[static_cast<size_t>(gy) * paddedCols_ + gx] : 0);
        }
    }
    int innerSpan[2 * 14 + 1], outerSpan[2 * 14 + 1];
    int innerArea = 0, outerArea = 0;
    for (int d = -outer; d <= outer; d++) {
        const float in2 = sq(R + 0.3f) - sq(static_cast<float>(d));
        const float out2 = sq(outer + 0.3f) - sq(static_cast<float>(d));
        innerSpan[d + outer] = in2 >= 0 ? static_cast<int>(std::sqrt(in2)) : -1;
        outerSpan[d + outer] = out2 >= 0 ? static_cast<int>(std::sqrt(out2)) : -1;
        innerArea += 2 * innerSpan[d + outer] + 1 > 0 ? 2 * innerSpan[d + outer] + 1 : 0;
        outerArea += 2 * outerSpan[d + outer] + 1;
    }
    const int ringArea = std::max(1, outerArea - innerArea);

    float best = -1e9f, bestFill = 0, bestRing = 0;
    int bx = 0, by = 0;
    for (int oy = -S; oy <= S; oy++) {
        for (int ox = -S; ox <= S; ox++) {
            int inner = 0, all = 0;
            for (int d = -outer; d <= outer; d++) {
                const int* row = prefix + (half + oy + d) * (size + 1);
                const int mid = half + ox;
                const int si = innerSpan[d + outer], so = outerSpan[d + outer];
                if (si >= 0) inner += row[mid + si + 1] - row[mid - si];
                if (so >= 0) all += row[mid + so + 1] - row[mid - so];
            }
            const float fill = static_cast<float>(inner) / innerArea;
            const float ring = static_cast<float>(all - inner) / ringArea;
            const float away = std::sqrt(static_cast<float>(ox * ox + oy * oy)) / S;
            const float score = fill - 0.6f * ring - 0.12f * away;
            if (score > best) {
                best = score;
                bestFill = fill;
                bestRing = ring;
                bx = cx + ox;
                by = cy + oy;
            }
        }
    }
    if (bestFill < 0.55f || bestRing > 0.6f) return false;

    int area = 0, sx = 0, sy = 0;
    for (int d = -R; d <= R; d++) {
        for (int e = -R; e <= R; e++) {
            if (d * d + e * e > (R + 0.5f) * (R + 0.5f)) continue;
            const int gx = bx + e, gy = by + d;
            if (gx < 0 || gx >= cols_ || gy < 0 || gy >= rows_) continue;
            if (mask_[static_cast<size_t>(gy) * paddedCols_ + gx]) {
                area++;
                sx += gx;
                sy += gy;
            }
        }
    }
    if (area == 0) return false;
    out.p = cellToUpright(static_cast<float>(sx) / area, static_cast<float>(sy) / area);
    out.r = ballR_;
    out.used = false;
    return true;
}

// The share of the net that differs from its resting position, ignoring the part the ball covers.
// Returns -1 when the ball hides too much of it to say.
float Engine::netMotion(int ballTrack) const {
    if (netCells_.empty()) return -1;
    Vec2 ball{-1e6f, -1e6f};
    if (ballTrack >= 0 && tracks_[ballTrack].alive && tracks_[ballTrack].missed < 3) {
        ball = uprightToCell(tracks_[ballTrack].p);
    }
    const float reach = sq(cellR_ * 1.6f);
    int set = 0, seen = 0;
    for (const int32_t idx : netCells_) {
        const float gx = static_cast<float>(idx % paddedCols_);
        const float gy = static_cast<float>(idx / paddedCols_);
        const bool covered = sq(gx - ball.x) + sq(gy - ball.y) < reach;
        seen += !covered;
        set += covered ? 0 : mask_[idx];
    }
    if (seen * 3 < static_cast<int>(netCells_.size())) return -1;
    return static_cast<float>(set) / seen;
}

// ---- tracking ----------------------------------------------------------------------------------

void Engine::observe(Track& t, const Candidate& c, int64_t tNs) {
    const float now = static_cast<float>((tNs - t.t0) * 1e-9);
    const float dt = std::max(1e-3f, static_cast<float>((tNs - t.tNs) * 1e-9));
    const float g = kGravity * rimW_ / 0.4572f;
    const Vec2 expected{t.p.x + t.vel.x * dt, t.p.y + t.vel.y * dt + 0.5f * g * dt * dt};
    const float error = distance(expected, c.p);

    if (t.hits >= 4 && error > 0.7f * ballR_) {
        float u, v;
        toRim(c.p, u, v);
        const bool nearRim = u > -0.9f && u < 1.9f && v > -2.2f && v < 1.2f;
        if (nearRim) {
            if (!t.contact) rememberAngles(t, u);
            t.contact = true;
        } else if (error > 1.6f * ballR_) {
            // A bounce or a hand somewhere else: whatever came before is not this flight.
            t.flightCount = 0;
            t.contact = false;
        }
    }

    t.travel += distance(t.p, c.p);
    t.p = c.p;
    t.r = t.hits == 0 ? c.r : t.r + 0.3f * (c.r - t.r);
    t.tNs = tNs;
    t.hits++;
    t.missed = 0;

    if (t.recentCount == static_cast<int>(t.recent.size())) {
        std::move(t.recent.begin() + 1, t.recent.end(), t.recent.begin());
        t.recentCount--;
    }
    t.recent[t.recentCount++] = {now, c.p.x, c.p.y};
    if (t.contact) t.recentCount = std::min(t.recentCount, 5);

    // Velocity from a short least-squares fit, so one noisy centroid does not throw the gate off.
    const int use = std::min(t.recentCount, t.contact ? 2 : 4);
    if (use >= 2) {
        const FlightPoint* p = t.recent.data() + t.recentCount - use;
        float mt = 0, mx = 0, my = 0;
        for (int i = 0; i < use; i++) {
            mt += p[i].t;
            mx += p[i].x;
            // Remove gravity first so that the fit is of a straight line.
            my += p[i].y - 0.5f * g * sq(p[i].t - now);
        }
        mt /= use;
        mx /= use;
        my /= use;
        float stt = 0, stx = 0, sty = 0;
        for (int i = 0; i < use; i++) {
            const float d = p[i].t - mt;
            stt += d * d;
            stx += d * (p[i].x - mx);
            sty += d * (p[i].y - 0.5f * g * sq(p[i].t - now) - my);
        }
        if (stt > 1e-9f) t.vel = {stx / stt, sty / stt};
    }

    if (!t.contact && !t.crossed) {
        if (t.flightCount == kMaxFlight) {
            std::move(t.flight.begin() + 1, t.flight.end(), t.flight.begin());
            t.flightCount--;
        }
        t.flight[t.flightCount++] = {now, c.p.x, c.p.y};
    }
}

void Engine::track(int64_t tNs) {
    const float g = kGravity * rimW_ / 0.4572f;
    const float frame = std::clamp(dt_ * 30.f, 0.4f, 3.f);  // 1.0 at 30 fps

    // Established tracks choose first.
    std::array<int, kMaxTracks> order{};
    int alive = 0;
    for (int i = 0; i < kMaxTracks; i++) {
        if (tracks_[i].alive) order[alive++] = i;
    }
    for (int i = 1; i < alive; i++) {
        for (int j = i; j > 0 && tracks_[order[j]].hits > tracks_[order[j - 1]].hits; j--) {
            std::swap(order[j], order[j - 1]);
        }
    }

    for (int k = 0; k < alive; k++) {
        Track& t = tracks_[order[k]];
        const float dt = static_cast<float>((tNs - t.tNs) * 1e-9);
        Vec2 expected = t.p;
        float gate;
        if (t.hits >= 2) {
            expected = {t.p.x + t.vel.x * dt, t.p.y + t.vel.y * dt + 0.5f * g * dt * dt};
            gate = ballR_ * std::min(5.f, 1.5f * frame + 0.7f * t.missed);
        } else {
            gate = ballR_ * 3.8f * frame;
        }
        float u, v;
        toRim(t.p, u, v);
        const bool atRim = u > -0.7f && u < 1.7f && v > -1.0f && v < 1.1f;

        int best = -1;
        float bestCost = 1e9f;
        for (int i = 0; i < candidateCount_; i++) {
            const Candidate& c = candidates_[i];
            if (c.used) continue;
            float d = distance(c.p, expected);
            if (atRim && t.hits >= 3) {
                // After touching the rim the ball can go anywhere, but not far.
                d = std::min(d, distance(c.p, t.p) * 0.8f);
            }
            if (d > gate) continue;
            const float size = std::fabs(std::log(c.r / std::max(1.f, t.r)));
            const float cost = d + size * 0.8f * ballR_;
            if (cost < bestCost) {
                bestCost = cost;
                best = i;
            }
        }
        Candidate fitted;
        const bool weak =
            best >= 0 && t.hits >= 3 && candidates_[best].r < 0.72f * std::min(t.r, ballR_);
        if (best >= 0 && !weak) {
            candidates_[best].used = true;
            observe(t, candidates_[best], tNs);
        } else if (t.hits >= 3 && t.missed < 5 && discFit(expected, gate, fitted)) {
            for (int i = 0; i < candidateCount_; i++) {
                if (distance(candidates_[i].p, fitted.p) < 1.2f * ballR_) candidates_[i].used = true;
            }
            observe(t, fitted, tNs);
        } else if (best >= 0) {
            candidates_[best].used = true;
            observe(t, candidates_[best], tNs);
        } else {
            t.missed++;
            const float lost = static_cast<float>((tNs - t.tNs) * 1e-9);
            const float patience = t.hits < 3 ? 0.07f : (t.crossed || (t.armed && atRim) ? 0.45f : 0.25f);
            if (lost > patience) {
                judgeLost(t);
                t.alive = false;
            }
            continue;
        }
        judge(t);
    }

    for (int i = 0; i < candidateCount_; i++) {
        const Candidate& c = candidates_[i];
        if (c.used) continue;
        Track* slot = nullptr;
        for (auto& t : tracks_) {
            if (!t.alive) {
                slot = &t;
                break;
            }
            if (t.hits < 2 && (!slot || t.tNs < slot->tNs)) slot = &t;
        }
        if (!slot) break;
        *slot = Track{};
        slot->alive = true;
        slot->t0 = tNs;
        slot->tNs = tNs;
        slot->p = slot->start = c.p;
        toRim(c.p, slot->lastU, slot->lastV);
        observe(*slot, c, tNs);
    }
}

// ---- deciding ----------------------------------------------------------------------------------

// Has this track moved like a thrown ball, rather than flickered in place?
bool Engine::credible(const Track& t) const {
    return t.hits >= 3 && t.travel > 1.2f * ballR_ && distance(t.p, t.start) > 1.2f * ballR_;
}

void Engine::judge(Track& t) {
    float u, v;
    toRim(t.p, u, v);
    const float lastU = t.lastU, lastV = t.lastV;
    t.lastU = u;
    t.lastV = v;

    const int id = static_cast<int>(&t - tracks_.data());
    if (v < -0.12f && now_ > quietUntil_) {
        t.armed = true;
        // Popped back up off the rim: the attempt is still alive, nothing is decided.
        if (t.crossed && v < -0.2f) {
            t.crossed = false;
            if (attempt_.active && attempt_.source == id) attempt_ = Attempt{};
        }
    }
    if (!t.armed || t.hits < 2) return;

    if (!t.crossed) {
        if (!(lastV < 0 && v >= 0)) return;
        const float k = -lastV / std::max(1e-4f, v - lastV);
        t.crossU = lastU + k * (u - lastU);
        t.crossNs = now_ - static_cast<int64_t>((1 - k) * dt_ * 1e9f);
        // Nowhere near the basket: somebody passing the ball, not shooting it.
        if (t.crossU < -1.6f || t.crossU > 2.6f) {
            t.armed = false;
            return;
        }
        t.crossed = true;
        if (!t.contact) rememberAngles(t, t.crossU);
        if (insideRim(t.crossU) && !attempt_.active && !pending_.active) openAttempt(t);
    }

    if (insideRim(t.crossU) || v <= kMissV || !credible(t)) return;
    if (t.crossU > -0.3f && t.crossU < 1.3f && insideRim(u)) {
        // Measured just outside while it rattled on the rim, but it is dropping through the middle.
        if (!attempt_.active && !pending_.active) openAttempt(t);
        t.crossU = std::clamp(t.crossU, 0.f, 1.f);
        return;
    }
    // Dropped below the rim without ever being between the rim points.
    callMiss(t.crossNs, t.crossU, 0.95f);
}

void Engine::openAttempt(const Track& t) {
    attempt_ = Attempt{};
    attempt_.active = true;
    attempt_.source = static_cast<int>(&t - tracks_.data());
    attempt_.crossNs = t.crossNs;
    attempt_.crossU = std::clamp(t.crossU, 0.f, 1.f);
    attempt_.speedIn = t.contact ? 0 : t.vel.x;
}

// A track has just been lost. Is there still enough to call it a miss?
void Engine::judgeLost(const Track& t) {
    if (!credible(t) || !t.armed || attempt_.active) return;
    if (t.crossed) {
        // Passed outside the rim and then left the picture.
        if (!insideRim(t.crossU)) callMiss(t.crossNs, t.crossU, 0.8f);
        return;
    }
    if (t.contact || t.hits < 6 || now_ <= quietUntil_) return;
    // Flew out of the side of the picture on its way down. Where was it going?
    const float uprightW = rotation_ % 180 == 0 ? width_ : height_;
    const float nextX = t.p.x + t.vel.x * 2.5f * dt_;
    if (nextX > 0 && nextX < uprightW) return;
    const Arc a = fitFlight(t);
    if (!a.ok) return;
    const float disc = a.by * a.by - 4 * a.cy * (a.ay - (rimL_.y + rimR_.y) / 2);
    if (disc <= 0) return;
    const float dt = (-a.by + std::sqrt(disc)) / (2 * a.cy);
    float u, v;
    toRim({a.ax + a.bx * dt, rimL_.y}, u, v);
    if (dt > -0.1f && dt < 0.35f && !insideRim(u) && u > -1.6f && u < 2.6f) callMiss(now_, u, 0.6f);
}

void Engine::settleAttempt() {
    if (!attempt_.active) return;
    attempt_.net = std::max(attempt_.net, netMotion(attempt_.source));
    const Track* src = attempt_.source >= 0 ? &tracks_[attempt_.source] : nullptr;
    for (const Track& t : tracks_) {
        const bool source = &t == src;
        if (!t.alive || t.missed > 0 || t.hits < 2) continue;
        if (!source) {
            // The ball is often picked up by a new track as it comes out of the net, or by one the
            // moving net started a moment earlier. Anything that has been around for longer, or that
            // did not start beside the rim, is somebody else.
            float su, sv;
            toRim(t.start, su, sv);
            if (t.t0 < attempt_.crossNs - 500'000'000 && !t.armed) continue;
            if (su < -0.5f || su > 1.5f || sv > 1.4f) continue;
        }
        if (t.r < 0.55f * ballR_ || t.r > 1.7f * ballR_) continue;
        if (t.vel.y < 1.0f * rimW_) continue;
        float u, v;
        toRim(t.p, u, v);
        const float drift = kSlackSlope * std::max(0.f, v - kExitV);
        const float out = std::max(-u, u - 1);
        // Between the two limits it could be either, so it is watched a little longer. Far enough
        // below the rim there is nothing left to see, and the nearer side wins.
        const bool late = v > 1.2f;
        const float limit = late ? (kExitSlack + kMissSlack) / 2 : kExitSlack;
        if (v >= kExitV && v < 2.4f && out < limit + drift) {
            // Coming out level with an end of the rim is where a rim marked a little too wide or too
            // narrow changes the answer. Make the call, but do not claim to be sure.
            startPending(out > -kEdge ? 0.55f : 0.95f, static_cast<int>(&t - tracks_.data()));
            return;
        }
        const float missLimit = late ? limit : kMissSlack;
        if (v > 0.1f && v < 2.4f && out >= missLimit + drift && out < 1.5f) {
            callMiss(attempt_.crossNs, attempt_.crossU, out < missLimit + drift + kEdge ? 0.6f : 0.9f);
            return;
        }
    }
    if (now_ - attempt_.crossNs > kAttemptNs) {
        // The ball was never seen again. Only the net can say.
        const bool moved = attempt_.net > 0.15f;
        if (moved) startPending(0.4f, -1);
        else callMiss(attempt_.crossNs, attempt_.crossU, 0.4f);
    }
}

void Engine::callMiss(int64_t crossNs, float crossU, float confidence) {
    if (pending_.active) return;
    Shot s;
    s.tNs = crossNs;
    s.crossU = crossU;
    s.confidence = confidence;
    s.netMotion = attempt_.net;
    finish(s);
}

void Engine::startPending(float confidence, int exitTrack) {
    pending_ = Pending{};
    pending_.active = true;
    pending_.startNs = now_;
    pending_.exitTrack = exitTrack;
    pending_.speedIn = attempt_.speedIn;
    pending_.shot.tNs = attempt_.crossNs;
    pending_.shot.crossU = attempt_.crossU;
    pending_.shot.confidence = confidence;
    attempt_ = Attempt{};
}

// Two things separate a make from a ball that merely passed in front of or behind the hoop. A net
// takes away the ball's sideways speed, and it is left swinging. Only what the net does once the
// ball is out of it counts, because a ball passing in front covers it.
void Engine::updatePending() {
    if (!pending_.active) return;
    pending_.frames++;
    const float net = netMotion(pending_.exitTrack);
    pending_.net = std::max(pending_.net, net);
    // Two frames, so that something flicking across the net for an instant does not count.
    if (net > kNetMoved) pending_.movedFrames++;
    const bool moved = pending_.movedFrames >= 2;

    bool sailedPast = false;
    const float in = pending_.speedIn;
    if (cfg_.hasNet && std::fabs(in) > 2.5f * rimW_ && pending_.exitTrack >= 0) {
        const Track& t = tracks_[pending_.exitTrack];
        sailedPast = t.alive && t.hits >= 3 && t.vel.x / in > 0.65f && pending_.net < 0.3f;
    }
    const bool waited = now_ - pending_.startNs >= kConfirmNs;
    if (cfg_.hasNet && !waited && (pending_.frames < 2 || (!moved && !sailedPast))) return;
    Shot s = pending_.shot;
    s.netMotion = pending_.net;
    s.made = !cfg_.hasNet || (moved && !sailedPast);
    if (!s.made) s.confidence = std::min(s.confidence, sailedPast ? 0.9f : 0.6f);
    finish(s);
}

void Engine::finish(const Shot& shot) {
    Shot s = shot;
    s.decidedNs = now_;
    applyAngles(s);
    shots_.push_back(s);
    out_.event = s.made ? Event::Make : Event::Miss;
    out_.shot = s;
    (s.made ? out_.makes : out_.misses)++;
    quietUntil_ = now_ + kQuietNs;
    attempt_ = Attempt{};
    pending_ = Pending{};
    angles_ = Angles{};
    for (auto& t : tracks_) t.armed = t.crossed = false;
}

Engine::Arc Engine::fitArc(const Track& t, int begin, int end) const {
    Arc a;
    const int n = end - begin;
    if (n < 5) return a;
    const FlightPoint* p = t.flight.data() + begin;
    const double mt = p[n - 1].t;
    double s1 = 0, s2 = 0, s3 = 0, s4 = 0, sx = 0, sxt = 0, sy = 0, syt = 0, sytt = 0;
    for (int i = 0; i < n; i++) {
        const double q = p[i].t - mt;
        s1 += q;
        s2 += q * q;
        s3 += q * q * q;
        s4 += q * q * q * q;
        sx += p[i].x;
        sxt += p[i].x * q;
        sy += p[i].y;
        syt += p[i].y * q;
        sytt += p[i].y * q * q;
    }
    const double dx = n * s2 - s1 * s1;
    const double det = n * (s2 * s4 - s3 * s3) - s1 * (s1 * s4 - s3 * s2) + s2 * (s1 * s3 - s2 * s2);
    if (std::fabs(dx) < 1e-12 || std::fabs(det) < 1e-15) return a;
    a.bx = static_cast<float>((n * sxt - s1 * sx) / dx);
    a.ax = static_cast<float>((sx - a.bx * s1) / n);
    a.ay = static_cast<float>(
        (sy * (s2 * s4 - s3 * s3) - s1 * (syt * s4 - s3 * sytt) + s2 * (syt * s3 - s2 * sytt)) / det);
    a.by = static_cast<float>(
        (n * (syt * s4 - sytt * s3) - sy * (s1 * s4 - s3 * s2) + s2 * (s1 * sytt - syt * s2)) / det);
    a.cy = static_cast<float>(
        (n * (s2 * sytt - s3 * syt) - s1 * (s1 * sytt - syt * s2) + sy * (s1 * s3 - s2 * s2)) / det);
    double e = 0;
    for (int i = 0; i < n; i++) {
        const double q = p[i].t - mt;
        const float err = sq(static_cast<float>(a.ax + a.bx * q - p[i].x)) +
                          sq(static_cast<float>(a.ay + a.by * q + a.cy * q * q - p[i].y));
        e += err;
        if (i == 0) a.firstError = err;
        if (i == n - 1) a.lastError = err;
    }
    a.rms = static_cast<float>(std::sqrt(e / n));
    a.n = n;
    // A projectile accelerates downwards. Anything else is not a shot.
    a.ok = a.cy > 0.15f * 0.5f * kGravity * rimW_ / 0.4572f && a.rms < 0.45f * ballR_;
    return a;
}

// The flight may start while the ball is still in the shooter's hands and end on the rim. Drop
// points from whichever end disagrees most until what is left is a clean parabola.
Engine::Arc Engine::fitFlight(const Track& t) const {
    int begin = 0, end = t.flightCount;
    Arc a = fitArc(t, begin, end);
    while (a.rms > 0.3f * ballR_ && end - begin > 8) {
        if (a.firstError >= a.lastError) begin++;
        else end--;
        a = fitArc(t, begin, end);
    }
    return a;
}

bool Engine::measureAngles(const Track& t, float crossU, Angles& out) const {
    const Arc whole = fitFlight(t);
    if (!whole.ok) return false;
    // Seen end-on, the arc has no width and the angle means nothing.
    const float travel = std::fabs(t.flight[t.flightCount - 1].x - t.flight[0].x);
    if (travel < 0.8f * rimW_) return false;
    const float rimY = rimL_.y + std::clamp(crossU, 0.f, 1.f) * (rimR_.y - rimL_.y);

    // Release: the whole flight, carried down to release height. Uses gravity for scale.
    float disc = whole.by * whole.by - 4 * whole.cy * (whole.ay - rimY);
    if (disc <= 0) return false;
    const float metres = kGravity / (2 * whole.cy);
    const float vyRelease = std::sqrt(disc * metres * metres + 2 * kGravity * cfg_.releaseDropM);
    out.releaseDeg = std::atan2(vyRelease, std::fabs(whole.bx) * metres) * 180 / kPi;

    // Entry: only the last stretch before the rim, where perspective has not bent the arc.
    const int from = std::max(0, t.flightCount - 12);
    Arc last = fitArc(t, from, t.flightCount);
    if (!last.ok) last = whole;
    disc = last.by * last.by - 4 * last.cy * (last.ay - rimY);
    if (disc <= 0) return false;
    out.entryDeg = std::atan2(std::sqrt(disc), std::fabs(last.bx)) * 180 / kPi;
    return true;
}

// The angles belong to the first arrival at the rim, however long the ball then rattles around.
void Engine::rememberAngles(const Track& t, float crossU) {
    if (angles_.tNs >= 0 && now_ - angles_.tNs < kAnglesNs) return;
    Angles a;
    if (!measureAngles(t, crossU, a)) return;
    a.tNs = now_;
    angles_ = a;
}

void Engine::applyAngles(Shot& shot) const {
    if (angles_.tNs < 0 || now_ - angles_.tNs > kAnglesNs) return;
    shot.entryDeg = angles_.entryDeg;
    shot.releaseDeg = angles_.releaseDeg;
}

const Output& Engine::step(const FrameView& f) {
    out_.event = Event::None;
    out_.sceneChanged = false;
    out_.hasArc = false;
    out_.ballVisible = false;
    const int rotation = ((f.rotation % 360) + 360) % 360;
    if (f.width != width_ || f.height != height_ || rotation != rotation_ ||
        f.rowStride != rowStride_ || f.pixelStride != pixelStride_) {
        buildGrid(f);
    }
    now_ = f.tNs;
    if (lastT_ != 0 && f.tNs > lastT_) dt_ = std::min(0.2f, static_cast<float>((f.tNs - lastT_) * 1e-9));
    lastT_ = f.tNs;

    sample(f);
    if (!primed_) {
        bg_ = cur_;
        std::fill(dev_.begin(), dev_.end(), kMinDiff);
        primed_ = true;
        out_.phase = Phase::Idle;
        return out_;
    }
    const int set = updateBackground();
    if (set > kSceneChange * cols_ * rows_) {
        bg_ = cur_;
        for (auto& t : tracks_) t.alive = false;
        attempt_ = Attempt{};
        pending_ = Pending{};
        out_.sceneChanged = true;
        out_.phase = Phase::Idle;
        return out_;
    }
    findCandidates();
    track(f.tNs);
    settleAttempt();
    updatePending();

    const Track* best = nullptr;
    for (const auto& t : tracks_) {
        if (!t.alive || t.hits < 3 || t.travel < 1.2f * ballR_) continue;
        if (!best || (t.missed == 0) > (best->missed == 0) ||
            ((t.missed == 0) == (best->missed == 0) && t.hits > best->hits)) {
            best = &t;
        }
    }
    out_.phase = Phase::Idle;
    if (best) {
        out_.ballVisible = best->missed == 0;
        out_.ball = best->p;
        out_.ballRadius = best->r;
        out_.phase = best->crossed ? Phase::AtRim : best->armed ? Phase::InFlight : Phase::Tracking;
        if (best->armed && !best->contact && !best->crossed) {
            const Arc a = fitArc(*best, std::max(0, best->flightCount - 12), best->flightCount);
            if (a.ok) {
                out_.hasArc = true;
                out_.ax = a.ax;
                out_.bx = a.bx;
                out_.ay = a.ay;
                out_.by = a.by;
                out_.cy = a.cy;
            }
        }
    }
    return out_;
}

}  // namespace nbn
