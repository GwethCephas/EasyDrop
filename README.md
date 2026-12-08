# EasyDrop

**Share without limits.**

EasyDrop is an offline-first, Android-to-Android file-sharing app. Two devices on the
same local network pair directly with each other — no internet connection, no cloud
upload, no account, and no file-size cap — and transfer files straight over the local
network with resumable, integrity-checked delivery.

<p align="center">
  <img src="docs/screenshots/splash.jpeg" width="200" alt="Splash screen" />
  <img src="docs/screenshots/home.jpeg" width="200" alt="Home screen" />
  <img src="docs/screenshots/nearby-devices.jpeg" width="200" alt="Nearby devices discovery" />
  <img src="docs/screenshots/receive.jpeg" width="200" alt="Receive screen" />
</p>

## What it does

1. **Discover** — one device turns on *Receive*; the other opens *Nearby Devices*,
   which finds it automatically via local network service discovery (NSD/mDNS), or
   lets you enter its IP address manually if discovery doesn't find it.
2. **Pair** — the two devices exchange a PIN-verified handshake to establish a trusted,
   authenticated session. No account, no server, no internet required.
3. **Transfer** — pick one or more files and send. Transfers are chunked, checksummed,
   resumable, and recoverable across app restarts or dropped connections.
4. **Track** — every transfer's progress and history is visible from *Transfer Activity*,
   with pause/resume/cancel controls per file.

## Why it exists

Most "share a file between my own two devices" tools either require both devices to be
signed into the same cloud account, round-trip the file through someone else's server,
or cap file size. EasyDrop skips all of that: if both devices are on the same Wi-Fi
network, the file never leaves the local network.

## Features

- 🔗 **Local-network discovery** — NSD/mDNS-based device discovery, with a manual
  IP-address fallback when discovery doesn't find the other device.
- 🔒 **PIN-verified pairing** — a lightweight challenge/response handshake before any
  file data moves, with a bearer-token-authenticated session for everything after.
- 📦 **Chunked, resumable transfers** — large files are split into configurable chunks;
  an interrupted transfer resumes from the receiver's own authoritative progress, never
  retransmitting data that already landed.
- ✅ **End-to-end integrity verification** — every file is SHA-256 hashed by the sender
  and re-verified by the receiver before it's ever shown as complete.
- 💥 **Crash & restart recovery** — a `TransferReconciler` runs at startup and
  reconciles any in-flight transfer against what's actually on disk, truncating
  uncommitted bytes left behind by a crash and picking the transfer back up safely.
- 📊 **Transfer management UI** — queue multiple files, pause/resume/cancel
  individually, and review full transfer history.
- 🖼️ **Built-in media viewer** — preview received images and videos without leaving
  the app.
- 🌓 **Material 3 design system** — a shared, themeable component library used across
  every screen (light/dark, dynamic color where available).

## Screenshots

| Splash | Home | Nearby Devices | Receive |
|:---:|:---:|:---:|:---:|
| ![Splash](docs/screenshots/splash.jpeg) | ![Home](docs/screenshots/home.jpeg) | ![Nearby Devices](docs/screenshots/nearby-devices.jpeg) | ![Receive](docs/screenshots/receive.jpeg) |

## How a transfer works, under the hood

```
Sender                                   Receiver
  │                                         │
  │  1. NSD discovery / manual IP           │
  │ ───────────────────────────────────────▶│
  │  2. PIN-verified pairing handshake      │
  │ ◀───────────────────────────────────────▶
  │  3. POST /transfer/create (metadata,    │
  │     expected SHA-256, chunk plan)       │
  │ ───────────────────────────────────────▶│  → AWAITING_ACCEPTANCE
  │                                         │     (user taps Accept)
  │  4. GET /transfer/{id}/progress         │
  │     (always receiver-authoritative —    │
  │      the sender never trusts its own    │
  │      last-known offset)                 │
  │ ◀───────────────────────────────────────│
  │  5. PUT /transfer/{id}/chunk/{n} × N    │
  │ ───────────────────────────────────────▶│  write → fsync → commit (in that order)
  │                                         │
  │  6. Final chunk triggers inline         │
  │     SHA-256 verification before ack     │
  │ ◀───────────────────────────────────────│  → COMPLETED / FAILED
```

