# FocusMatrix

**Flip your phone. Start deep work.**

FocusMatrix is an Android study timer for **CS-4039 Software for Mobile Devices**. You place the phone screen-down on the desk and the focus timer starts on its own. If you pick the phone up or flip it face-up during a session, the sensors notice. The app logs a *distraction* with the sensor readings that triggered it. Sessions, note photos and planned study blocks are stored on the phone first (Room). They sync to the cloud when a network is available (Firebase + Cloudinary).

Kotlin · XML views · Room · Coroutines/Flow · WorkManager · Firebase Auth + Firestore · Retrofit · Glide · `minSdk 26`, `targetSdk 35`

| Home | New session | Active session | History |
|---|---|---|---|
| ![Home](docs/screenshots/home.png) | ![New session](docs/screenshots/new_session.png) | ![Active session](docs/screenshots/active_session.png) | ![History](docs/screenshots/history.png) |

| Stats | Planner | Profile |
|---|---|---|
| ![Stats](docs/screenshots/stats.png) | ![Planner](docs/screenshots/planner.png) | ![Profile](docs/screenshots/profile.png) |

---

## Course requirements → where they are

| Requirement | How FocusMatrix meets it | Code |
|---|---|---|
| **SensorManager: accelerometer Z-axis + proximity** | Accelerometer and proximity are registered in `onResume` and unregistered in `onPause` on the setup screen. During a session a foreground service keeps them running while the screen is off. Motion (gravity removed) comes from a low-pass filter over the accelerometer. | `sensor/FocusSensorMonitor.kt` |
| **Flip screen-down → timer starts automatically** | `FlipDetector` waits until the phone is face-down, covered and still for 1.5 s, then raises `FaceDownStable`, which starts the session. | `sensor/FlipDetector.kt`, `NewSessionActivity.kt` |
| **Pickup / flip face-up during a session → distraction logged in the local DB** | A motion spike, Z rising or proximity going near → far raises `Distracted`. A `DistractionEntity` is written with Z before/after, motion peak and proximity state. The user can tag a reason. | `session/FocusSessionManager.kt`, `DistractionActivity.kt` |
| **User avatars: POST via Retrofit, GET via Glide on login** | The avatar is uploaded as a Retrofit multipart **POST** to Cloudinary, and its URL is saved in the Firestore profile. After signing in (also on a new phone) Glide **GET**s and caches it. | `data/remote/CloudinaryApi.kt`, `ImageUploader.kt`, `ui/PhotoViews.kt` |
| **Session notes: snap photos (POST) → cloud → load (GET) in a searchable history** | Camera/gallery photos are attached on Session Complete and uploaded by the sync worker (POST). Their URLs go into the session's Firestore doc. Glide loads thumbnails in History and Session Detail (GET). History search covers subject, quick note, distraction reason and distraction type ("picked up", "flipped"). | `SessionCompleteActivity.kt`, `data/sync/SyncRepository.kt`, `HistoryActivity.kt` |
| Local persistence | Room v2 (5 tables, exported schemas, `MIGRATION_1_2`) | `data/local/` |
| Offline-first sync | Rows start `PENDING`. `SyncWorker` (WorkManager, network constraint, backoff) uploads them, and `NetworkCallback` triggers a sync on reconnect. | `data/sync/` |
| Notifications | Planner reminders (AlarmManager, exact when allowed); *Streaks & targets*: daily target reached, streak kept, evening streak-at-risk nudge; *Sync alerts*: backed up after reconnect / retry / Sync now, and sync failure; session complete while face-down. Four channels; `POST_NOTIFICATIONS` is requested on Android 13+. | `notify/` |

---

## Architecture

```mermaid
flowchart TB
    subgraph UI["UI (Activities + XML)"]
        A1[Home / History / Stats / Planner / Profile]
        A2[New session · Active · Distraction · Complete]
    end
    subgraph VM["ViewModels (StateFlow)"]
        V[Home · History · Stats · Planner · SessionDetail]
    end
    subgraph Session["Live session"]
        S[FocusSessionService<br/>foreground + wake lock]
        M[FocusSessionManager<br/>timer + checkpoint]
        D[FlipDetector<br/>pure Kotlin state machine]
        SM[FocusSensorMonitor<br/>SensorManager]
    end
    subgraph Data["Data"]
        R[FocusRepository]
        DB[(Room<br/>sessions · distractions · note_photos<br/>planned_blocks · user_profile)]
        SR[SyncRepository]
        W[SyncWorker<br/>WorkManager]
        N[NetworkMonitor<br/>NetworkCallback]
    end
    subgraph Cloud["Cloud"]
        FA[Firebase Auth]
        FS[(Firestore<br/>users/uid/sessions, blocks)]
        CL[(Cloudinary<br/>image upload)]
    end

    A1 --> V --> R
    A2 --> M
    SM --> S --> M --> D
    M --> R --> DB
    R -- "local change" --> W
    N -- "back online" --> W
    W --> SR
    SR -- "push / pull" --> FS
    SR -- "Retrofit POST" --> CL
    A1 -- "Glide GET" --> CL
    A1 --> FA
```

