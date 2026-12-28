# How Social Reset works

## When an app opens

1. `AccessibilityEnforcementService` sees which app is in front. After a restart it asks the usage
   records, so an app that was already open is noticed too.
2. `EnforcementController` collects the rules, today's usage, Passes, Holds and the focus session.
   `PolicyEngine` turns them into allow or block. It also says when to look again, so an app closes
   in the middle of use when its time is up. In split screen every visible app is judged.
3. On a block, `BlockOverlayActivity` covers the app. Every way out except a Pass leads to the
   home screen.

## A check-in

The reason gets one of four labels: need, break, vague or urge. The label comes from a small
trained sorter on the phone ([how it is made](../training/README.md)). Online AI answers exist in the code
but are switched off (`ONLINE_ANSWERS`), so nobody is offered them yet. `KeeperPolicy`
then looks up the answer from the label, the strictness (1 to 5), the hour, today's Passes and
how often the app was reopened.

| Strictness | Longest Pass | Keeper Passes per day | Hold |
|---|---|---|---|
| 1 | 30 min | 8 | 2 min |
| 2 | 20 min | 6 | 5 min |
| 3 | 15 min | 4 | 5 min |
| 4 | 10 min | 3 | 10 min |
| 5 | 5 min | 1 | 20 min |

After 23:00, and when an app is opened again and again, everything but a real need is judged one
step stricter. When the phone sorts by itself and cannot tell,
it asks before it holds.

Emergency Passes open everything for 30 minutes up to a day and never depend on the Keeper.

## People

- **Pairing.** One phone shows a QR code with the relay's session code and a secret made on that
  phone. The relay only ever sees the session code. Both phones then show the same short phrase,
  which the two people compare. The secret keeps a dishonest relay from searching for keys that
  give a matching phrase.
- **Vouching.** The request, the answer and the grant are signed with keys that stay in the Android
  Keystore. The phone checks the sender, order, age, signature, app, rule and length of a grant,
  and accepts it once. A grant lasts at most 30 minutes.
- **Sharing progress** is off by default. It sends weekly counts and the total focus time, never screen time.

## What leaves the phone

| Data | Where to | When |
|---|---|---|
| Device id, public key, chosen name (the phone model until you choose one) | Relay | Pairing in use |
| Closed app's name and package, minutes asked | Relay and the friend you ask | You ask a friend |
| Weekly focus time and counts of sessions, Holds, Passes, check-ins, streak | Relay and paired people | You turned sharing on |
| Messages to the Keeper (check-ins and talks), closed app's name and reason, instructions, goals, approved notes, Keeper settings, hour | Relay, then Groq | Never yet: online AI is switched off |

Messages that hint at danger, and orders to the Keeper instead of reasons, are answered on the phone and never sent. The relay neither stores nor logs Keeper messages. Device transfer and backup leave the app's data out.

## Code

Android, `com.socialreset.app`: `rules/` and `enforcement/` decide and block, `usage/` counts,
`passes/`, `keeper/`, `focus/`, `social/` and `pairing/` (people), `insights/`, `ui/` (`crew/` plays
the pictures of the characters, made in Blender by `design/keeper`, `kit/` holds shared parts, `theme/` the design tokens).

Backend, `backend/app`: `routers/` for devices, pairing, sessions, progress, the Keeper and the
WebSocket. See [its README](../backend/README.md).
