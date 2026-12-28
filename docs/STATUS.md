# State of the work

Version 2, December 2026. How it works: [PROJECT_OVERVIEW.md](PROJECT_OVERVIEW.md).

## Checked

Run on a Nothing Phone 2a (Android 17) and on an Android 16 emulator, against a local relay. The
second phone was a script that speaks the real protocol, written separately from the app.

| What | Result |
|---|---|
| Unit tests | Android and backend suites pass (commands in the [README](../README.md)) |
| Daily limit | Closes the app in the middle of use, also after a restart of the phone |
| Schedule | Closes the app in the middle of use, with hours that run past midnight |
| Pass | Ends by itself, also when the app's process was killed meanwhile and in split screen |
| Check-in | Pass, Hold and countdown, with AI answers from the relay |
| Pairing | Invite link and scanning the code, same phrase on both sides |
| Asking a friend | Yes opens the app and it closes again; no, withdrawal and a forged grant keep it closed |
| Answering a friend | Notification, request screen, signed grant accepted by the other side |
| Focus | One stretch and Pomodoro with its break, ending early |
| Emergency | Opens everything, and can be ended early |
| Harder cases on the phone | One limit on two apps, switching apps within 150 ms, turning the phone, Accessibility or Usage access taken away, process killed during focus, damaged pairing link, no relay, first block after an update |
| Nine simulated days on the emulator | Five minutes a day close the app after five minutes, midnight opens it again, also after days switched off; Insights show the right totals; a release build installed over it keeps the data and still closes |
| Release build without friends on the phone (2.1.0-test1) | Installed over the older version it keeps the limits; closes an app, refuses an order as a reason, gives a Pass for a real one, and closes again by itself when the ten minutes are over |
| Text at 1.5x and a 360 dp wide screen | Main screens usable; some need scrolling |

## Not checked

- Phones from other makers, above all those that stop background services.
- On the phone: scanning a code with the camera, vibration, a restart, and days of normal use.
- TalkBack from start to end.
- A release build signed with the final key, and one with a relay address, on a real phone.

## Known gaps

- When Android fails to start the app after a restart of the phone, limits hold again after a quarter of an hour at the latest, or as soon as
  the app is opened (`WakeJob`). Seen on an emulator that was short of memory.
- Picture-in-picture is not judged. Seeing it would need permission to read the screen's contents.
- Removing a person tells their phone only if a request is open. Their requests are refused either way.
- The emergency number follows the country of the mobile network, from a table written by hand. Where the table has nothing, it is 112.
- Waking a phone for a friend's request is tested against a stand-in for Google, not yet with a real project and two phones.