- **Offline-first:** every screen reads Room through Flows, so the app works the same with or without a network. The cloud is only a copy.
- **Manual DI:** `FocusMatrixApp` owns the database, repositories, session manager and network monitor. `AppViewModelFactory` builds ViewModels from them.
- **Session survives rotation and process death:**
  - Session state lives in the app-scoped `FocusSessionManager`, not in an Activity, so rotation doesn't affect it.
  - While a session runs, a small checkpoint is written to SharedPreferences: on every state change and every 5 s.
  - If Android kills the process, the next launch restores the session as **Paused**. Home shows "Session paused · tap to go back", and opening it restarts the sensor service.
- **Testable core:** `FlipDetector`, `FocusScore`, `StatsCalculator`, `HistoryFilter`, `BlockInput` and `ReminderScheduler` timing have no Android dependencies and are unit-tested.

---

## Sensor thresholds

Values come from `FlipDetector.Config`. Gravity reads about +9.8 m/s² on Z when the phone lies face-up and about −9.8 face-down.

| Check | Threshold | Meaning |
|---|---|---|
| Face-down | Z < **−8.5 m/s²** | gravity points out of the screen |
| Covered | proximity **near** | ignored on phones without a proximity sensor (Z-axis only) |
| Still | motion < **1.5 m/s²** (adjustable 0.5–3.0 in Profile → *Pickup sensitivity*) | linear acceleration with gravity removed |
| Auto-start | all three held for **1.5 s** | starts the timer |
| Settle window | spikes ignored for **0.4 s** after landing | putting the phone down isn't a pickup |
| Lifted | Z rises above **−6.0 m/s²** | logged as **Pickup** |
| Flipped | Z above **+3.0 m/s²** | logged as **Flip face-up** |
| Uncovered | proximity near → far | logged as a distraction |

Flipping the phone face-down again resumes the timer, and the time it was away is stored on the distraction.

**Focus score** (0–100):

> score = 100 − 6 × pickups − 1 per 30 s away − 40 × (share of the target not reached)

---

## How sync works

1. Every local write (session, distraction, note photo, block, profile) marks the row `PENDING` and schedules a debounced `SyncWorker`. The worker uses the unique work name `focusmatrix-sync` and needs a connected network.
2. **Push** (the order matters):
   - Note photos and the avatar are uploaded to Cloudinary first, so their URLs can go into Firestore.
   - Then sessions (with their distractions embedded), planned blocks and the profile are written to `users/{uid}/…`.
   - Rows are marked `SYNCED` afterwards.
   - A deleted block whose Firestore copy exists is kept as a hidden tombstone until its Firestore document is deleted.
3. **Pull:**
   - On sign-in (including on a new phone) the user's sessions, blocks and profile are downloaded into Room.
   - Photos that aren't on this phone are shown from their cloud URL.
4. **Reconnect:** a `ConnectivityManager.NetworkCallback` (`NetworkMonitor`) syncs as soon as the phone comes back online. The Home and Profile screens show *Offline · N waiting*.
5. **Result:** when a sync the user is waiting for (back online, a retry, or *Sync now*) uploads something, a *Sync alerts* notification says so. On failure WorkManager retries with backoff up to 5 times; after that a *Sync alerts* notification appears. Both follow the Profile switch.

### Image POST / GET in detail

```
POST https://api.cloudinary.com/v1_1/{cloud_name}/image/upload     (Retrofit, multipart/form-data)
     file=<JPEG, resized to 1600 px, EXIF-rotated>  upload_preset=<unsigned preset>  folder=focusmatrix/<uid>/...
  ←  { "secure_url": "https://res.cloudinary.com/..." }   → saved in Room and Firestore

GET  secure_url (+ a c_fill thumbnail transformation for lists)    (Glide, memory + disk cache)
```

An **unsigned upload preset** is used, so no Cloudinary API secret is ever built into the app.

---

## Setup

