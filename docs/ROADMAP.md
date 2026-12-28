# Roadmap

Updated 28 December 2026. Released: **2.4.0-test5**.

## Now: use it and collect

A few days of normal use, no changes. Everything that is found goes on one list and is fixed in one go.

- Several days on a real phone, also the battery.
- Two real phones: asking, answering, waking a phone that sleeps.
- A restart of the phone with a limit that is used up.

## Next version: fixes from use

- Ending a Pass early must not throw away the minutes that were left.
- Whatever else the days of use bring.

Done when: every point on the list is fixed or turned down, the checks of the changed areas pass, and it runs on the phone.

## Then: a small group

10 to 15 friends, about a week ([how](SMALL_GROUP_TEST.md)).

- Phones from other makers, above all those that stop background services.
- TalkBack from start to end.
- A licence for the code.

Done when: a week without a limit that failed to close and without a lost request.

## Later: for everybody

- Google Play: what is needed is in [GOING_PUBLIC.md](GOING_PUBLIC.md).
- A server that does not depend on a free plan.
- iPhone, after the group test. It needs Apple's yearly fee.
- Online answers of the Keeper. They exist, but stay off until privacy and cost are settled.

## Decided, not to be opened again without a new reason

| Decision | Why |
|---|---|
| Native Kotlin | Closing apps needs Android's own services; a shared code base would not save that part |
| The phone decides, not the server | It must work offline, and nobody else should be able to open an app |
| A small trained sorter instead of a large model on the phone | 130 KB, fast, and better at this one job |
| The present look stays | A calmer version was tried and turned down |
| Connected only when needed | Battery |
