# Unblock

**We don't block your apps. We block the interruptions.**

Unblock is a focus app for Android. During a focus session it holds ordinary notifications
quietly and shows them later in one digest. Messages that can't wait still come through.

## [⬇ Download Unblock.apk](https://github.com/nakhkhottro-NK/Unblock/releases/latest/download/Unblock.apk)

Android 8.0 or newer, about 7 MB. The app does not run on an iPhone.

**Scanned with WeChat?** Tap the three dots at the top right and choose *Open in browser*.
WeChat itself does not download apps.

| Ready | Running | Finished |
|---|---|---|
| ![Focus screen, idle](screenshots/focus-idle.png) | ![Focus screen, running](screenshots/focus-running.png) | ![Focus screen, finished](screenshots/focus-finished.png) |

## Features

- **Focus sessions** of 15, 25 or 45 minutes, with a live timer and held/passed counters.
- **Urgency engine** that decides what passes: urgent words in English and Bangla
  (*urgent, deadline, জরুরি, দ্রুত*), with negation handling, so "not urgent" and "জরুরি না" still wait.
  The same sender three times within ten minutes also passes.
- **Crowd signal**: when three different people write about the same thing within ten minutes, the message passes.
- **Let them knock**: an optional one-time auto-reply, "reply URGENT if it can't wait". Never in groups.
- **Smart suggestions**: open or dismiss three held messages from one person and Unblock proposes a rule for them.
- **Rule preview**: before you add a word, see how many held messages from the last seven days it would have let through.
- **Promises**: the digest reminds you of people Knock told "I will read this later".
- **Digest** grouped by app, with search and share. **Quiet hours**, **weekly statistics** and a session recap.

## How it works

```
NotificationListenerService ──► UrgencyEngine ──► urgent?  ── yes ──► reposted at once (heads-up)
   (capture/)                    (logic/)            │
                                                     └─ no ───► held in SQLite ──► Digest
```

1. `NotificationCollector` sees each notification while a session or quiet hours are running.
2. `UrgencyEngine` checks, in order: people rules, the app allow-list, urgent words, repeated sender,
   crowd signal and quiet hours. It returns a decision and the reason.
3. An urgent message is reposted on a high-importance channel. Everything else is stored and
   cancelled, then shown in the digest when the session ends.

Kotlin · XML layouts · SQLite (`SQLiteOpenHelper`) · foreground service · custom Views ·
`minSdk 26`, `targetSdk 37` · **no third-party libraries**, only the Android framework and AndroidX.
Pure-Kotlin logic is covered by unit tests in `app/src/test/`.

## Build from source

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or open the folder in Android Studio and press ▶.

## Install the APK

1. Open the downloaded file. If Android asks, allow your browser to install unknown apps.
2. Open Unblock, tap **Allow Unblock** and turn on notification access.
3. On Android 13 or newer the switch can be blocked. Then open Settings, Apps, Unblock,
   tap the three dots and choose **Allow restricted settings**.
4. Start a 15 minute session and let a friend send you three messages.

## Privacy

The app has no internet permission. Notification text stays on the phone and is deleted after seven days.

## Team

Mobile Programming course project, Group-1, Software Engineering, Zhengzhou University.

| Member | Module |
|---|---|
| Nakhkhottro Mustafi | Team lead · urgency engine, wiring, integration |
| Asibur Rahman Siam | Capture, database |
| Fahim MD Furkan Ahamed | Focus session |
| Kenza Fadel | Digest |
| Akibul Islam Imon | Statistics, rules |

This is a test build and it is not on Google Play.
