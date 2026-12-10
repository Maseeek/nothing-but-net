# Nothing But Net Live

Android app that watches the rim through the camera and calls makes and misses as they happen. Everything runs on the phone. It installs beside the app in `mobile/`, under its own application id (`com.nothingbutnet.live`).

## What is different from `mobile/`

| | `mobile/` | `mobile-live/` |
|---|---|---|
| Where analysis runs | Server, after uploading the video | On the phone, on every frame |
| Frames analysed | 1 in 6 (1 in 2 with angles on) | All of them |
| Account | Required | Optional, used only for syncing |
| Offline | Cannot analyse | Works fully |
| Release APK | 51.5 MB | 4.0 MB |
| Cold start to first usable screen | about 2.5 s, 2 s of it a fixed splash | about 0.4 s |

## The engine

`engine/` is plain C++17 with no dependencies. It replaces OpenCV's Hough circles.

1. It reads the camera's luma plane in place. Instead of converting and scaling the whole picture, it samples a grid of points around the rim, spaced so that the ball is always about 6 points across. That is 4,000 to 7,000 bytes out of 2 million in a 1080p frame.
2. A sigma-delta background model (NEON, SSE or AVX2 from the same source) marks the points that changed.
3. Run-length blobs of the right size are followed with a constant-gravity prediction.
4. When a ball drops past the rim line between the two rim points, an attempt opens. Whichever track comes out under the net, or outside it, settles it.
5. A ball that passed in front of the hoop is told apart from a make in two ways: a net takes away the ball's sideways speed, and it is left swinging.
6. Entry angle comes from the last stretch of the flight. Release angle comes from the whole parabola carried down to release height, using gravity for scale. Both are estimates from one camera.

Nothing is allocated per frame. There is a test for that.

### Measured

Same laptop, one thread, same decoded frames in memory, OpenCV 4.8.1 as pinned in `cv_service/requirements.txt`. Run `engine/tools/compare.py` to repeat it.

| | Per frame | Repo clips right |
|---|---|---|
| Old, detection only | 792 µs | |
| Old, resize and detection | 1,306 µs | 0/6 as deployed, 3/6 with angles on, 6/6 on every frame |
| New, everything | 6.2 µs | 6/6 |

That is 127 times faster on detection alone and 210 times like for like. The call arrives 0.15 to 0.6 s after the ball reaches the rim.

`cv_service/tests/ground_truth.json` has `NEAVid2.mp4` as a miss. The ball goes through the net in frames 27 to 33, so `engine/testdata/clips.json` has it as a make.

### What it has not been tested on

- A real phone. Timings above are from a laptop, and the live screen has been run on an emulator playing a video through the camera.
- Any camera angle other than side-on. Filming from behind the shooter should work, but there is no footage to prove it, and angles are not reported when the ball has no sideways travel.
- Indoor courts, busy courts, several balls, or low light.
- Frame rates below 15. The app warns when the camera drops under that.

Where the rings are placed matters. Calls on the test clips stay right with the rim marked up to about 17% too wide. When the ball comes out level with an end of the rim, the shot is marked as unsure so that it can be checked.

## Build

Needs JDK 17 or newer, Android SDK 35, NDK 30.0.16248370 and CMake 4.1.2.

```bash
cd mobile-live
./gradlew testDebugUnitTest assembleDebug
./gradlew connectedDebugAndroidTest        # plays the labelled clips on a device or emulator
./gradlew assembleDebug -PapiUrl=http://10.0.2.2:3000/   # talk to a server on this computer
```

Engine on its own:

```bash
cmake -S engine -B build -DCMAKE_BUILD_TYPE=Release && cmake --build build
ctest --test-dir build
python engine/tools/compare.py build/nbn_run
```

## Layout

```text
engine/                     C++ engine, unit tests, benchmark
app/src/main/cpp/           JNI bridge
app/src/main/java/com/nothingbutnet/live/
├── engine/                 Kotlin handle on the engine
├── capture/                CameraX, MediaCodec and the aiming magnifier
├── data/                   Room, token store, API, two-way sync
├── domain/                 Session and shot
└── ui/                     home, live, session, settings, sign-in
```

The interface follows the website's "Liquid Glass & Ember" design (`DESIGN_SYSTEM.md`): glass panels over a slow ember background, with type split as on the website: Cal Sans for headings, numbers and buttons, Inter for body text and labels. Both are cut down to Latin, under the licences in `licenses/`.
