<div align="center">

# 📶 Data Tracker

**See exactly where your mobile and Wi-Fi data goes — privately, on your phone.**

![Platform](https://img.shields.io/badge/platform-Android%2012%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)
![No internet](https://img.shields.io/badge/INTERNET%20permission-none-4FD1B5)

</div>

Data Tracker is an Android app that records how much Wi-Fi and mobile data your phone and every app use, and keeps that history for as long as you want it. It never connects to the internet, so your usage can't leave the device.

## ✨ Features

- **Per-app and total usage** for Wi-Fi and mobile data, side by side
- **History by hour, day, week, month, year and all time**, saved in the app
- **Tap any bar** for the exact numbers for that hour or day
- **Live speed in the status bar** next to the signal icons. Swipe it away and tracking keeps going
- **Live tab** showing which app is using data right now
- **Apps tab** with search, sort (most data / A–Z) and a hide-system-apps filter
- **Unusual usage alerts** when an app uses far more than its normal amount
- **Daily automatic backup** to a folder you choose (newest 7 kept), plus manual backup, restore and CSV export
- **Background tracking** that keeps working even if you don't open the app for weeks
- Optional monthly alert level and billing cycle start day (both off by default)
- **Per-app monthly mobile data limits** with a notification at 80% and 100%
- **Home-screen widget** showing today and this billing cycle
- **Themes**: pure-black AMOLED background and four accent colors
- **Modern design**: floating navigation bar, real app icons, usage ring and grouped settings

## 🔒 Privacy and security

- **No INTERNET permission.** The app physically cannot send your data anywhere
- No accounts, ads, analytics or third-party SDKs
- Android cloud backup is disabled; backups only go where *you* point them
- Usage is read from Android's own statistics. The app sees byte totals, never what you browse or send

Read the full [privacy policy](docs/privacy-policy.html) and the [security policy](SECURITY.md).

## 🔑 Permissions

| Permission | Why |
|---|---|
| Usage access | Reads per-app network usage totals from Android (you grant it in Settings) |
| Notifications | Live speed and unusual-usage alerts, only if you turn them on |
| Foreground service | Keeps the live speed notification running while enabled |
| Network state | Tells Wi-Fi and mobile data apart |

## 🧠 How it works

1. Android only keeps about 90 days of network statistics, so the app copies them into its own Room database every few hours (WorkManager) and whenever you open it.
2. Days are only replaced when Android returned data for them, so older saved history is never overwritten with zeros.
3. Live speed comes from `TrafficStats`; the Live tab diffs per-app snapshots to show each app's current rate.
4. Backups are a single JSON file (daily and hourly rows plus settings and app limits). Restoring merges and never lowers numbers you already have. Settings, app limits, alerts and theme come back too.

Android records usage in chunks of roughly two hours, so hourly bars can look uneven. That is an Android limit, not a bug.

## 🛠️ Build it yourself

Requirements: Android Studio (recent), JDK 17, an Android 12+ device or emulator.

```bash
git clone https://github.com/JaswanthKS/DataTracker-Android.git
cd DataTracker-Android
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

GitHub Actions runs both on every push, and fails if the app ever gains internet access.

Or open the folder in Android Studio and press **Run**. On first launch, grant *Usage access* when prompted.

**Release builds** are signed with a key that is **not** in this repo. Gradle looks for `../DataTracker-keys/keystore.properties` (next to the project folder) containing `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. If the file is missing, the release build is simply unsigned.

## 🗂️ Project layout

```
app/src/main/java/com/datatrackerapp/usage/
├── data/      Room database, preferences, backup/restore, alerts, per-app limits
├── usage/     Reads Android network stats and syncs them into the database
├── service/   Live speed foreground service
├── ui/        Compose screens, charts, theme, view model
└── TrackerApp.kt, MainActivity.kt
docs/          Privacy policy
```

**Stack:** Kotlin · Jetpack Compose (Material 3) · Room · WorkManager · `NetworkStatsManager`. Minimum API 31, target API 36.

## 🗺️ Status

The [app build configuration](app/build.gradle.kts) specifies version **1.3.1** (code 7). The [manifest](app/src/main/AndroidManifest.xml) declares no internet permission.

## 💬 Feedback

Found a bug or have an idea? Open an issue. For security problems, please follow the [security policy](SECURITY.md) instead.

## 📄 License

Released under the [MIT License](LICENSE). You're free to use, modify and share the code. The app's name and icon belong to the original project, so please pick your own if you publish a fork.
