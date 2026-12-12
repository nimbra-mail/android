<div align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset=".github/assets/icon-dark.png" />
    <img src=".github/assets/icon-light.png" alt="Nimbra" width="128" height="128" />
  </picture>

  <h1>Nimbra for Android</h1>

  <p><strong>Blazing fast mail. No bloat.</strong></p>

  <p>
    A native email app for Android phones, and the companion to <a href="https://github.com/nimbra-mail/desktop">Nimbra for Mac</a> and <a href="https://github.com/nimbra-mail/ios">Nimbra for iOS</a>, written in Kotlin and Jetpack Compose.<br />
    The same mail engine as the other two, and your mail kept on your phone.
  </p>

  <p>
    <img src="https://img.shields.io/badge/Android-10%2B-3ddc84?style=flat&logo=android&logoColor=white" alt="Android 10 or newer" />
    <img src="https://img.shields.io/badge/Kotlin-2.4-7f52ff?style=flat&logo=kotlin&logoColor=white" alt="Kotlin 2.4" />
    <img src="https://img.shields.io/badge/UI-Jetpack%20Compose-8b7cff?style=flat" alt="Jetpack Compose" />
    <img src="https://img.shields.io/badge/status-early-555?style=flat" alt="Early" />
    <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-3da639?style=flat" alt="MIT license" /></a>
    <a href="https://nimbra.me/discord"><img src="https://img.shields.io/badge/chat-Discord-5865F2?style=flat&logo=discord&logoColor=white" alt="Discord" /></a>
  </p>

  <p>
    <a href="#where-it-stands">Where it stands</a> ·
    <a href="#get-it">Get it</a> ·
    <a href="#privacy">Privacy</a> ·
    <a href="#telemetry">Telemetry</a> ·
    <a href="docs/development.md">Development</a> ·
    <a href="CONTRIBUTING.md">Contributing</a> ·
    <a href="https://nimbra.me/discord">Discord</a>
  </p>
</div>

<p align="center">
  <img src=".github/assets/showcase.png" alt="Nimbra on Android: three screens under the line Blazing fast mail, no bloat. A conversation with the subject in its header, the inbox with its split inbox chips and unread counts, and Welcome with Connect your inbox." />
</p>

## Where it stands

