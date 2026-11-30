// Nothing But Net live shot engine.
//
// Dependency-free. Reads the luma plane of a camera frame in place, samples a grid of points
// around the rim whose spacing is proportional to the ball, and decides makes and misses from
// where the ball goes relative to the rim. Nothing is allocated per frame.
#pragma once

#include <array>
#include <cstdint>
#include <vector>

namespace nbn {

struct Vec2 {
    float x = 0, y = 0;
};

// A borrowed view of one frame's luma plane, in sensor orientation.
struct FrameView {
    const uint8_t* y = nullptr;
    int width = 0, height = 0;
    int rowStride = 0, pixelStride = 1;
    int rotation = 0;  // clockwise degrees that make the buffer upright: 0, 90, 180, 270
    int64_t tNs = 0;
};

struct Config {
    Vec2 rimLeft, rimRight;       // upright pixels
    float ballToRim = 0.264f;     // ball radius / rim width
    bool hasNet = true;           // use net movement to reject shots passing in front or behind
    float releaseDropM = 0.95f;   // rim height minus release height
};

enum class Event : int { None = 0, Make = 1, Miss = 2 };
enum class Phase : int { Idle = 0, Tracking = 1, InFlight = 2, AtRim = 3 };

struct Shot {
    bool made = false;
    int64_t tNs = 0;          // when the ball crossed the rim line
    int64_t decidedNs = 0;    // when the engine called it
    float crossU = 0;         // 0 = left rim point, 1 = right rim point
    float entryDeg = 0;       // 0 when it could not be measured
    float releaseDeg = 0;     // estimated back to release height; 0 when not measured
    float netMotion = 0;      // fraction of the net that moved
    float confidence = 0;     // 0..1
};

struct Output {
    Event event = Event::None;
    Phase phase = Phase::Idle;
    bool ballVisible = false;
    bool sceneChanged = false;   // camera bumped or exposure jumped
    Vec2 ball;                   // upright pixels
    float ballRadius = 0;
    bool hasArc = false;         // predicted flight: x = ax + bx t, y = ay + by t + cy t^2, t in s
    float ax = 0, bx = 0, ay = 0, by = 0, cy = 0;
    Shot shot;                   // valid when event != None
    int makes = 0, misses = 0;
};

class Engine {
public:
    explicit Engine(const Config& config);

    // Clears everything, including the score.
    void reset(const Config& config);
    // Re-anchors the rim and forgets the background, but keeps the score.
    void setRim(Vec2 left, Vec2 right);

    const Output& step(const FrameView& frame);

    const std::vector<Shot>& shots() const { return shots_; }
    int gridCells() const { return cols_ * rows_; }

private:
    static constexpr int kMaxRuns = 2048;
    static constexpr int kMaxBlobs = 256;
    static constexpr int kMaxCandidates = 24;
    static constexpr int kMaxTracks = 6;
    static constexpr int kMaxFlight = 96;

    struct Run {
        int16_t x0, x1, y;
        int16_t label;
    };
    struct Blob {
        int area;
        int sumX, sumY;
        int minX, maxX, minY, maxY;
    };
    struct Candidate {
        Vec2 p;     // upright pixels
        float r;
        bool used;
    };
    struct FlightPoint {
        float t, x, y;
    };
    struct Track {
        bool alive = false;
        int hits = 0, missed = 0;
        Vec2 p, vel, start;
        float r = 0, travel = 0;
        int64_t tNs = 0;
        // recent measurements, used for velocity
        std::array<FlightPoint, 5> recent{};
        int recentCount = 0;
        // undisturbed flight, used for the arc
        std::array<FlightPoint, kMaxFlight> flight{};
        int flightCount = 0;
        int64_t t0 = 0;
        bool contact = false;
        // shot state, in rim coordinates
        bool armed = false, crossed = false;
        float lastU = 0, lastV = 0, crossU = 0;
        int64_t crossNs = 0;
    };
    struct Arc {
        bool ok = false;
        float ax = 0, bx = 0, ay = 0, by = 0, cy = 0;
        float rms = 0, firstError = 0, lastError = 0;
        int n = 0;
    };
    // Opened when a ball drops past the rim line between the two rim points. Whichever track then
    // comes out below the net, or outside it, settles the shot: the track that went in may have
    // latched on to the swinging net.
    struct Attempt {
        bool active = false;
        int source = -1;
        int64_t crossNs = 0;
        float crossU = 0;
        float net = 0;
        float speedIn = 0;  // sideways speed before touching anything, 0 if unknown
    };
    struct Pending {
        bool active = false;
        int64_t startNs = 0;
        int frames = 0, movedFrames = 0, exitTrack = -1;
        float speedIn = 0;
        float net = 0;
        Shot shot;
    };
    struct Angles {
        int64_t tNs = -1;
        float entryDeg = 0, releaseDeg = 0;
    };

    void buildGrid(const FrameView& f);
    void sample(const FrameView& f);
    int updateBackground();
    int findRuns();
    void findCandidates();
    bool discFit(Vec2 around, float searchPx, Candidate& out) const;
    void track(int64_t tNs);
    void observe(Track& t, const Candidate& c, int64_t tNs);
    void judge(Track& t);
    void judgeLost(const Track& t);
    void openAttempt(const Track& t);
    bool credible(const Track& t) const;
    void settleAttempt();
    void callMiss(int64_t crossNs, float crossU, float confidence);
    void startPending(float confidence, int exitTrack);
    void updatePending();
    void rememberAngles(const Track& t, float crossU);
    void finish(const Shot& shot);
    float netMotion(int ballTrack) const;
    Arc fitArc(const Track& t, int begin, int end) const;
    Arc fitFlight(const Track& t) const;
    bool measureAngles(const Track& t, float crossU, Angles& out) const;
    void applyAngles(Shot& shot) const;

    Vec2 cellToUpright(float gx, float gy) const;
    Vec2 uprightToCell(Vec2 p) const;
    Vec2 toUpright(float bx, float by) const;
    Vec2 toBuffer(Vec2 p) const;
    void toRim(Vec2 p, float& u, float& v) const;

    Config cfg_;
    Vec2 rimL_, rimR_;
    float rimW_ = 0, ballR_ = 0;

    int width_ = 0, height_ = 0, rotation_ = -1, rowStride_ = 0, pixelStride_ = 0;
    float step_ = 1, x0_ = 0, y0_ = 0;
    float cellR_ = 3;
    int cols_ = 0, rows_ = 0, paddedCols_ = 0;
    std::vector<int32_t> colOffset_;
    std::vector<int32_t> rowOffset_;
    bool primed_ = false;
    int warmup_ = 0;

    std::vector<uint8_t> cur_, bg_, dev_, mask_;
    std::vector<uint8_t> net_;        // 1 where a cell lies inside the net
    std::vector<int32_t> netCells_;
    std::vector<Run> runs_;
    std::vector<int> parent_;
    std::vector<Blob> blobs_;
    std::array<Candidate, kMaxCandidates> candidates_{};
    int candidateCount_ = 0;
    std::array<Track, kMaxTracks> tracks_{};
    Attempt attempt_;
    Pending pending_;
    Angles angles_;
    int64_t now_ = 0, lastT_ = 0, quietUntil_ = 0;
    float dt_ = 1.f / 30;

    std::vector<Shot> shots_;
    Output out_;
};

}  // namespace nbn