Two details worth calling out because they're the whole point of a *reliable*
file-sharing app:

- **The receiver is always the source of truth for progress.** A sender resuming an
  interrupted transfer always asks the receiver how much it actually has, rather than
  trusting its own last-known state — this is what makes resume safe across process
  death on either side.
- **Disk writes are ordered to survive a crash.** Every chunk is written to a staging
  file and `fsync`'d *before* the database records it as committed. If the app dies in
  between, `TransferReconciler` finds the mismatch at next startup and trims the
  staging file back down to the last durably-committed offset — so a crash can never
  silently corrupt a file.

## Architecture

EasyDrop is a Gradle multi-module Android project, kept intentionally lean — a new
module is only added when there's a real second consumer for it, not speculatively.

```
EasyDrop/
├── app/                   → navigation, feature screens, DI wiring, foreground service
├── core/
│   ├── designsystem/      → Compose theme + shared components (presentation-only)
│   ├── datastore/         → Preferences DataStore (device identity, display name)
│   ├── network/           → NSD discovery, pairing handshake, embedded Ktor server/client
│   └── transfer/          → the file-transfer engine: state machine, Room persistence,
│                             crash recovery, chunked upload/download routes
```

| Module | Responsibility |
|---|---|
| `:app` | Navigation (type-safe Compose routes), feature screens (`home`, `nearbydevices`, `pairing`, `receive`, `fileselection`, `transfermanager`, `transferdetail`), and the foreground `Service` that keeps a transfer alive while the app is backgrounded. |
| `:core:designsystem` | Theme, spacing, color/shape/type tokens, and shared composables (`ActionCard`, `StatusChip`, `TransferProgressBar`, etc.). Has no dependency on any domain module — purely presentational. |
| `:core:datastore` | Wraps Preferences DataStore behind a repository interface. Owns the device's stable identity (a lazily-generated UUID) used for discovery and pairing. |
| `:core:network` | NSD device discovery, an embedded Ktor (CIO) server + client for the pairing handshake and PIN verification, and the crypto behind it. |
| `:core:transfer` | The transfer engine: `TransferStateMachine` (the single source of truth for valid state transitions), Room-backed persistence, `TransferReconciler` (startup crash recovery), the chunked HTTP routes, and `TransferEngine` — the plain-Kotlin, zero-Android-import orchestrator that drives everything. |

### Transfer state machine

```
QUEUED → CONNECTING → AWAITING_ACCEPTANCE ─┐
                                            ├─→ TRANSFERRING → VERIFYING → COMPLETED
                             (resume) ◀─────┤        │
                        RETRYING ◀─ INTERRUPTED ◀────┤
                             │                        ▼
                             └──────────────────▶ FAILED / CANCELLED
```

Enforced in two places that must stay consistent: in-memory inside `TransferEngine`
for fast-fail during an active session, and inside the Room DAO's transactional update
methods, which re-check the transition against whatever is *actually persisted* —
because after a process death, the database is the only thing that can be trusted.

## Tech stack

- **Language:** [Kotlin](https://kotlinlang.org/) 2.2 (AGP 9's built-in Kotlin support —
  no separate Kotlin Android plugin)
