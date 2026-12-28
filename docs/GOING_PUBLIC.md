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

Raise `versionCode` in `android/app/build.gradle.kts` for every build you give out.

## 2. A licence

There is none yet, so legally nobody may copy or change the code, although they can read it. For an app
like this, GPL-3.0 lets everyone use and change it but keeps copies open; MIT also allows closed copies.
Put the text in a `LICENSE` file.

## 3. The relay, or no relay

Limits, schedules, focus, insights and the Keeper work without any server. Only **People** (pairing and
asking a friend) needs the relay. Online AI answers are switched off (`ONLINE_ANSWERS` in
`KeeperRepository.kt`) and announced as coming soon.

To run the relay you need a small Linux server with Docker and a domain name that points to it:

```bash
cd backend
cp .env.example .env    # set SR_SERVER_SECRET to a long random string
RELAY_HOST=relay.example.org docker compose up -d --build
```

Caddy gets the HTTPS certificate by itself. Back up the `relay` volume, watch that the address answers,
and keep it to one server process: the rate limits live in its memory. If ports 80 and 443 are already
taken by another web server, leave out the `caddy` service and let that server pass requests on.

Without `-PrelayHost` the release build leaves out everything about friends: the People tab, pairing and
the Ask button. Give it an address later and they appear with the next update; limits stay as they were.

## 4. A privacy policy

Google Play needs a public web page with it, and a link to it inside the app. The app has neither yet.
It has to say, truthfully:

- **Usage access** counts minutes for each app. This stays on the phone.
- **Accessibility** tells which app is in front. The app does not read the screen or what is typed.
- **Camera** only scans a pairing code. No picture is kept.
- **People**: a request sends the app's name and the minutes you ask for through the relay, signed, and the relay deletes it after a day. Sharing your week sends that summary to the person you chose.
- Which address to write to, and how to have data deleted.
- Before online AI is switched on: what is sent, and to which company.

## 5. Google Play's rules for this kind of app

- **Accessibility.** Social Reset is not a tool for people with disabilities, so it must not claim to be
  one. Such an app has to explain its use of Accessibility in the app, separately from other texts, and get a
  clear yes first. The app does this before it opens Android's settings. In the Play Console you fill in a
  declaration and add a video that shows the explanation, saying yes, saying no, and the feature itself.
  ([rules](https://support.google.com/googleplay/android-developer/answer/10964491))
  The rules do not mention app blockers by name. Google decides, and may ask questions.
- **Android version.** New apps must target Android 16 (API 36). This app targets 35, so it cannot be uploaded yet.
  ([rules](https://support.google.com/googleplay/android-developer/answer/11926878))
- **Data safety form.** Same facts as the privacy policy. They have to match.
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
- [ ] The Keeper's crisis answer names the right emergency number for each country you publish in
- [ ] Signing key made and stored twice
- [ ] Licence and privacy policy in place
- [ ] Relay running, or People hidden
- [ ] API 36 (Google Play only)
