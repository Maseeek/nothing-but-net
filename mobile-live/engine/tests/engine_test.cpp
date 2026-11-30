// Self-contained tests: draws a hoop, a net and a ball, and checks what the engine decides.
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <functional>
#include <new>
#include <vector>

#include "nbn/engine.h"

namespace {

long allocations = 0;
bool counting = false;
int failures = 0;

#define CHECK(cond)                                                              \
    do {                                                                         \
        if (!(cond)) {                                                           \
            std::printf("    FAILED %s:%d  %s\n", __FILE__, __LINE__, #cond);    \
            failures++;                                                          \
        }                                                                        \
    } while (0)

constexpr int W = 960, H = 540;
constexpr float LX = 620, LY = 220, RX = 700, RY = 214;
constexpr float RIM = RX - LX, BALL = 0.264f * RIM;
constexpr float GRAVITY = 9.81f * RIM / 0.4572f;  // px/s^2

struct Image {
    int w = W, h = H;
    std::vector<uint8_t> px = std::vector<uint8_t>(W * H);
    void disc(float cx, float cy, float r, uint8_t v) {
        for (int y = std::max(0, int(cy - r)); y <= std::min(h - 1, int(cy + r)); y++)
            for (int x = std::max(0, int(cx - r)); x <= std::min(w - 1, int(cx + r)); x++)
                if ((x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r) px[y * w + x] = v;
    }
};

Image court(float netSwing, unsigned seed) {
    Image im;
    for (int y = 0; y < H; y++)
        for (int x = 0; x < W; x++) {
            seed = seed * 1664525u + 1013904223u;
            im.px[y * W + x] = static_cast<uint8_t>(190 - y / 8 + (seed >> 29));
        }
    for (int i = 0; i <= 10; i++)
        for (int j = 0; j < 60; j++) {
            const float s = j / 59.f, u = i / 10.f;
            const float x = LX + RIM * (0.2f * s + u * (1 - 0.4f * s)) + netSwing * s * std::sin(3 * s + i) * RIM;
            const float y = LY + (RY - LY) * u + s * 0.75f * RIM;
            im.disc(x, y, 1.6f, 70);
        }
    for (int x = int(LX); x <= int(RX); x++) im.disc(x, LY + (RY - LY) * (x - LX) / RIM, 2, 60);
    return im;
}

struct Ball {
    float x, y;
    float net = 0;
    bool visible = true;
};

// A shot that reaches the rim line at `u`, then `after` takes over.
enum class Outcome { Make, PassInFront, Short };
std::vector<Ball> shot(Outcome outcome, float fps = 30) {
    const float u = outcome == Outcome::Short ? -0.5f : outcome == Outcome::PassInFront ? 0.35f : 0.5f;
    // Steep when passing in front, so that it comes out right below the net like a make would.
    const float degrees = outcome == Outcome::PassInFront ? 62 : 45;
    const float speed = 6.8f * RIM / 0.4572f, angle = degrees * 3.14159f / 180;
    float x = LX + u * RIM, y = LY, vx = speed * std::cos(angle), vy = speed * std::sin(angle);
    std::vector<Ball> back, path;
    const float dt = 1 / fps;
    float bx = x, by = y, bvy = vy;
    for (int i = 0; i < fps; i++) {
        bvy -= GRAVITY * dt;
        bx -= vx * dt;
        by -= bvy * dt;
        back.push_back({bx, by});
    }
    for (int i = 0; i < int(fps / 2); i++) path.push_back({0, 0, 0, false});
    path.insert(path.end(), back.rbegin(), back.rend());
    path.push_back({x, y});
    float swing = 0;
    for (int i = 0; i < int(fps); i++) {
        vy += GRAVITY * dt;
        const float v = (y - LY) / RIM;
        if (outcome == Outcome::Make && v < 0.85f) {
            vx *= std::pow(0.3f, 30 * dt);
            vy *= std::pow(0.85f, 30 * dt);
            swing = 0.2f;
        } else {
            swing *= std::pow(0.93f, 30 * dt);
        }
        x += vx * dt;
        y += vy * dt;
        path.push_back({x, y, swing, true});
    }
    for (int i = 0; i < int(fps / 2); i++) path.push_back({0, 0, 0, false});
    return path;
}

Image rotated(const Image& in, int rotation) {
    // A buffer that has to be turned clockwise by `rotation` to be upright.
    if (rotation == 0) return in;
    Image out;
    out.w = rotation == 180 ? in.w : in.h;
    out.h = rotation == 180 ? in.h : in.w;
    for (int y = 0; y < in.h; y++)
        for (int x = 0; x < in.w; x++) {
            int bx, by;
            if (rotation == 90) bx = y, by = in.w - 1 - x;
            else if (rotation == 180) bx = in.w - 1 - x, by = in.h - 1 - y;
            else bx = in.h - 1 - y, by = x;
            out.px[by * out.w + bx] = in.px[y * in.w + x];
        }
    return out;
}

nbn::Config config() {
    nbn::Config c;
    c.rimLeft = {LX, LY};
    c.rimRight = {RX, RY};
    return c;
}

struct Player {
    nbn::Engine engine{config()};
    int64_t t = 0;
    float fps = 30;
    int rotation = 0;
    std::function<void(Image&)> effect;
    std::vector<nbn::Output> events;
    unsigned seed = 1;

    void play(const std::vector<Ball>& path) {
        for (const Ball& b : path) {
            Image im = court(b.net, seed += 77);
            if (b.visible) im.disc(b.x, b.y, BALL, 85);
            if (effect) effect(im);
            im = rotated(im, rotation);
            nbn::FrameView f;
            f.y = im.px.data();
            f.width = im.w;
            f.height = im.h;
            f.rowStride = im.w;
            f.rotation = rotation;
            t += static_cast<int64_t>(1e9 / fps);
            f.tNs = t;
            counting = true;
            const nbn::Output& o = engine.step(f);
            counting = false;
            if (o.event != nbn::Event::None) events.push_back(o);
        }
    }
};

void test(const char* name, const std::function<void()>& body) {
    const int before = failures;
    body();
    std::printf("%s %s\n", failures == before ? "ok  " : "FAIL", name);
}

}  // namespace

void* operator new(size_t n) {
    if (counting) allocations++;
    void* p = std::malloc(n);
    if (!p) throw std::bad_alloc();
    return p;
}
void operator delete(void* p) noexcept { std::free(p); }
void operator delete(void* p, size_t) noexcept { std::free(p); }

int main() {
    test("a make is a make", [] {
        Player p;
        p.play(shot(Outcome::Make));
        CHECK(p.events.size() == 1);
        CHECK(p.events.size() == 1 && p.events[0].event == nbn::Event::Make);
    });
    test("an airball is a miss", [] {
        Player p;
        p.play(shot(Outcome::Short));
        CHECK(p.events.size() == 1);
        CHECK(p.events.size() == 1 && p.events[0].event == nbn::Event::Miss);
    });
    test("a ball passing in front of the hoop is a miss", [] {
        Player p;
        p.play(shot(Outcome::PassInFront));
        CHECK(p.events.size() == 1);
        CHECK(p.events.size() == 1 && p.events[0].event == nbn::Event::Miss);
    });
    for (int rotation : {90, 180, 270}) {
        test(rotation == 90 ? "sensor rotated 90" : rotation == 180 ? "sensor rotated 180" : "sensor rotated 270", [rotation] {
            Player p;
            p.rotation = rotation;
            p.play(shot(Outcome::Make));
            CHECK(p.events.size() == 1);
            CHECK(p.events.size() == 1 && p.events[0].event == nbn::Event::Make);
        });
    }
    test("60 fps", [] {
        Player p;
        p.fps = 60;
        p.play(shot(Outcome::Make, 60));
        CHECK(p.events.size() == 1);
        CHECK(p.events.size() == 1 && p.events[0].event == nbn::Event::Make);
    });
    test("a session keeps the score in order", [] {
        Player p;
        for (Outcome o : {Outcome::Make, Outcome::Short, Outcome::Make, Outcome::Make, Outcome::PassInFront}) p.play(shot(o));
        std::vector<bool> got;
        for (const auto& s : p.engine.shots()) got.push_back(s.made);
        CHECK((got == std::vector<bool>{true, false, true, true, false}));
        CHECK(!p.events.empty() && p.events.back().makes == 3 && p.events.back().misses == 2);
    });
    test("an empty court calls nothing", [] {
        Player p;
        p.play(std::vector<Ball>(200, Ball{0, 0, 0, false}));
        CHECK(p.events.empty());
    });
    test("a ball that goes up and never reaches the basket is not a shot", [] {
        Player p;
        std::vector<Ball> path(15, Ball{0, 0, 0, false});
        for (int i = 0; i < 60; i++) path.push_back({250, 520 - 900 * (i / 30.f) + 0.5f * GRAVITY * (i / 30.f) * (i / 30.f)});
        p.play(path);
        CHECK(p.events.empty());
    });
    test("angles are close to the simulated ones", [] {
        Player p;
        p.play(shot(Outcome::Make));
        CHECK(p.events.size() == 1 && std::fabs(p.events[0].shot.entryDeg - 45) < 3);
        // 45 degrees at the rim, 0.95 m higher than release: vy' = sqrt(vy^2 + 2 g h).
        const float vy = 6.8f * std::sin(0.7854f), vx = 6.8f * std::cos(0.7854f);
        const float expected = std::atan2(std::sqrt(vy * vy + 2 * 9.81f * 0.95f), vx) * 57.29578f;
        CHECK(p.events.size() == 1 && std::fabs(p.events[0].shot.releaseDeg - expected) < 3);
    });
    test("a camera bump is reported and does not score", [] {
        Player p;
        p.play(std::vector<Ball>(20, Ball{0, 0, 0, false}));
        bool reported = false;
        Image im = court(0, 5);
        for (auto& v : im.px) v = static_cast<uint8_t>(v / 2);
        nbn::FrameView f;
        f.y = im.px.data();
        f.width = f.rowStride = im.w;
        f.height = im.h;
        f.tNs = p.t + 33'000'000;
        reported = p.engine.step(f).sceneChanged;
        CHECK(reported);
        CHECK(p.engine.shots().empty());
    });
    test("moving the rim keeps the score", [] {
        Player p;
        p.play(shot(Outcome::Make));
        p.engine.setRim({LX + 1, LY}, {RX + 1, RY});
        p.play(shot(Outcome::Make));
        CHECK(p.engine.shots().size() == 2);
        CHECK(!p.events.empty() && p.events.back().makes == 2);
    });
    test("a tiny or off-screen rim does not crash", [] {
        for (auto rim : {std::pair<nbn::Vec2, nbn::Vec2>{{5, 5}, {5, 5}}, {{-400, -400}, {-300, -400}}, {{3000, 100}, {3100, 100}}}) {
            Player p;
            p.engine.setRim(rim.first, rim.second);
            p.play(std::vector<Ball>(10, Ball{500, 200}));
        }
    });
    test("nothing is allocated per frame", [] {
        Player p;
        p.play(std::vector<Ball>(5, Ball{0, 0, 0, false}));  // builds the grid
        allocations = 0;
        p.play(shot(Outcome::Make));
        p.play(shot(Outcome::Short));
        CHECK(allocations == 0);
    });
    std::printf("%s\n", failures ? "FAILED" : "all passed");
    return failures ? 1 : 0;
}