- **UI:** [Jetpack Compose](https://developer.android.com/jetpack/compose) + Material 3,
  type-safe Compose Navigation (`kotlinx.serialization` routes)
- **DI:** [Koin](https://insert-koin.io/) — constructor- and lambda-based modules per
  feature module, wiring verified with `koin-test`
- **Networking:** [Ktor](https://ktor.io/) — an embedded CIO server on each device for
  the pairing handshake and transfer protocol, plus a Ktor client for outbound calls
- **Discovery:** Android `NsdManager` (mDNS/DNS-SD) for local network service discovery
- **Persistence:** [Room](https://developer.android.com/training/data-storage/room) +
  KSP for transfer state, Preferences DataStore for device identity/settings
- **Concurrency:** Kotlin Coroutines + Flow throughout — `TransferEngine` is plain
  Kotlin with zero Android imports, independent of any platform lifecycle
- **Testing:** JUnit4, MockK, Turbine (Flow testing), `kotlinx-coroutines-test`, and
  real-socket integration tests against an embedded Ktor server (not mocked)

## Getting started

### Prerequisites

- Android Studio (current stable) with the Android SDK installed
- JDK 17+ (bundled with recent Android Studio versions)
- Two Android devices (or one device + one emulator) on the **same Wi-Fi network** to
  actually test a transfer end-to-end
- `minSdk 24` (Android 7.0) / `targetSdk 37`

### Build & run

```bash
# clone and enter the project
git clone <this-repo-url>
cd EasyDrop

# assemble a debug APK
./gradlew :app:assembleDebug          # macOS/Linux
gradlew.bat :app:assembleDebug        # Windows

# install straight to a connected device/emulator
./gradlew :app:installDebug
```

Or just open the project in Android Studio and hit Run — it's a standard Gradle
Android project with no extra setup steps.

### Running tests

```bash
./gradlew test                                   # all modules' unit tests
./gradlew :core:transfer:testDebugUnitTest        # just the transfer engine
./gradlew connectedAndroidTest                    # instrumented tests (needs a device/emulator)
./gradlew lint                                    # Android Lint
```

The transfer engine's test suite is the most substantial: it runs real end-to-end
scenarios against an embedded Ktor server rather than mocking the network layer —
including large multi-megabyte transfers, multiple concurrent files, a genuinely
severed-and-reconnected socket, and simulated crash/restart recovery.

## Permissions

| Permission | Why |
|---|---|
| `INTERNET` | Required by `NsdManager` even for purely local discovery (platform requirement, not actually used for internet access) |
| `ACCESS_WIFI_STATE` | Required for local network service discovery |
| `ACCESS_LOCAL_NETWORK` (Android 16+) | Runtime-gated local network access, requested contextually on screens that touch discovery or the local server |

No location, contacts, storage-wide, or internet-browsing permissions are requested.
Files are selected and saved via the system document picker (Storage Access
Framework) — EasyDrop never gets broad filesystem access.

## Known limitations

This is a project under active development, and these are deliberate, accepted gaps
rather than bugs:

- **No transport encryption yet** — file bytes and the session token travel as plain
  HTTP over the local network (same LAN the two devices are already paired on).
- **One paired peer at a time** — a device can exchange multiple files with one paired
  peer, but not pair with a second peer simultaneously.
- **Local Wi-Fi only** — discovery requires both devices on the same multicast-capable
  network; there's no peer-to-peer fallback (e.g. Wi-Fi Direct) yet for when no shared
  router is available.
- **Android-to-Android only, today** — Windows/iOS/macOS/Linux/browser interop is a
  planned future phase; the transfer protocol is already designed to stay independent
  of Android-specific networking APIs in anticipation of this.

## Project status

Core send/receive/discovery/pairing/history functionality works end-to-end today. The
current focus is hardening transfer reliability — checksum verification, resume, and
crash/restart recovery are implemented and covered by integration tests; connection
heartbeat/liveness detection and true cross-device concurrent-peer support are not yet
built. Cross-platform (Windows/iOS/macOS/Linux/browser) support is a deliberately
deferred future phase, not in scope for the current milestone.

## License

No license has been published for this project yet — all rights reserved by the author
unless and until one is added.
