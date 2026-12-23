# Audiobook Player

An Android audiobook player with a focus on listening in bed. No ads, no accounts, no tracking.

## Night mode

The book only moves forward if you were awake. If the sleep timer runs out, the next play goes back to where that
stretch started. If you pause it yourself, it carries on from there. "Next" on the earbuds, or the big button on the
screen, means "I heard this already" and jumps ahead a minute. In the morning, a list of the night helps you pick up
from the last start you remember.

Night mode turns itself on when you press play during your sleep hours (22:00 to 07:00 unless you change them), and the
moon button turns it on or off by hand.

## Install

1. On the phone, open [audiobook-player.apk](https://github.com/aletiro/audiobook-player/releases/download/apk/audiobook-player.apk)
   and allow your browser to install it.
2. In the app, choose the folder with your audiobooks. Each folder in it is one book. "CD 1" and "CD 2" folders are
   joined, and a single file directly in the library folder is a book too.

The app offers new versions at the top of the library. That needs this repository to stay public. It is the only
thing the app uses the internet for, and you can turn it off in the settings.

M4B, M4A, MP3, AAC, FLAC, Opus and OGG files work, with the chapters and covers inside them.

## Development

- `core/`: the rules (night mode, sleep timer, smart rewind, folder scan) in plain Kotlin, without Android.
- `app/`: playback with Media3, the library in Room, and the screens in Jetpack Compose.
- `./gradlew test` runs all tests and draws every screen into `app/build/screenshots`.
- `./gradlew :app:installDebug` installs a build from Android Studio or the command line.

Every push to `main` runs the [APK workflow](.github/workflows/apk.yml), which tests, builds and publishes the app. It
signs with the key in the repository secrets `ANDROID_KEYSTORE_BASE64` and `ANDROID_KEYSTORE_PASSWORD`. Keep a copy of
that key: Android only installs an update that is signed with the same one.
