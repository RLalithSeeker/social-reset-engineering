# Testing with 5 to 10 people

The step between "works on my phone" and [going public](GOING_PUBLIC.md). People you know, one build, one week.
What the testers read is a page of its own: [TESTERS.md](TESTERS.md). Send them that link.

## How to share the app

| Way | Cost | Good | Bad |
|---|---|---|---|
| **GitHub pre-release** (use this) | Free | One link that always has the newest build, notes for each version | Testers allow installing from the browser |
| APK in a chat group | Free | Fastest | Nobody knows who has which version; some chat apps rename or block the file |
| Google Play internal testing | A Play developer account | Installs and updates like any app | Account, forms and a privacy policy first |

Start with the pre-release. Move to Google Play when the group stops finding big problems.

## Before the first person gets it

1. **Make the signing key once** (step 1 in [GOING_PUBLIC.md](GOING_PUBLIC.md)). An update installs over the old
   version only when both have the same key. Change the key later, and every tester has to uninstall and
   loses their limits.
2. **Decide about People.** Asking a friend for minutes needs the relay on a server with a domain. Built
   without `-PrelayHost`, the app hides everything about friends. Do the first round that way, add friends in the second.
3. **Raise `versionCode` and `versionName`** in `android/app/build.gradle.kts`. Every build you hand out gets new ones.
4. **Build and check the release build**, not the debug build:

   ```powershell
   android\gradlew -p android :app:testDebugUnitTest :app:assembleRelease
   ```

   Install that file on one real phone. Set a limit of one minute and see the app close.

## Publish a build

```powershell
gh release create v2.2.0-test2 android\app\build\outputs\apk\release\app-release.apk `
  --prerelease --title "Test build 2" --notes "What is new, and what to try this time."
```

Send the group the release link and [TESTERS.md](TESTERS.md). This repository is public, so anyone can
find the build. That is fine for a test, but do not call it finished.

## Who to ask

Different phones matter more than many people. Try to have:

- one Samsung, one Xiaomi, Redmi or POCO, and one Oppo, Vivo, Realme or OnePlus. These makers stop
  background apps the hardest, and that can stop limits from working;
- one phone with Android 10 or older, and one with the newest Android;
- at least two people who really want to use one app less. They notice whether it helps.

## The week

| Day | You | They |
|---|---|---|
| 1 | Sit next to the first two people while they install. Say nothing, write down where they stop | Install, one app, one limit |
| 2 | Ask one question: did it close the app yesterday? | Use the phone as always |
| 4 | Fix what stopped people, send build 2 | Update over the old build. Are the limits still there? |
| 7 | Talk with each person for 10 minutes | Answer the questions in TESTERS.md |

The app sends nothing home, so there are no automatic crash reports. Reports come from people: **Keeper, Help and your data, Report a problem**
writes down phone, version, accesses and the last error, and they send it to one chat group with a screenshot. Put each real problem into a GitHub issue,
without names.

## When to stop, and when to go on

**Stop and fix first** if a phone cannot be used normally, an emergency call or another important app gets blocked,
or limits vanish after a restart or update.

**Go on to more people** when all of these are true:

- 8 of 10 finish the setup without your help;
- limits still work on day 7 on every phone;
- nobody reports a crash with the newest build;
- at least half of them want to keep the app.

These are starting values for a small group, not statistics.
