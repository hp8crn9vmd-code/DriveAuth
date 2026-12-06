# Functional specification, v0.1 (clean-room)

This document describes **what** the new app does, in our own words. It is based on observed behaviour of the
reference apps and on public or licensed sources. It contains no code and no copied text from the reference apps.
Implementation is written from this document only.

- License of the new app: **AGPL-3.0-or-later**. Third-party code allowed: AGPL-3.0, GPL-3.0, Apache-2.0, MIT,
  BSD, with attribution kept in `NOTICE`.
- Never included: CarPlay (iPhone impersonation, MFi), HiCar authentication, Android Auto certificates or any
  vendor key. Also never included: code or assets from unlicensed sources.
- UI language: English only.
- Platform: Android 11+ (API 30), target the latest SDK. Kotlin, Jetpack Compose for phone UI, Views or Compose for
  the car screen.

## 1. Product overview

The phone becomes the car's computer. The app runs a **virtual desktop** on the phone and shows it on the car's
head unit (HU) over whichever projection protocol the car supports. A built-in **car launcher** runs on that
desktop: dock, app windows, split screen, widgets, music, OBD readings, notifications and calls. Apps on the
desktop are ordinary Android apps from the phone.

Modules:

| # | Module | Section |
|---|---|---|
| M1 | Link layer (USB accessory, Wi-Fi, TCP) | 2 |
| M2 | CarLife protocol | 3 |
| M3 | Virtual desktop and privileges | 4 |
| M4 | Video pipeline | 5 |
| M5 | Audio pipeline and A/V sync | 6 |
| M6 | Input (touch, keys, knob) | 7 |
| M7 | HU features: notifications, calls, cluster, phone curtain | 8 |
| M8 | Car launcher | 9 |
| M9 | OBD-II | 10 |
| M10 | Other protocols: ICCOA, Carbit, Android Auto (phone side) | 11 |
| M11 | Car profiles and quirks | 12 |
| M12 | Diagnostics, updates, settings | 13 |

## 2. M1: Link layer

- **USB accessory (AOA).** Open the accessory the HU presents, detect permission and attach/detach, and retry while
  the HU is not yet reading. A single writer thread per link. Writes carry a timestamp so the app can measure a
  stalled HU ("link weak").
- **Wi-Fi.** For wireless CarLife: join the HU's network or host a hotspot, then accept the HU's TCP channels.
  Multi-socket mode (one socket per channel) and single-stream mode are both supported.
- **Send queue.** One prioritised queue per link with byte and packet limits per class:
  - control, highest;
  - audio: about 64 packets or 75 KB, stale audio dropped after a deadline;
  - video: up to about 180 frames or 12 MB, oldest dropped first and never a key frame's dependants alone.
- **Health metrics:** queue age, write age, drain rate, heartbeat count, endpoint loss. They are exposed to the
  bitrate and fps controllers (5.4).

## 3. M2: CarLife protocol

- Handshake: protocol version, phone info, HU info, statistics (channel id), feature config, module status.
- **Video init.** The HU's requested size and fps are read. The answer follows 5.1. A repeated init answers with the
  size already chosen and does not rebuild the display.
- Heartbeat, including the pause variant some HUs need. Foreground and background commands. Key frame on request.
- Channels: control, video, media audio, TTS or navigation audio, VR or microphone, touch, and car data where
  offered.
- Media metadata, progress, cover art. Navigation turn info for the instrument cluster.
- Content encryption is optional and used only when the HU lists it. Implement it later, from public documentation.

## 4. M3: Virtual desktop and privileges

- **Desktop.** A trusted virtual display sized by 5.1 runs the launcher (M8) as its home. Apps launch onto it. IME
  works on it. Each launcher app window is a child virtual display embedded in the launcher (see 9.2).
- **Privileges.** The display, input injection and task inspection need shell-level rights. Ways to get them, in
  order of preference:
  1. **Wireless debugging on the phone itself.** The app pairs with the phone's own ADB service (pairing code), then
     starts a privileged helper with `app_process`. No computer needed.
  2. Shizuku.
  3. ADB from a computer (one command, shown in the app).
