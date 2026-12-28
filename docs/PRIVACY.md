# Privacy policy of Social Reset

Valid from 28 December 2026, for the Android app Social Reset and its server.

In short: what you do on your phone stays on your phone. There are no ads, no accounts and no tracking. A server
is used only when you pair with another person.

## What stays on your phone

- Your limits and schedules, focus sessions and passes.
- Your screen time: which app was open for how long.
- What you tell the Keeper, its notes about you, and your goals. The Keeper answers on the phone itself.

This is stored in the app's private storage. Android does not copy it to a cloud backup. Nobody else
receives it, not even the maker of the app.

## The accesses the app asks for

| Access | What for | What it does not do |
|---|---|---|
| Accessibility | Tells which app you just opened, so that a closed one can be covered | It does not read the screen, and not what you type in other apps |
| Usage access | Counts the minutes of each app | It does not see what you do in an app |
| Notifications | Says that a limit ends soon, a focus round is over, or somebody asks you | |
| Running in the background | Keeps your limits working when the phone saves battery | |
| Camera | Only scans a pairing code, if you want to | No picture is kept |

You can switch each of them off in Android's settings at any time.

## If you pair with someone

Builds without the People tab never contact a server. In builds with it, nothing is sent before you pair with somebody. The name you give yourself at the start stays on the phone until then. Then our
server receives and keeps:

| What | Why | How long |
|---|---|---|
| The name you chose, a random number for your phone, its public key | So that the other phone knows who is asking | Until you delete your data |
| Who is paired with whom | So that only people you know can ask you | Until you delete your data |
| A request: the name of the app, the minutes and the answer | To pass it on to the other phone | About a day |
| Your week as a summary, only if you switch sharing on | To show it to the person you chose | Until you switch it off or delete your data |
| An address from Google for this phone | To wake the phone when somebody asks | Until you delete your data |

The person you pair with sees your name, your requests, and your week if you share it. The connection is encrypted on
its way. The server can read a request while it holds it. Like every server, it sees your internet address. It uses it
to stop abuse and does not store it in its database; the company that runs the computer may keep it in its logs for a short time.

These companies run parts of it for us and may process the data in other countries:

- Render (the computer the server runs on) and Neon (its database).
- Google Firebase Cloud Messaging. It delivers a message that says only "look". Google learns that your phone was woken,
  not by whom or why.

We give data to nobody else and sell nothing.

## Files and reports you make yourself

A backup holds your limits, your schedules and the settings of the Keeper. It goes where you save it. A problem report holds the app's version, the model of your phone, which
accesses are on, how many limits you have and the place in the code of the last error. You read it before you choose
who gets it. It does not name your apps.

## Deleting your data

In the app: **Keeper → Help and your data → Delete everything**. It first deletes what the server has, then everything in the
app. Without a connection it deletes nothing and says so, so that nothing is left behind unnoticed.

If you uninstall the app without this, the phone's data is gone, but your name and pairings stay on the server. To have them
deleted, use the contact below; installing the app again does not help, because the key that proves it is you is gone.

## Children

The app is not made for children under 13.

## Questions and changes

Open an [issue on GitHub](https://github.com/RLalithSeeker/social-reset-engineering/issues). Issues are public, so do not put
anything private in them. Say that it is about privacy, and you will be told how to go on.

If this policy changes, the new text appears on this page with its date. Every older version stays visible in
the page's history on GitHub.