### Requirements
- Android Studio (Ladybug or newer), JDK 17+ (JDK 21 used here)
- An emulator or phone running Android 8.0+ (API 26). A real phone is needed to feel the flip; on an emulator, use *Extended controls → Virtual sensors*, or long-press **Pause** in a debug build to simulate a pickup.

### 1. Firebase (Auth + Firestore)
1. Create a project at <https://console.firebase.google.com> and add an Android app with package **`com.focusmatrix.app`**.
2. Download `google-services.json` and put it in `app/` (replace the one in the repo to use your own project).
3. **Authentication → Sign-in method:** enable **Email/Password**.
4. **Firestore Database:** create a database, then set rules so each user can only reach their own data:
   ```
   rules_version = '2';
   service cloud.firestore {
     match /databases/{db}/documents {
       match /users/{uid}/{document=**} {
         allow read, write: if request.auth != null && request.auth.uid == uid;
       }
     }
   }
   ```
5. Recommended: in Google Cloud Console → *APIs & Services → Credentials*, restrict the Android API key to the Identity Toolkit, Token Service and Cloud Firestore APIs, and to the app's package name and SHA-1.

> The Firebase API key in `google-services.json` identifies the project; it isn't a secret. Access is controlled by the Auth + Firestore rules above. Real secrets never go in git (next step).

### 2. Cloudinary (image uploads)
1. Create a free account at <https://cloudinary.com> and note your **cloud name**.
2. *Settings → Upload → Upload presets → Add*: set **Signing mode: Unsigned** and save the preset name.
3. Add both to **`local.properties`** in the project root. This file is git-ignored:
   ```properties
   cloudinary.cloudName=<your cloud name>
   cloudinary.uploadPreset=<your unsigned preset>
   ```
   They're compiled into `BuildConfig`. Without them the app still works; photos simply stay on the phone.

### 3. Build and run
```bash
./gradlew assembleDebug                 # build the APK
./gradlew testDebugUnitTest             # JVM unit tests
./gradlew connectedDebugAndroidTest     # instrumented Room tests (needs a running emulator/phone)
```
Or open the folder in Android Studio and press **Run**. In a debug build, signing in to an empty account offers to load about two weeks of sample sessions, so every screen has something to show. Release builds never do this.

### What stays out of git
`local.properties` (SDK path, Cloudinary settings, any test-account details) and build outputs are git-ignored. No passwords, API secrets or tokens are committed.

---

## Tests

| Suite | Type | Covers |
|---|---|---|
| `FlipDetectorTest` | unit | face-down hold time, proximity rules, no-proximity fallback, settle window, pickup vs flip, resume |
| `FocusScoreTest` | unit | pickup and away penalties, shortfall, clamping, label bands |
| `HistoryFilterTest` | unit | subject / date range / rating filters and how they combine |
| `StatsCalculatorTest` | unit | streaks, totals, weekly bars, subject shares, best time window |
| `AchievementsTest` | unit | daily-target-reached and streak-kept rules |
| `PlannerLogicTest` | unit | block validation, default start time, reminder timing, streak check, "why you picked up" counts |
| `FirestoreMappersTest` | unit | Room ↔ Firestore mapping, profile merge, photo URLs, email validation |
| `ImageHelpersTest` | unit | Cloudinary thumbnail URLs, image down-scaling maths |
| `FocusDatabaseTest` | **instrumented (Room)** | summary counts and search, pending-sync count, block soft/hard delete, v1→v2 migration, restoring a session after process death, dropping unfinished sessions that can't be resumed |

---

## Screens

1. **Sign in** – email/password (Firebase Auth), create account, password reset.
2. **Home** – today's deep work, sessions, pickups, progress to the daily target (tap *Change* to set it), streak, average rating, next planned block, sync status. Shows a running or paused session.
3. **New session** – subject (presets or **+ Add**), length, live sensor check; starts on its own when flipped face-down.
4. **Active session** – timer ring, pickup count, live Z and proximity, pause / resume / end.
5. **Distraction detected** – the sensor readings that triggered it, optional reason, time away; closes itself when the phone is face-down again.
6. **Session complete** – focus score, pickup timeline, note photos (camera/gallery) and a quick note.
7. **History** – search plus Subject / Date / Rating filters, grouped by day.
8. **Session detail** – stats, note photos (full screen), distraction log.
9. **Stats** – Week / Month / All time, bar chart, change vs previous period, best time of day, subject split, "why you picked up".
10. **Planner** – 3-week day strip, add/edit/delete blocks, reminder bell, start a block directly.
11. **Profile** – avatar upload, sync status and *Sync now*, auto-sync, notification switches, pickup sensitivity, sign out.
