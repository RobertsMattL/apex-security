# Apex Security — Self-Hosted Security Camera System

A self-hosted security camera server and Android app built on top of [tacticalRtsp](vendor/tacticalRtsp) (git submodule).

## Quick install

```bash
curl -fsSL https://raw.githubusercontent.com/RobertsMattL/apex-security/main/install.sh | bash
```

On the Mac that will host the server (see [Requirements](#requirements)), run the line above. It needs Homebrew. `install.sh` does steps 1–5 of [Setup](#setup):
- installs node, ffmpeg, mediamtx and python@3.12 with Homebrew;
- clones to `~/apex-security` with the submodule (set `APEX_DIR` to clone somewhere else);
- creates the detector's Python environment and writes `.env`;
- installs the server's packages and starts the server;
- asks for the admin username and password and creates that account. Set `APEX_ADMIN_USER` and `APEX_ADMIN_PASS` to skip the prompt.

Set `APEX_NO_START=1` to install without starting the server. Running it again updates the install. From an existing clone, run `./install.sh`. After it finishes, install the Android app ([download the APK](https://github.com/RobertsMattL/apex-security/releases/latest), or see [step 7](#7-android-app)) and add your cameras.

## How it works

```
RTSP camera ──> MediaMTX (tacticalRtsp's streaming layer, managed by the server)
                  │  path cam_<id>, auto-reconnect, fan-out
                  ├──> detector/worker.py ─ tacticalRtsp yolo/: YOLO + BoT-SORT re-ID + overlay
                  │        │  JSON lines: detections, snapshots (JPEG with HUD overlay)
                  │        ▼
                  │    Event Manager (threshold, clip/cooldown, notify once per track) ──> SQLite + data/events/*.jpg
                  │        │  ffmpeg stream-copies a clip from MediaMTX ──> data/events/*.mp4
                  │        ▼
                  │    Notification Service (per-device delivery, retries w/ backoff, receipts)
                  │        ▼
                  │    WebSocket Gateway  ──────────────>  Android app  ── ack / read ──┐
                  │                                                                     │
                  └──> Android live view (RTSP, short-lived stream token) <─────────────┘
```

## Screenshots

### Web console

The server also hosts a web console at `http://<server>:8780/`. These screenshots show it running against the [test cameras](#try-it-without-a-camera), which loop photos of a front yard, a backyard and a street at night.

**Dashboard:** camera status, detector state and recent detections.

![Dashboard](docs/screenshots/dashboard.png)

**Live wall:** every camera at once.

![Live wall](docs/screenshots/live.png)

**Camera:** live view, per-class detection listeners (threshold, clip length, notifications) and link telemetry.

![Camera](docs/screenshots/camera.png)

**Event:** the recorded clip and detection frame for one detection.

![Event](docs/screenshots/event.png)

**Add camera:** connection test before a camera is saved.

![Add camera](docs/screenshots/add-camera.png)

### Android app

The same server, in the Android app ([download the APK](https://github.com/RobertsMattL/apex-security/releases/latest)): the dashboard, a camera's live view with its detection settings, the alert inbox, and one alert's recorded clip.

<p>
  <img src="docs/screenshots/android/dashboard.png" width="24%" alt="Android dashboard">
  <img src="docs/screenshots/android/camera.png" width="24%" alt="Android live camera view">
  <img src="docs/screenshots/android/alerts.png" width="24%" alt="Android alerts">
  <img src="docs/screenshots/android/event.png" width="24%" alt="Android event clip">
</p>

Camera photos from Wikimedia Commons: [Burthe Street, New Orleans – Mailman](https://commons.wikimedia.org/wiki/File:Burthe_Street,_New_Orleans_15_Feb_2023_-_Mailman.jpg) by Infrogmation of New Orleans ([CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0)); [My dog in the backyard](https://commons.wikimedia.org/wiki/File:My_dog_in_the_backyard.jpg) by St.ChromaLover15 ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0)); [A quiet residential street at night](https://commons.wikimedia.org/wiki/File:DSC_8327_A_quiet_residential_street_at_night_softly_lit_by_a_bright_streetlamp_as_a_lone_pedestrian_crosses_the_road_near_parked_scooters_and_small_homes.jpg) by PattayaPatrol ([CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0)). Cropped, with a lens and night-mode effect added; a For Sale sign is painted out of the first.

## What is reused from tacticalRtsp (unmodified)

| tacticalRtsp | Used for |
|---|---|
| MediaMTX (`pi/mediamtx.yml` approach) | The server runs its own MediaMTX and drives it through the MediaMTX API: one path per camera, automatic source reconnection, fan-out to every viewer and the detector. |
| `yolo/stream.py` `LatestFrame`, `detect()` | Imported by `detector/worker.py`: drop-stale RTSP reader and YOLO + tracker call. |
| `yolo/botsort_reid.yaml`, `reid_fast.py`, `tracks.py` | BoT-SORT with re-identification and voted class labels: each tracked object fires at most one event. The worker scales `track_buffer` to its sample rate. |
| `yolo/overlay.py` | Brackets, labels and HUD drawn on each event's captured frame. |
| `yolo/.venv`, `yolo11s.pt` | The detector runs on tacticalRtsp's Python environment (`DETECTOR_PYTHON`). |

To pick up tacticalRtsp updates: `git submodule update --remote vendor/tacticalRtsp`.

## Layout

```
server/      Node 22 + TypeScript backend
  src/rtsp/RtspAdapter.ts     MediaMTX lifecycle, paths via API, reader auth hook
  src/cameras/CameraManager.ts        camera CRUD, encrypted credentials, ffprobe test, status
  src/detection/                      DetectionEngine, SidecarDetector, listener registry (person, animal)
  src/events/EventManager.ts          thresholds, clip/cooldown windows, notify-once per track, frame capture
  src/events/ClipRecorder.ts          per-event MP4 clip (ffmpeg stream copy from MediaMTX, no re-encode)
  src/notifications/                  NotificationService: delivery state machine + retries
  src/ws/Gateway.ts                   authenticated WebSocket, heartbeats, receipts
  src/api/routes.ts                   REST API, signed image + clip URLs (clips support Range), stream tokens
  src/db/database.ts                  SQLite (node:sqlite) + migrations
  test/                               vitest: auth, de-dup/cooldown, delivery/retry/ack/read, restart survival
detector/worker.py                    detection sidecar (one process per camera)
android/                              Kotlin + Jetpack Compose app
scripts/fake-camera.sh                simulated IP cameras (MediaMTX + looped clips, with RTSP auth)
scripts/make-test-media.sh            builds test clips with people / animals
scripts/release-android.sh            signed release APK -> GitHub release
```

## Setup

### Requirements

- **At least one IP camera that supports RTSP.** [This camera](https://www.amazon.com/dp/B0DKLSM8JB) is a good option. No camera yet? `scripts/fake-camera.sh` simulates three (see the end of this section).
- **A computer on the cameras' local network (LAN) to host the server.** It stays on to record and send alerts. The installer supports macOS with [Homebrew](https://brew.sh). Apple Silicon is recommended: detection runs on the GPU.
- Several GB of free disk space, for PyTorch and the YOLO model plus event clips and snapshots.
- **An Android phone** (Android 8.0 or newer) for the app. The browser console at `http://<server>:8780` works without it.
- The phone must be able to reach the server: the same network, or a VPN both are on.

### Quick install

See [Quick install](#quick-install) at the top. The numbered steps below do the same thing by hand.

### 1. Prerequisites (server machine, macOS)

- Node.js 22.13 or newer
- `ffmpeg` / `ffprobe` and `mediamtx`
- Python 3 for the detector (it needs PyTorch, so use a Python version PyTorch supports)

```bash
brew install node@22 ffmpeg mediamtx
```

### 2. Clone with the submodule

```bash
git clone --recurse-submodules https://github.com/RobertsMattL/apex-security.git
cd apex-security
# or, in an existing clone:
git submodule update --init
```

### 3. Detector environment

The detector runs on tacticalRtsp's YOLO code, which needs its own Python venv. The submodule ships without one:

```bash
python3 -m venv vendor/tacticalRtsp/yolo/.venv
vendor/tacticalRtsp/yolo/.venv/bin/pip install -r vendor/tacticalRtsp/yolo/requirements.txt
```

If you already have a tacticalRtsp checkout with a working venv, you can point at that one instead (step 4).

### 4. Configure

```bash
cp .env.example .env
```

Then edit `.env`:

- **`DETECTOR_PYTHON`**: the venv's Python, e.g. `vendor/tacticalRtsp/yolo/.venv/bin/python` as an absolute path. If you leave it unset, the server uses that venv by default. The example file points at another machine's paths: change or remove them.
- **`DETECTOR_MODEL`**: the YOLO weights file. If unset, it defaults to `yolo11s.pt`.
- **`PUBLIC_HOST`** (optional): the address phones use to reach this machine. Set it if the address in the RTSP URLs the server hands out is wrong.
- Leave the ports at their defaults unless something else is using them. Set `DETECTOR_ENABLED=false` to run without detection.

Values already set in the environment override `.env`.

### 5. Start the server

```bash
cd server
npm install
npm run dev        # restarts on code changes
```

The server listens on `:8780` (HTTP + WebSocket `/ws`) and starts MediaMTX on RTSP `:8564`, with its API on `127.0.0.1:9987`. These defaults avoid tacticalRtsp's own MediaMTX ports (8554/9997), so both can run at once. The browser console is served at `http://<host>:8780/`.

To keep it running in the background (restarts on exit, logs to `data/server.log`):

```bash
nohup scripts/run-server.sh >/dev/null 2>&1 &
# stop:  pkill -f run-server.sh; pkill -f "tsx src/index.ts"
```

Start it from a terminal, not directly from launchd. macOS grants Local Network access (needed to reach cameras on the LAN) to the terminal app, and a process launchd starts directly doesn't get it.

### 6. Start at login (optional)

`scripts/start-server.command` starts `run-server.sh` unless it is already running. To run it at login through iTerm, save the following as `~/Library/LaunchAgents/com.apexsecurity.server.plist`, replacing `/path/to/apex-security` with your clone's location:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key><string>com.apexsecurity.server</string>
  <key>ProgramArguments</key>
  <array>
    <string>/usr/bin/open</string><string>-g</string><string>-a</string><string>iTerm</string>
    <string>/path/to/apex-security/scripts/start-server.command</string>
  </array>
  <key>RunAtLoad</key><true/>
  <key>StandardErrorPath</key><string>/path/to/apex-security/data/launchagent.log</string>
</dict>
</plist>
```

```bash
launchctl load ~/Library/LaunchAgents/com.apexsecurity.server.plist
```

### 7. Android app

**Download:** get `apex-security-<version>.apk` from the [latest release](https://github.com/RobertsMattL/apex-security/releases/latest) and open it on the phone (Android 8.0 or later). Android asks you to allow installs from your browser or file manager the first time. On the sign-in screen, enter the server's address, for example `http://192.168.1.20:8780`.

**Build it yourself:** you need JDK 17 or newer and the Android SDK. Point the build at the SDK with `ANDROID_HOME`, or with `sdk.dir=...` in `android/local.properties`.

```bash
cd android
./gradlew assembleDebug -PapexServerUrl=http://<server-address>:8780
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`-PapexServerUrl` pre-fills the address on the sign-in screen; without it the field starts empty. You can always edit the address on the sign-in screen.

**Publish a release:** `scripts/release-android.sh` builds the signed release APK and attaches it to a GitHub release tagged `v<versionName>`. It reads the signing key's location and password from `~/.apex-security/signing.properties` (or the file named by `APEX_SIGNING`). Keep that key: Android only installs updates signed with the same one.

If the server is only reachable over a VPN, the app shows a **VPN NOT RUNNING** banner while the VPN is off. Its **Open VPN** button opens the phone's VPN settings.

### 8. First run

The quick installer already created the admin account; just sign in. After a manual setup, open the app, enter `http://<server-address>:8780`, tap **Probe**, then create the admin account. Or use curl:

```bash
curl -XPOST localhost:8780/api/setup -H 'content-type: application/json' -d '{"username":"admin","password":"..."}'
```

### Try it without a camera

```bash
scripts/fake-camera.sh   # rtsp://cam:camPass1@127.0.0.1:8654/frontyard, /backyard and /street
```

Then add those URLs as cameras in the app. The front yard and street clips have a person; the backyard clip has a dog (enable animal detection on it).

## Event clips and cooldown

Each detection listener (per camera, per kind) has one **clip / cooldown** setting, 10 s by default (0–300 s through the API; the apps' sliders go to 120 s):

- When an event fires, the server records that many seconds of video from the camera's MediaMTX path. ffmpeg stream-copies it into an MP4 with `+faststart`, with no re-encode.
- Until the clip ends, no new event of that kind fires on that camera. Then detection resumes.
- If the same tracked object is still in view, it fires a follow-up event and clip. A long visit is covered back to back, but only the first event for a tracked object sends a notification.
- The clip's state is `recording`, then `ready` or `failed`. The server broadcasts `event.clip` over the WebSocket when the clip finishes.
- Clips are served from `GET /api/clips/:eventId` through signed, expiring URLs (`clipUrl` on the event), with HTTP Range support.
- Deleting an event deletes its clip, and stops the recording if it is still running.
- Setting 0 records no clip and disables the cooldown.

## Resource use

- **Detector input:** ffmpeg decodes each camera on the GPU (VideoToolbox), drops frames down to `DETECTOR_FPS` (default 5) and scales them to `DETECTOR_WIDTH` (default 1280) on the GPU. Python only ever sees about five 720p frames a second. If GPU scaling fails for a stream, the worker falls back to CPU scaling. `DETECT_DECODER=opencv` switches back to tacticalRtsp's `LatestFrame`, which decodes every full-resolution frame on the CPU.
- **Media and Spotlight:** event frames and clips live in `data/events.noindex/`, so macOS Spotlight doesn't index every file as it is written. An existing `data/events/` folder is moved there once, on startup.
- **Clips** are stream copies, so they need no re-encode.

## Notification reliability

- Every detection notification has a UUID and one `deliveries` row per registered device (`pending → delivered → received → read`, or `expired` after 7 days).
- **delivered**: written to the device's socket. **received**: the device acked it, which the app does after saving it locally. **read**: the user opened it. Read state syncs to the user's other devices.
- Unacked deliveries are resent with exponential backoff (2 s, 4 s … capped at 5 min) while the device is connected. Everything un-acked is flushed when a device reconnects. State lives in SQLite, so restarts lose nothing.
- The app keys its inbox on the notification id, so redeliveries never duplicate in the UI.
- WebSocket messages carry a signed, expiring image URL (`/api/images/:eventId?exp&sig`), never image bytes.

## Security

- All REST, WebSocket, image and stream access is authenticated: JWT access tokens (15 min) plus rotating per-device refresh tokens, and a login rate limit.
- Camera credentials are encrypted at rest (AES-256-GCM, key in `data/secret.key`). They're never returned by the API and are only ever sent to MediaMTX over localhost.
- Live view: the app asks for a 10-minute stream token and uses it as the RTSP password against the server's MediaMTX. MediaMTX calls back to the server (`authMethod: http`) to validate it. Tokens are bound to one camera, and are kept short (~35 chars) because many RTSP clients truncate long passwords.
- TLS: set `TLS_CERT`/`TLS_KEY` to serve HTTPS/WSS. Plain HTTP is meant for a trusted LAN only.

## Tests

```bash
cd server && npm test
```
