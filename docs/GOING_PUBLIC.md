# Going public

What has to happen before strangers use Social Reset, in the order it is needed. Google's rules were
read on 27 December 2026; read the linked pages again before you act on them.

## Three ways to get it to people

| Way | Reaches | Needs | How long |
|---|---|---|---|
| Send the APK | Friends you can help | Nothing more | Today |
| GitHub release | People who install APKs themselves | Steps 1 to 3 | A day |
| Google Play | Everybody | All steps | Several weeks, because of the test in step 6 |

Go in this order. Each group finds problems that are cheaper to fix before the next one.

## 1. A signing key

Android accepts an update only when it is signed with the same key as the installed app. Lose the key,
and everybody has to uninstall and start over. For Google Play it is the key you upload with.

```powershell
keytool -genkeypair -v -keystore D:\keys\social-reset.jks -alias social-reset -keyalg RSA -keysize 4096 -validity 10000
```

Keep the file and its password in two places, neither of them this repository. Then build:

```powershell
$env:SR_KEYSTORE = "D:\keys\social-reset.jks"
$env:SR_KEYSTORE_PASSWORD = "<password>"
android\gradlew -p android :app:assembleRelease :app:bundleRelease "-PrelayHost=relay.example.org"
```

The APK is for GitHub, the bundle (`.aab`) for Google Play. Without `SR_KEYSTORE` the release build is
signed with your computer's debug key: fine for a friend, refused by Google Play. Anyone who has that build must uninstall it before the real one.

Raise `versionCode` in `android/app/build.gradle.kts` for every build you give out, and keep
`android/app/build/outputs/mapping/release/mapping.txt` with it. Without that file nobody can read the errors in a problem report.

## 2. A licence

There is none yet, so legally nobody may copy or change the code, although they can read it. For an app
like this, GPL-3.0 lets everyone use and change it but keeps copies open; MIT also allows closed copies.
Put the text in a `LICENSE` file.

## 3. The relay, or no relay

Limits, schedules, focus, insights and the Keeper work without any server. Only **People** (pairing and
asking a friend) needs the relay. Online AI answers are switched off (`ONLINE_ANSWERS` in
`KeeperRepository.kt`) and announced as coming soon.

### Free, for a group of friends

Render runs the relay, Neon keeps its data, Firebase wakes the phones. None of them asks for a card or ends after some weeks (read on
28 December 2026). You need an account at each.

1. **Neon** ([neon.com](https://neon.com)): new project, region Singapore. Copy the connection string. It starts with `postgresql://`.
2. **Firebase** ([console.firebase.google.com](https://console.firebase.google.com)): new project, without Analytics. Add an Android app with the package name `com.socialreset.app`
   and download `google-services.json`. Then Project settings, **Service accounts**, **Generate new private key**. That second file is a secret.
3. **Render** ([render.com](https://render.com)): New, **Blueprint**, choose this repository. It reads [render.yaml](../render.yaml) and asks for two values:
   `SR_DATABASE_URL` is the string from step 1, `SR_FCM_SERVICE_ACCOUNT` is the whole text of the secret file from step 2.
4. Open `https://<your name>.onrender.com/healthz`. It answers `{"ok":true}`.
5. Put the address and four values from `google-services.json` into `android/local.properties`, which git ignores:

   ```properties
   relayHost=<your name>.onrender.com
   fcmProjectId=<project_id>
   fcmAppId=<mobilesdk_app_id>
   fcmApiKey=<current_key>
   fcmSenderId=<project_number>
   ```

6. On Render the relay asks its own public `/healthz` every 10 minutes, so the free plan does not put it to sleep. A free uptime service can also ask it, to tell you when the relay is down.

What free means here: Render sleeps after 15 minutes without a visit and then needs about a minute to wake
([limits](https://render.com/docs/free)). Neon has 1 GB and 100 hours of computing a month
([limits](https://neon.com/docs/introduction/plans.md)), and sleeps when nobody asks for anything. Neither promises to be always up.
If the relay is away, limits keep working, and only asking a friend has to wait.

### Your own server

You need a small Linux server with Docker and a domain name that points to it:

```bash
cd backend
cp .env.example .env    # set SR_SERVER_SECRET to a long random string
RELAY_HOST=relay.example.org docker compose up -d --build
```

Caddy gets the HTTPS certificate by itself. Back up the `relay` volume and watch that the address answers. If ports 80 and 443 are already
taken by another web server, leave out the `caddy` service and let that server pass requests on.

Both ways, keep it to one server process: the rate limits and the open connections live in its memory.

Without `-PrelayHost` the release build leaves out everything about friends: the People tab, pairing and
the Ask button. Give it an address later and they appear with the next update; limits stay as they were.

## 4. A privacy policy

It is [PRIVACY.md](PRIVACY.md), and the app links to it under **Keeper, Help and your data, Privacy**. Keep it true: when the app
or the relay starts to send or keep something new, change the policy, the short version in the app and the Data safety form together.
Before online AI is switched on, it has to say what is sent and to which company.

Google Play also wants a way to ask for deletion on the web for apps with accounts. A name on the relay may count as one.

## 5. Google Play's rules for this kind of app

- **Accessibility.** Social Reset is not a tool for people with disabilities, so it must not claim to be
  one. Such an app has to explain its use of Accessibility in the app, separately from other texts, and get a
  clear yes first. The app does this before it opens Android's settings. In the Play Console you fill in a
  declaration and add a video that shows the explanation, saying yes, saying no, and the feature itself.
  ([rules](https://support.google.com/googleplay/android-developer/answer/10964491))
  The rules do not mention app blockers by name. Google decides, and may ask questions.
- **Android version.** New apps must target Android 16 (API 36). This app does.
  ([rules](https://support.google.com/googleplay/android-developer/answer/11926878))
- **Data safety form.** Same facts as the privacy policy. They have to match.
- **Running in the background.** The app asks Android not to stop it to save battery. Google allows that question only where the app's
  main purpose needs it. If it is refused, take `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` out of the manifest and open the list in Android's settings instead.
  ([rules](https://developer.android.com/training/monitoring-device-state/doze-standby#support_for_other_use_cases))
- **List of installed apps.** The app asks Android only for apps with an icon on the home screen, not for the permission to see everything. Keep it so.

## 6. The test Google asks for

A personal developer account made after 13 November 2023 must first run a closed test with at least 12
people who stay in it for 14 days without a break. Only then can you apply to publish.
([rules](https://support.google.com/googleplay/android-developer/answer/14151465))
Invite about 20, since some will leave. Ask them to use it; an installed app that nobody opens proves nothing.

## 7. If you stay outside Google Play

Google is starting to require that developers register, also for apps from outside the Play Store. It began
on 30 September 2026 in Brazil, Indonesia, Singapore and Thailand, and is to reach other countries in
2027. No date is given for India. For students and hobbyists there is a kind of account without an identity check, for up to 50 devices.
([guide](https://developer.android.com/developer-verification/guides))

People who install the APK themselves also meet two warnings: Play Protect may ask to scan the app, and Android
holds Accessibility back until they allow it under App info, menu, **Allow restricted settings**. The
app explains the second one when it happens.

## Before the first stranger

- [ ] A friend has used it for a week ([what to watch](STATUS.md#not-checked))
- [ ] Tried on a Samsung and a Xiaomi, Vivo, Oppo or Realme phone. Those stop background services most often
- [ ] Emergency numbers in `EmergencyNumber.kt` checked for each country you publish in
- [ ] Signing key made and stored twice
- [ ] Licence in place
- [ ] Relay running, or People hidden