- **Helper process.** It runs in a separate process. It owns displays and injects input, with strict caller checks.
  It survives one car disconnect so windows can be kept (4.3).
- **Android 17.** Use the VirtualDeviceManager path through the shell helper, with a display pool and recovery when
  the helper or VDM resets.
- **Keep windows across a disconnect.** App and navigator displays detach from their Surface and are kept for 10
  minutes, then re-attached on reconnect. They are released first when memory is low.
- **Recovery.** A desktop lost mid-session is rebuilt without restarting apps where possible. Slow framework polls
  must never block input.

## 5. M4: Video pipeline

1. **Size.** "Desktop size" is its own setting:
   - **Auto** (default) uses the size the HU asks for, within encoder limits, and portrait if the HU asks portrait;
   - fixed choices: 800×480, 1024×768, 1280×720, 1600×900, 1920×720, 1920×1080, 2560×1440, 3840×2160, portrait
     720×1280 up to 2160×3840, and custom.
   - Per-car rules may override Auto (section 12).
2. **Encoding.** H.264 hardware encoder fed by the display Surface. SPS and PPS go with every key frame (configurable
   per HU). Key frame on request, with a retry timer. Profile and level are chosen from what the encoder supports.
   Limited-range output is optional (per car).
3. **Frame rate.** Target fps from the setting (Auto = HU's request, capped at 30 or 60). It is capped by thermal
   state and by congestion. A pacer emits frames at a steady cadence; idle desktop frames repeat at a low rate to
   keep the HU fed.
4. **Rate control.**
   - Bitrate floor 0.8 Mbit/s, ceiling 8 Mbit/s, plus per-HU ceilings (section 12). Poll every 100 ms.
   - Lower when the video backlog stays above about 300 ms. Step down at most once per second, and rise slowly when
     clear.
   - Frame-rate steps 10/15/20/24/30/45/60 under congestion.
5. **Thermal.** Read the phone's thermal status and headroom. Reduce fps or bitrate step by step and show it in
   diagnostics.

## 6. M5: Audio pipeline and A/V sync

- **Capture.** Desktop apps' playback is captured with the privileged playback-capture path. Streams are mixed per
  usage (music, navigation prompt, assistant) with interruption rules: navigation ducks music, and a call stops
  media. Music runs at 48 kHz stereo.
- **TTS or navigation prompts.** A short pre-roll (about 400 ms) of silence before the first chunk, so the HU opens
  its channel in time. Media resumes about 300 ms after a prompt.
- **A/V timeline.** Audio is delayed to match the video's real delivery delay, measured from steady delivery, with
  about 150 ms slack. Audio older than its deadline is dropped instead of played late.
- **Per-car timing offset.** A user offset from −2000 to +2000 ms, stored per car (manufacturer and model) and per
  route. Later: automatic calibration with a test tone and the microphone.
- **Microphone.** HU microphone audio goes to the phone (voice assistant, calls) when the HU offers it.

## 7. M6: Input

- **Touch.** Multi-touch, mapped from HU frame coordinates to the desktop. Down, move and up are validated. If the
  phone screen is off, wake it or route the input through a virtual touchscreen so it is not dropped.
- **Keys.** Steering-wheel and HU keys map to Back, Home, media keys, call and end-call, and search or voice.
- **Knob.** Rotation moves the launcher's focus. On other apps it sends D-pad up and down. Press = Enter.

## 8. M7: HU features

- **Notifications on the car screen.** A notification listener. A shade with the list, a short pop-up of new
  notifications, action buttons and dismiss. Per-app filtering.
- **Calls.** Incoming call card with answer and decline, call controls, and audio routed by Bluetooth SCO or the
  projection link.
- **Instrument cluster.** Turn-by-turn guidance from the active navigation app goes to the HU's cluster when the HU
  supports it. Media metadata goes there too.
- **Phone curtain.** While projecting, the phone screen dims or shows a black curtain after a timeout, to save
  battery and heat. Touch wakes it.

## 9. M8: Car launcher

1. **Home.** A clock and status strip, a dock (any of the 4 edges), pages (home plus a second page), app windows
   and widgets (music, weather, OBD, contacts, Android widgets).
2. **Windows.** Up to two app windows side by side or stacked, with an adjustable split ratio. Single full-screen
   mode. Extra floating windows. Each window is a child display. Apps keep their state when switching.
3. **Dock settings.** Edge, auto-hide with delay, transparency, icon size, and status, clock and network visible.
4. **Look.** Light, dark or automatic theme (by schedule, sunset or headlights when known), corner radius, wallpaper
   style, dimmer, icon packs, fade edges.
5. **Music widget.** Several styles, artwork, tap to open, auto-hiding controls, track pop-up, resume on start,
   wait for internet, Bluetooth or radio source.
6. **All apps.** Grid with columns, rows and sizes, categories and sort, hidden apps.
7. **Startup.** Which screen or app opens on connect.
8. **Voice button.** Opens the chosen assistant. Music and navigation apps can be picked for voice.
9. **Speed.** Current speed from navigation or OBD, and a warning above the limit by a margin.
10. **Screensaver** after idle minutes.

## 10. M9: OBD-II

- Adapters: ELM327 and STN-compatible, over Bluetooth SPP, Wi-Fi or USB serial. Protocol auto-detect, long
  responses, and a safe mode.
- Live sensors (standard PIDs plus user PIDs) shown as a widget with selectable cells and order.
- Fuel consumption from MAF or MAP with engine data (fuel type, cylinders, AFR, injector flow), trip counters.
- Battery monitor: voltage, ignition detection, stop and wake thresholds.

## 11. M10: Other protocols

Each comes from a licensed open-source implementation, reviewed before use, or from public documentation.

- **ICCOA CarLink.** References: OpenCarLink (Apache-2.0), MiAuto (AGPL-3.0), aionlink-open (GPL-3.0). Routes:
  USB, AP and direct Wi-Fi.
- **Carbit.** Reference: OpenCarLink (Apache-2.0), after review.
- **Android Auto, phone side.** Our own implementation of the protocol, without Google certificates. Feasibility is
  checked first.
- **Not included:** CarPlay, HiCar. WeLink and Erya stay out until a licensed source exists.

## 12. M11: Car profiles and quirks

- A profile = a matcher (HU channel id, HU info, requested size, transport) plus settings: desktop size rule, fps,
  bitrate ceiling, limited range, heartbeat variant, audio offset, key mapping.
- Profiles start from evidence only: logs or photos from real cars. Examples known now:
  - Honda e:NS1: asks 1024×768, Auto fills the window;
  - Honda CR-V 2026 on cable: 1920×720 for a 1024×768 request;
  - Mobis CCNC: 20 fps, 3.84 Mbit/s;
  - Mazda channel 20622111, VW and Pioneer bitrate ceilings.
- The user can pick a car by name. Automatic matching is used when the matcher is unambiguous.

## 13. M12: Diagnostics, updates, settings

- **Session log** in English, with a machine-readable metrics line per event and a summary per session. Export or
  share on request. Nothing leaves the phone without the user's action.
- **Live diagnostics screen:** link, video (requested and applied size, fps, bitrate, backlog), audio, thermal,
  privileges.
- **Self-update** from GitHub releases, with a signature check. Optional beta channel.
- **Settings** stored in one versioned schema with migrations.
- **Activation wizard:** 3 steps, a clear status, and a fix for each failure reason.

## 14. Milestones

1. **Skeleton:** repo, CI, AGPL license, app shell, logging.
2. **M1 + M2 + M4 minimal:** CarLife over USB showing a virtual desktop, using privileges from wireless debugging.
3. **M6 + M5:** touch, keys, music audio, A/V sync.
4. **M8 v1:** launcher with dock, windows, music widget.
5. **M7:** notifications, calls, curtain, cluster.
6. **Wi-Fi CarLife, Android 17 VDM path, recovery.**
7. **M9 OBD.**
8. **M10:** ICCOA, then Carbit.
9. **Car profiles from tester logs**, and polish.
