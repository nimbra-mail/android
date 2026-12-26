# Developing Nimbra for Android

How to build and run the app, sign in with Google and Microsoft in your own build, work on the engine beside it, and where the code lives. [Architecture](architecture.md) explains the layers, and [CONTRIBUTING.md](../CONTRIBUTING.md) what a good change looks like.

- [Getting started](#getting-started)
- [Sign-in](#sign-in)
- [Working on the engine](#working-on-the-engine)
- [Tests](#tests)
- [Layout](#layout)

## Getting started

Requirements: JDK 17 and the Android SDK with platform 37.2 (Android Studio installs both).

```sh
./gradlew assembleDebug
./gradlew installDebug    # on a running emulator or device
```

Or open the folder in Android Studio and run the `app` configuration. The app runs on Android 10 (API 29) and newer, on arm64 phones and on the emulator (arm64 on Apple silicon, x86_64 elsewhere).

A debug build started with the extra `signedIn` opens on built-in sample mail instead of the engine, for screenshots and for trying screens without an account:

```sh
adb shell am start -n com.riangle.nimbra/.MainActivity --ez signedIn true
```

Add `--es present add-account` to open on the add-account sheet (09 · Add account), or `--es present other-address` on Another address (10 · IMAP setup). `--es present inbox-zero` opens on an empty inbox (07 · Inbox zero), `notifications-ask` on 16 · Ask, and `notify` asks for notifications if they were never answered and posts one for the newest thread. The sample mail knows Fastmail's own domains and the well-known providers' servers, never touches the network, and refuses every sign-in.

Set up from my computer has its screens on the sample mail too: `--es phoneSetup scan|connecting|not-found|interrupted|newer|review|reconnect|reconnect-one|all-set|no-account`. An emulator's camera cannot read a code, so a debug build takes one with `--es setupCode '<code>'`, sample mail or not, and goes on as after a scan (the emulator reaches the computer at `10.0.2.2`, the last part of the code). Release builds take neither.

The mail engine, [nimbra-core](https://github.com/nimbra-mail/core), comes from its GitHub release: the `nimbraCore` Gradle task downloads `NimbraCoreAndroid.zip` for the version in `gradle.properties` (`nimbra.core.version`), refuses it unless its SHA-256 matches `nimbra.core.sha256`, and adds its shared libraries and Kotlin bindings to the build. No Rust needed. To change the engine and the app together, see [Working on the engine](#working-on-the-engine).

## Sign-in

Google and Microsoft sign in on their own pages (OAuth with PKCE), opened in a Custom Tab, with the app's own client ids. They are public (a phone app has no secret) but not in the repo: put them in the gitignored `local.properties`.

```properties
nimbra.googleClientId=1234-abc.apps.googleusercontent.com
nimbra.microsoftClientId=00000000-0000-0000-0000-000000000000
```

- **Google** sends the page back to the client id reversed, `com.googleusercontent.apps.1234-abc:/oauth2redirect`, which the manifest catches. Use a Google OAuth client that allows that custom-scheme redirect for the package `com.riangle.nimbra`.
- **Microsoft** sends it back to `msauth.com.riangle.nimbra://auth`, the redirect the iOS app registers too: Azure portal › App registrations › Nimbra › Authentication › Mobile and desktop applications.

Build again after changing them. A value left empty, or of the wrong shape, keeps that button, which then says sign-in isn't set up in this build. A redirect counts only while a sign-in started in the app waits for it, and only once.

### Push

New mail is pushed through [Nimbra's push relay](https://github.com/nimbra-mail/push) and Firebase Cloud Messaging. The build needs the Firebase app's four public values; they are not in the repo. Put them in the gitignored `local.properties`:

```properties
nimbra.firebase.projectId=nimbra-mail
nimbra.firebase.appId=1:123456789012:android:0123456789abcdef
nimbra.firebase.apiKey=AIza...
nimbra.firebase.senderId=123456789012
nimbra.gmailTopic=projects/<pub/sub project>/topics/gmail-push
```

or drop the Firebase console's `google-services.json` (gitignored too) into `app/`: the build reads the client for `com.riangle.nimbra` from it. There is no Google Services plugin: the app starts Firebase itself (`PushTokens`), only in a build that pushes, with token auto-init off, Firebase's own start provider removed, and nothing of Firebase but Messaging (no analytics). Without the values, or with any of the wrong shape, the push service is left out of the manifest, sign-in asks for nothing push needs, and every account keeps the background check. `nimbra.gmailTopic` is the relay's Pub/Sub topic (its README); without it Gmail accounts stay on the background check while Microsoft's are pushed.

The relay must have FCM turned on (`FCM_*` in its README) and the Android Google client id in `GOOGLE_CLIENT_IDS`. The server takes 30 registrations a day from a phone, accounts included, so the app registers only when the FCM token changed or a day passed, and counts what it spends (`PushStore.spendRegistration`).

### Usage counts

Release builds count opens anonymously (README, "Telemetry") when they are made with the PostHog key: `NIMBRA_POSTHOG_KEY` from the environment or a Gradle property, else the line `NIMBRA_POSTHOG_KEY=phc_…` in `~/.config/nimbra/build.env`, as the iOS and Mac releases get it. Debug builds never send anything.

## Working on the engine

To build the app against your own copy of [nimbra-core](https://github.com/nimbra-mail/core) instead of the release, clone it next to this repo, build it for Android and switch to it. Building the engine needs rustup, the Android NDK (Android Studio's SDK Manager) and cargo-ndk:

```sh
git clone https://github.com/nimbra-mail/core ../core
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk
../core/scripts/build-android-core.sh   # again after every change to the engine
scripts/local-core.sh on                # the engine from ../core/android
scripts/local-core.sh status            # which one the build uses
scripts/local-core.sh off               # back to the release
```

`on` sets `nimbra.core=local` in the gitignored `local.properties`; nothing committed changes. To take up a new engine release, set `nimbra.core.version` and `nimbra.core.sha256` in `gradle.properties` to the release's version and the checksum of its `NimbraCoreAndroid.zip` (core's release prints it).

The bindings are generated by UniFFI from the same `nimbra-ffi` crate as the iOS app's Swift package, so the engine's API is the same on both: a method the iOS app calls has the same name and arguments here, in Kotlin's spelling.

## Tests

```sh
./gradlew testDebugUnitTest              # on the JVM: the model, DNS answers, the OAuth config, retries
./gradlew connectedDebugAndroidTest      # on a device or emulator: the Keystore secret store
```

Unit tests run the app model on `SampleEngine` (no engine library is loaded), and never touch the network or a real account.

## Layout

- `app/build.gradle.kts`: the app (Android 10+, Compose), its client ids, and the `nimbraCore` task that brings in the engine
- `gradle/libs.versions.toml`: every dependency's version
- `app/src/main/java/com/riangle/nimbra/`
  - `MainActivity.kt`: the one activity: opens the engine, sign-in pages and their answers
  - `app/`: the root (Welcome, or the Inbox and its threads)
  - `features/`: one folder per screen (Welcome, Inbox, Thread); `features/setup/` is Set up from my computer: Android's own camera (camera2), and ZXing to read the QR code
  - `model/`: app state (`AppModel`), the sample mail and `SampleEngine`, dates and names as shown
  - `engine/`: the engine's host (its threads, folders, Keystore secret store, DNS resolver, OAuth config and errors), and `SharedEngine`, the process's one
  - `background/`: what runs outside a screen: notifications (`SystemNotifier`, their ledger `NotificationStore`, their answers), the background refresh (WorkManager) and usage counts
  - `design/`: colors, text styles, icons, avatars, pills and buttons, from the Figma kit
- `app/src/main/res/`: strings, fonts, and the kit's icons as vector drawables (`scripts/import-icons.py`)
- `app/src/test/`, `app/src/androidTest/`: unit and device tests
