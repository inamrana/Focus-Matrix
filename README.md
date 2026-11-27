# FocusMatrix - Mobile Application (SMD Project)

FocusMatrix is a dark-mode productivity and study focus tracking app designed for **Software for Mobile Devices (CS-4039 / SMD)**. It utilizes the device's hardware sensors (Accelerometer Z-axis, Proximity Sensor, Linear Acceleration) to implement a **Flip-to-Focus** deep study workflow.

---

## 📱 Implemented Screens & Navigation Flow

This submission provides the complete frontend UI with seamless screen-to-screen navigation:

1. **`SignInActivity` (01 Sign In)**
   - App icon & headline: *"Flip your phone. Start deep work."*
   - Student email (`student@nu.edu.pk`) & password fields with icons.
   - **"Sign in"** & **"Create account"** buttons $\rightarrow$ Navigates to **Home Screen**.
   - Offline status pill: *"Works offline · syncs when you reconnect"*.

2. **`HomeActivity` (02 Home Screen)**
   - Header with date, *"Good evening"*, and *"Synced"* status indicator.
   - **Hero Tile ("Flip to Focus")** $\rightarrow$ Click card or *"Start a session"* button $\rightarrow$ Navigates to **New Session Screen**.
   - Today's metrics (2h 15m deep work, progress bar, 4 pickups, 6-day streak, 84 rating).
   - **Upcoming Schedule Card** $\rightarrow$ Click card $\rightarrow$ Navigates to **Planner Screen**.
   - **Bottom Navigation Bar**: One-tap switching between **Home**, **History**, **Stats**, and **Profile**.

3. **`NewSessionActivity` (03 Flip-to-Focus Setup)**
   - Subject selection chips (*CS-4039 Mobile*, *DSA*, *Calculus*, *+ Add*).
   - Target duration selector (*25 min*, *50 min*, *90 min*).
   - Animated flip phone guide card with live sensor telemetry check.
   - **"Start manually instead"** button $\rightarrow$ Navigates to **Active Session Screen**.

4. **`ActiveSessionActivity` (04 Active Session)**
   - Top status pill: *"• Face-down · locked in"*.
   - Large circular countdown timer gauge (`32:14` of `50:00`).
   - Live telemetry chips: Pickup counter, Z-accel, proximity status.
   - **"Simulate Pickup"** button $\rightarrow$ Navigates to **Distraction Detected Screen**.
   - **"End session"** button $\rightarrow$ Navigates to **Session Complete Screen**.

5. **`DistractionActivity` (05 Distraction Detected)**
   - Amber warning card: *"Phone picked up · Logged as distraction #2"*.
   - Sensor breakdown showing trigger values (Z-axis flip, motion spike, proximity uncover).
   - Optional distraction reason chips (*Notification*, *Call*, *Looked something up*, *Other*).
   - **"Resume session"** button $\rightarrow$ Resumes back to **Active Session**.
   - **"End session"** button $\rightarrow$ Navigates to **Session Complete Screen**.

6. **`SessionCompleteActivity` (06 Session Complete)**
   - Circular score badge displaying focus score (`86` - *"Strong session"*).
   - Session timeline bar with logged pickup timestamps.
   - Snap Your Notes section with paper-like note card and quick text input.
   - **"Save session"** button $\rightarrow$ Navigates to **Session Detail Screen**.

7. **`HistoryActivity` (07 History Screen)**
   - Search bar and time/subject filter chips.
   - Date-grouped session cards (*Today*, *Thu 13 Nov*).
   - Tapping any session card $\rightarrow$ Navigates to **Session Detail Screen**.
   - Persistent Bottom Navigation.

8. **`SessionDetailActivity` (08 Session Detail Screen)**
   - Metric cards: Focus Score (86), Deep Work Duration (50m), Pickups (2).
   - Paper note preview with lecture notes and cloud sync status.
   - Detailed distraction logs with exact timestamps and sensor triggers.

9. **`StatsActivity` (09 Analytics & Stats Screen)**
   - Time range selector (*Days*, *Week*, *Month*, *All time*).
   - Weekly deep focus total (11h 50m) with 7-day vertical bar chart visualization.
   - Metric cards: Average pickups (1.8/session) and best focus window (4–6 PM).
   - Subject distribution bar (CS-4039 Mobile 62%, DSA 27%, Calculus 11%).
   - Persistent Bottom Navigation.

10. **`PlannerActivity` (10 Planned Blocks)**
    - Horizontal calendar strip with current day highlighted.
    - Smart notification banner advising upcoming study block.
    - List of scheduled blocks with reminder bells.
    - **"Start session now"** button $\rightarrow$ Directly launches **New Session Screen**.

11. **`ProfileActivity` (11 Profile & Settings Screen)**
    - User profile card: Inam ul Haq (`inam@giki.edu.pk`) with *"Pro member"* badge.
    - Cloud sync settings with manual *"Sync now"* button.
    - Notification preferences toggles.
    - Pickup sensitivity threshold slider.
    - **"Sign out"** button $\rightarrow$ Returns to **Sign In Screen**.
    - Persistent Bottom Navigation.

---

## 🎨 Theme & Visual Design
- **Theme**: Material 3 Dark (`Theme.Material3.Dark.NoActionBar`)
- **Background**: `#0F1115` (Deep Slate Black)
- **Surfaces & Cards**: `#181B20` and `#22262E`
- **Primary Accent**: `#7B8CFF` (Lavender / Periwinkle)
- **Warning Accent**: `#FFA726` (Amber / Orange)
- **Positive Accent**: `#2ED573` (Mint Green)
- **Note Paper Tint**: `#F5EEDB` (Tactile Parchment Paper)

---

## 🚀 How to Open and Run in Android Studio
1. Launch **Android Studio**.
2. Select **Open** and choose the directory `SMD FINAL`.
3. Allow Gradle to sync dependencies.
4. Run on an Android Emulator (API 26+) or a connected physical Android device.
5. **Photo uploads (optional):** add your Cloudinary settings to `local.properties` (this file is not committed):
   ```properties
   cloudinary.cloudName=<your cloud name>
   cloudinary.uploadPreset=<your unsigned upload preset>
   ```
   Without them the app still runs; avatars and note photos simply stay on the phone.
