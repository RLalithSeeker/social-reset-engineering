# Social Reset

An Android app that closes the apps you want less of, and asks you why before it opens them again.

You set a daily limit or closed hours. When time is up, the **Keeper**, a furry padlock with a
striped tail, takes the app into its arms. Tell it what you need. A real reason gets a short **Pass**,
an urge gets a **Hold**, and a paired friend can open the app for you. Every Pass ends by itself.

![Today, a closed app, a Pass and Focus](docs/screens.webp)

## What it does

- **Limits and schedules.** Minutes per day for an app, or hours when a group of apps is closed.
- **Check-in.** Say why you want in. The Keeper offers some minutes, asks back, or holds.
- **Keeper.** Eight personalities, and five levels of strictness.
- **Focus.** Timed sessions and Pomodoro rounds with chosen apps closed.
- **People.** Pair with someone by QR code. They can vouch for you when an app is closed. All friends
  together can do so only a few times a day, and one no counts for all of them.
- **Insights.** Screen time by day and app, check-ins, kept days and a weekly recap.
- **Emergency.** Always available: opens everything for 30 minutes up to a day, no questions asked.

## Who decides

The phone does. That rule shapes the whole design:

- Rules, screen time and the decision to block stay on the phone and work offline.
- A [small trained sorter](training/README.md) on the phone labels your reason, in English and
  Hinglish. No internet needed, and what you write stays there. A fixed table
  ([`KeeperPolicy.kt`](android/app/src/main/java/com/socialreset/app/keeper/KeeperPolicy.kt))
  turns the label into a Pass, a question or a Hold.
- A friend's Pass is signed on their phone and checked on yours. The server passes it along and
  cannot make one.

**Online AI answers are coming later.** The code is there and tested, but switched off for everyone
(`ONLINE_ANSWERS` in [`KeeperRepository.kt`](android/app/src/main/java/com/socialreset/app/keeper/KeeperRepository.kt)).
Once on, it will ask each person first, and then send what they write to the Keeper through the relay to
an AI service. It will only label and phrase; the same table decides.

## Build and run

Needs JDK 17 or newer, the Android SDK (API 36), and Python 3.11 or newer.

```powershell
# App: tests and a debug APK
android\gradlew -p android :app:testDebugUnitTest :app:assembleDebug

# Relay: only needed for pairing
python -m venv backend\.venv
backend\.venv\Scripts\pip install -r backend\requirements.txt
$env:SR_SERVER_SECRET = "<a long random string>"
backend\.venv\Scripts\python -m uvicorn app.main:app --app-dir backend --port 8099

# Relay tests
backend\.venv\Scripts\python -m pytest backend -q
```

The debug app looks for the relay at `http://localhost:8099`. Run `adb reverse tcp:8099 tcp:8099`
once per connection, and an emulator or a phone on a cable reaches the one on your computer. A release build
takes the address of your own relay: `:app:assembleRelease -PrelayHost=relay.example.org`. `GROQ_API_KEY` is optional.

The camera is asked for only to scan a pairing code; its pictures stay on the phone, and a link works
without it. On the phone, the app asks for usage access (to count minutes) and the accessibility service (to
notice when a limited app opens). It reads the name of the app in front, not what is on the screen.

## Layout

| Path | Contents |
|---|---|
| `android/` | The app: Kotlin, Jetpack Compose, Room |
| `backend/` | The relay: FastAPI, SQLite ([its README](backend/README.md)) |
| `design/keeper/` | The Keeper in 3D: Blender scripts that model it and render the pictures the app plays |
| `training/` | The sorter that reads reasons on the phone, and its test sentences |
| `docs/` | [Overview](docs/PROJECT_OVERVIEW.md), [architecture](docs/ARCHITECTURE.md), [roadmap](docs/ROADMAP.md), [state of the work](docs/STATUS.md), [traps](docs/04_TRAPS.md), [small group test](docs/SMALL_GROUP_TEST.md), [going public](docs/GOING_PUBLIC.md) |

## Known limits

- It helps someone who wants help. Anyone can turn off the accessibility service or uninstall it.
- Setting the phone's date forward starts a new day for daily limits.
- An app that keeps playing in picture-in-picture is not noticed until it is opened again.
- Android may deliver a request from a friend late while the phone is asleep.
- Tested on one phone (Nothing Phone 2a, Android 17) and an Android 16 emulator, not on other makers' phones.
- Not a medical product.