Nimbra for Android has just started. It runs [nimbra-core](https://github.com/nimbra-mail/core), the Rust mail engine the Mac and iOS apps run, and follows the iOS app screen by screen, from the same Figma designs. What is here today:

- **The real engine on the phone.** nimbra-core built for Android (arm64 and x86_64) and called through its Kotlin bindings, with sign-ins sealed by the Android Keystore and lookups through the system's DNS.
- **Google and Microsoft sign-in** on their own pages, in a Custom Tab, for builds made with client ids.
- **Any other address.** IMAP accounts with their servers found (or typed in), Fastmail with an API token and other JMAP servers with the password, and app passwords explained where a provider asks for one.
- **Split inbox.** A Gmail account's Primary, Updates, Promotions and Social as chips, each with its unread count, and threads under Today and Earlier.
- **Threads.** The subject in Geist, then each message with its sender, time and text.
- **Staying current.** In front, the inbox is brought up to date when the server says something changed (IMAP IDLE, Gmail's live updates) or the check interval passes; in the background, every 15 minutes at most.
- **New mail notifications.** One for each new conversation, with the sender, subject and first words, Done and Mark as read on it, and a tap that opens the thread. Asked for at the first new mail, never at launch. Local only: push needs the relay to speak FCM first.
- **Inbox zero.** The aurora, a falling star now and then, and a new line each day.
- **Nimbra's look.** The Figma file's colors, Geist and Instrument Serif, the kit's Lucide icons, light and dark.

Next, in the order the iOS app has them: actions and swipes, Compose and sending, snooze, search, settings. Each one ports the iOS app's behaviour and copy, so the apps stay in step.

## Get it

Nimbra for Android isn't on Google Play yet. To try it, build it with Android Studio or Gradle:

```sh
git clone https://github.com/nimbra-mail/android
cd android
./gradlew installDebug       # on a running emulator or a phone with USB debugging
```

Or open the folder in Android Studio and run the `app` configuration. You need JDK 17 and the Android SDK (Android Studio installs both). No Rust is needed: the engine comes prebuilt from a [nimbra-core](https://github.com/nimbra-mail/core) release, checked against its SHA-256.

To look around without an account, start the debug build on sample mail:

```sh
adb shell am start -n com.riangle.nimbra/.MainActivity --ez signedIn true
```

[Developing Nimbra for Android](docs/development.md) has sign-in with your own client ids, and how to build against your own copy of the engine.

## Privacy

- **Your mail stays on your phone.** Nimbra talks straight to your mail provider, with no server of its own in between.
- **Secrets sealed by the Keystore.** Sign-ins and passwords are encrypted with AES-256-GCM under a key that lives in the Android Keystore and never leaves it, and kept in the app's own storage. Mail lives in the engine's encrypted store. Neither is ever in a backup or a device transfer, in logs or in the repo.
- **Your own resolver.** Finding an address's servers asks the system's DNS (Private DNS included), never a DNS-over-HTTPS service of ours.
- **Sign-in pages in your browser.** Google's and Microsoft's pages open in a Custom Tab, never in a web view the app could read. The answer comes back only to a sign-in the app started, and only once.
- **Checked connections.** Every connection is TLS, with certificates checked against Mozilla's roots; cleartext traffic is off for the whole app.

## Telemetry

Nimbra counts two things, anonymously, as the Mac and iOS apps do: how many Android phones open it each day, and how many times it's opened. Each time Nimbra comes to the front, it sends this one event to [PostHog](https://posthog.com), hosted in the EU:

```json
{
  "api_key": "<Nimbra's PostHog project key: public, and can only send events>",
  "event": "app_opened",
  "distinct_id": "<random, new for every event>",
  "properties": {
    "$process_person_profile": false,
    "$geoip_disable": true,
    "first_today": true,
    "app_version": "0.1.0",
    "os": "android",
    "os_version": "16"
  }
}
```

- `os` is `android`, as the other apps' are `macos`, `windows`, `linux` and `ios`, and `os_version` is the Android major version.
- `first_today` is true on the first open of the day on that device. Counting those gives daily users; counting every event gives opens. The day of the last open is kept on the device and never sent.
- `distinct_id` is random and new every time, so two opens can't be linked to each other or to you. `$process_person_profile: false` tells PostHog to keep no profile, and `$geoip_disable: true` to skip working out where you are.
- **Never sent:** your name, your addresses, your accounts or which providers you use, anything about your mail (senders, subjects, counts, labels), what you do in the app, crash data, or any ID that lasts beyond one event.
- Nothing is sent from debug builds, test runs, builds made without `NIMBRA_POSTHOG_KEY` (any build you make yourself), or while you're offline. Settings › Privacy & Security › Anonymous usage counts turns it off, as on iOS, once the Settings screen arrives.

[`background/UsageCounts.kt`](app/src/main/java/com/riangle/nimbra/background/UsageCounts.kt) is all of the code, and its tests fail if the event ever carries anything more.

## Documentation

- [Developing Nimbra for Android](docs/development.md): building, sign-in, the engine, tests and where things live
- [Architecture](docs/architecture.md): the layers, and where a feature plugs in
- [CONTRIBUTING.md](CONTRIBUTING.md): what a good change looks like, and the commit style

## Contributing

Bug fixes are welcome; for anything bigger, start a discussion first. The app follows the iOS app, so a feature lands here the way it works there. [CONTRIBUTING.md](CONTRIBUTING.md) has how to run it, what a good change looks like, and the commit style ([Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/)).
Found a security problem? Report it privately: see [SECURITY.md](SECURITY.md).
Questions or ideas? Talk to us on [Discord](https://nimbra.me/discord).

## License

[MIT](LICENSE). Geist and Instrument Serif are under the [SIL Open Font License](licenses/).
