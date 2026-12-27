# State of the work

Version 2, December 2026. How it works: [PROJECT_OVERVIEW.md](PROJECT_OVERVIEW.md).

## Checked

Run on an Android 16 emulator against a local relay. The second phone was a script that speaks the
real protocol, written separately from the app.

| What | Result |
|---|---|
| Unit tests | Android and backend suites pass (commands in the [README](../README.md)) |
| Daily limit | Closes the app in the middle of use, also after a restart of the phone |
| Schedule | Closes the app in the middle of use, with hours that run past midnight |
| Pass | Ends by itself, also when the app's process was killed meanwhile and in split screen |
| Check-in | Pass, Hold and countdown, with AI answers from the relay |
| Pairing | Invite link, same phrase on both sides |
| Asking a friend | Yes opens the app and it closes again; no, withdrawal and a forged grant keep it closed |
| Answering a friend | Notification, request screen, signed grant accepted by the other side |
| Focus | One stretch and Pomodoro with its break, ending early |
| Emergency | Opens everything, and can be ended early |
| Text at 1.5x and a 360 dp wide screen | Main screens usable; some need scrolling |

## Not checked

- Real phones, above all makers that stop background services.
- Scanning a QR code with a camera, and TalkBack from start to end.
- A release build. It needs a relay address and a signing key.

## Known gaps

- Picture-in-picture is not judged. Seeing it would need permission to read the screen's contents.
- Removing a person tells their phone only if a request is open. Their requests are refused either way.
- The Keeper's crisis answer offers to call 112, which is not the emergency number everywhere.
