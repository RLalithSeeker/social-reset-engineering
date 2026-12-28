# Architecture

What the app does for a person is in [PROJECT_OVERVIEW.md](PROJECT_OVERVIEW.md). This page is for whoever changes the code:
where things live, what may never break, and which parts hang together without saying so.

## The whole

```mermaid
flowchart LR
  subgraph phone[Phone: decides everything]
    A11y[enforcement<br>which app is in front] --> Engine[rules<br>open or closed?]
    Usage[usage<br>minutes today] --> Engine
    Focus[focus] --> Engine
    Passes[passes<br>opened early] --> Engine
    Engine -->|closed| Block[ui/block<br>block screen]
    Block --> Keeper[keeper<br>talk about the reason]
    Block --> Friends[social<br>ask a friend]
    Block --> Emergency[ui/emergency]
    Keeper --> Passes
    Friends --> Passes
    Emergency --> Passes
  end
  Friends <-->|signed messages| Relay[backend<br>carries, never decides]
  Relay -->|look!| Google[Google push] --> Friends
```

## What may never break

1. The phone alone decides if an app is open. `PolicyEngine` works without network or AI, and moving the clock does not lengthen a Pass.
2. A Pass is the only way in. It comes from the Keeper, a friend or Emergency, and it has an end.
3. The server can never open an app. An answer counts only when the friend's phone signed it.
4. Emergency is always there, whatever else says no.
5. Danger words are answered by fixed rules on the phone, before anything else reads them.
6. Screen time never leaves the phone. The app does not read what is on the screen.

## Where things live

Android: `android/app/src/main/java/com/socialreset/app/`. Tests have the same folders under `src/test`.

| I want to change | Folder | Start reading at |
|---|---|---|
| When an app closes | `rules/` | `PolicyEngine.decide` |
| How a closed app is noticed and covered | `enforcement/` | `EnforcementController`, `ForegroundMonitor` |
| How minutes are counted | `usage/` | `UsageRepository`, `UsageFolder` |
| How long and how often the Keeper opens an app | `keeper/` | `KeeperPolicy` (the table) |
| How a reason is understood | `keeper/` | `ReasonSorter`; trained in `training/` |
| What the Keeper says | `keeper/` | `LocalKeeper` |
| What starts and ends a Pass | `passes/` | `PassManager` |
| How often friends may say yes | `social/` | `AskPolicy` |
| Asking and answering a friend | `social/`, `ui/people/` | `ResetCoordinator`, `RequestScreen` |
| Pairing | `pairing/`, `ui/people/` | `PairingCoordinator` |
| When the phone is connected | `network/`, `SocialResetApp.kt` | `relayNeeded()`, `RelayConnection` |
| Notifications: words, colours, buttons | `notifications/` | `AppNotifier`; cards in `res/layout`, buttons in `NotificationReceiver` |
| Focus sessions | `focus/`, `ui/focus/` | `FocusManager` |
| Block screen | `ui/block/`, `ui/checkin/` | `BlockViewModel`, `BlockScreen` |
| Making limits | `ui/limits/` | `RuleEditorViewModel` |
| First start and permissions | `ui/onboarding/`, `ui/permissions/` | `OnboardingViewModel` |
| Tables in the database | `data/db/` | `Entities`, `Migrations` |
| Backup file | `backup/` | `Backup` |
| Colours, fonts, shared buttons | `ui/theme/`, `ui/kit/` | `Theme` |
| The Keeper's pictures and movement | `ui/crew/`, `design/keeper/` | `Motion`, `Plush` |
| How it is all put together | `SocialResetApp.kt` | the container and `start()` |

Server: `backend/app/`.

| I want to change | File |
|---|---|
| Delivering messages | `routers/ws.py`, `services/relay_service.py` |
| Requests between phones | `routers/sessions.py` |
| Waking a phone | `services/push_service.py` |
| Devices and deleting them | `routers/devices.py` |
| Pairing codes | `routers/pairing.py`, `services/pairing_service.py` |
| Shared weekly progress | `routers/progress.py` |
| Online Keeper (switched off in the app) | `routers/keeper.py`, `services/keeper_service.py` |

## The four things that have a life

Most bugs hide in a step nobody drew. Change one of these, and change the drawing.

**Pass**

```mermaid
stateDiagram-v2
  [*] --> Open: Keeper, friend or Emergency
  Open --> Over: time is up
  Open --> Over: ended by hand (notification, Today, block screen)
  Over --> [*]
```

It counts for the day from the moment it starts, even if it is ended early. Only an Emergency Pass goes on after a restart.

**Check-in with the Keeper**

```mermaid
stateDiagram-v2
  [*] --> Talking
  Talking --> Talking: asks back once
  Talking --> Offer: reason is good enough
  Offer --> Offer: other minutes, never more than allowed
  Offer --> Pass: taken
  Talking --> Hold: reason is not, or no Passes left
  Hold --> Talking: waiting time is over
```

Leaving and coming back does not start it over.

**Request to a friend** (the full table is `ResetStateMachine`)

```mermaid
stateDiagram-v2
  [*] --> Waiting: asked
  Waiting --> Accepted: signed yes
  Accepted --> Open: signed grant fits the request
  Open --> Closed: time is up
  Waiting --> Refused: no
  Waiting --> Withdrawn: taken back, or another friend is asked
  Waiting --> Lost: 30 minutes without an answer
```

A no counts for all friends, for that app, for 30 minutes.

**Message on the server**

```mermaid
stateDiagram-v2
  [*] --> Stored
  Stored --> Sent: the phone is connected
  Sent --> Delivered: the phone says something afterwards
  Sent --> Stored: the connection ends before that
  Stored --> Dropped: too old, or sent three times
```

A closed connection is not an answer, however politely it closed.

## Hangs together, but the code does not say so

| Change | Also change or check |
|---|---|
| A table in the database | Version number, migration, schema file, and whether an old backup still opens |
| The text that is signed (`crypto/CanonicalJson`, `Protocol`) | Both sides, and phones that still have an older version |
| What the server sends or expects | Older apps on friends' phones. Update the server first, and keep the old way working |
| `KeeperPolicy` numbers | The table in PROJECT_OVERVIEW.md and the sentences in `LocalKeeper` |
| How a Pass ends | Three places end one: notification, Today, block screen |
| A new kind of notification | Its colour in `AppNotifier.Look`, small and expanded card, and when it disappears |
| The Keeper's look | The four stills in `res/drawable-nodpi` are copies for the notifications |
| Anything stored or sent | PRIVACY.md and "Delete everything" |
| Anything used by reflection or JSON | The signed release build: shrinking breaks what a debug build does not show |
| The server | It is deployed by hand, not by a push |

## How a change is checked

Three rings, from fast to slow. Stop at the ring that covers the change.

1. The unit tests that run the changed lines. Which test runs which line is recorded with JaCoCo, not guessed.
2. The journeys on an emulator that walk through that area, once (`android/journeys`).
3. By eye, only what a test cannot judge: a changed picture, a changed card, a real phone.

Everything runs once more before a release, and on GitHub with every push.
