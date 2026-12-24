---
name: night-mode
description: The rules of night mode, sleep timers and resuming. Read before changing playback, pausing, seeking, earbud buttons or the morning list.
---

# Night mode

The listener falls asleep within minutes, wakes about 15 minutes later and presses play again, several times a night.
The app must not lose their place. One rule covers it: **the book only moves past a point if they were awake there.**

| Event at night | Next play starts at |
|---|---|
| Timer ran out | the start of the stretch |
| Earbuds disconnected, another app took the sound, app was stopped, file error | the start of the stretch |
| Paused by hand | the pause, minus the smart rewind |
| "I heard this" (big button, "next" on earbuds) | one minute further, and playing at once |
| Phone turned or shaken, or steps | that moment. The timer restarts. Ignored in the first 15 seconds after play, while the phone is put down |
| Skip, chapter or bookmark | the chosen place |

Keep these true:

- The deck is moved back **when the sound stops**, not at the next play. Android may stop the app in between, and play
  may come from an earbud with no screen. `PlaybackEngine.asleepOr` does this.
- Every play, pause and seek goes through `PlaybackEngine`. `SessionPlayer` forwards the notification and earbuds to it.
  Never call the ExoPlayer directly.
- When unsure whether they were awake, assume they were asleep. Hearing five minutes twice is fine, losing the place isn't.
- Walking restarts the timer. It must never switch night mode off, or a trip to the bathroom would play the book all night.
- The night is saved in the settings at every change. A night still "playing" at app start was cut off.
- Night screens show no book positions, because "10:12" looks like a time of day.

The rules are in `core/.../NightMode.kt` and `MorningList.kt`. `PlaybackEngineTest` plays whole nights in virtual time:
add a case there for every new rule.
