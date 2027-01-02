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
    <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-3da639?style=flat" alt="GPL-3.0 license" /></a>
    <a href="https://nimbra.me/discord"><img src="https://img.shields.io/badge/chat-Discord-5865F2?style=flat&logo=discord&logoColor=white" alt="Discord" /></a>
  </p>

  <p>
    <a href="#features">Features</a> ·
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

## Features

Nimbra for Android is early, and matches [Nimbra for iOS](https://github.com/nimbra-mail/ios) feature for feature, on the same mail engine as the Mac app.

- **Your accounts.** Gmail and Google Workspace, Outlook.com and Microsoft 365 through their own sign-in pages, and any other address with its IMAP and SMTP servers, found for you or typed in, or JMAP (Fastmail and others). Several at once, in the order you choose, with All inboxes.
- **Split inbox.** Any account's inbox divided into People, Notifications and Newsletters, or Important and Other, as chips with their unread counts, or left whole, and threads under Today and Earlier.
- **Threads that read well.** Earlier messages folded into one line each, the latest in full with its attachments, and HTML mail in a locked-down view with remote images only when you allow them.
- **Gatekeeper.** The first mail from someone you don't know waits out of your inbox, without a notification, until you accept or block them, with Undo; turn it on for each account in Settings.
- **Group mail by sender.** Turned on in Settings › Appearance, the conversations with one person or service share one row, to read, move or put away together.
- **One tap for the usual.** Done, Snooze, Trash, Reply and More float at the bottom of every thread, and arrows at the top go to the next one. When several people got the email, Reply asks whether to answer one or all. Swipe a row for Done, Snooze or Trash, or touch and hold it for the rest.
- **Snooze and reminders.** Later today, tomorrow, this weekend or next week, or any date and time; **Only if nobody replies** makes it a reminder, and it comes back on time.
- **Writing.** From any account or address, recipients as chips with suggestions, the signature under what you write, a formatting bar, attachments, Undo after Send, and Send later, with a Scheduled list of what is waiting.
- **Templates.** Keep the messages you write often, pictures too, and add one from the composer's bar or start a new message from it in Mailboxes. Every account uses the same ones, and a settings backup carries them.
- **Search, labels and blocking.** Search every account at once or just one, and the people you write with, labels as a tree you can edit and nest, and a sender's mail straight to Blocked.
- **Filters.** New mail sorted as it arrives, by sender, recipient, words or attachment: out of the inbox, read, starred, labeled, moved or in Trash, and on the mail you already have too if you want.
- **Notifications and staying current.** New mail as it lands while Nimbra is open, and every 15 minutes in the background, with Done and Mark as read on each notification (after you unlock).
- **Inbox zero.** The aurora, a falling star now and then, and a line for the day.
- **Your language.** Nimbra speaks 25 languages, the same as on the Mac, and follows your phone's language or the one you pick for it in Settings.
- **Settings and themes.** Six color themes in light and dark, profile picture sources, signatures and addresses per account, and senders' pictures and your contacts, only if you want them.
- **Tablets and foldables.** The sidebar, list and thread side by side on a tablet, two columns across a foldable's hinge, and keyboard shortcuts.

- **Push.** Gmail and Microsoft accounts get new mail the moment it arrives, even while Nimbra is closed, through Nimbra's push relay and Firebase Cloud Messaging, in a build made with Firebase set up ([Developing](docs/development.md#push)). The relay never sees your mail: it only wakes the phone, which fetches and notifies itself. Accounts with their own servers, and builds without Firebase, keep the background check.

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
- **Push without your mail.** A push from Nimbra's relay carries an account's random hint and an id, never an address, a subject or a sender, and is data only, so neither Google nor the system shows anything of it: Nimbra fetches and notifies itself. Firebase is only Cloud Messaging, started by the app when push is on, with no analytics.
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

Nimbra is free software, licensed under the GNU General Public License v3.0 or later ([LICENSE](LICENSE)), with an additional permission for app stores ([APP_STORE_EXCEPTION.md](APP_STORE_EXCEPTION.md)): anyone may ship Nimbra or a fork through the App Store, Google Play or the Microsoft Store, as long as its source stays available under the same license. Versions released before this change were MIT ([docs/license-history/MIT-LICENSE.txt](docs/license-history/MIT-LICENSE.txt)).

Geist and Instrument Serif are under the [SIL Open Font License](licenses/).
