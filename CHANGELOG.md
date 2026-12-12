# Nimbra for Android changelog

What changes in the Android app. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). The mail engine has its own, in [nimbra-core](https://github.com/nimbra-mail/core/blob/main/CHANGELOG.md).

## [Unreleased]

### New
- **Nimbra for Android begins.** A Kotlin and Jetpack Compose app on the same mail engine as the Mac and iOS apps (nimbra-core, through its Kotlin bindings): Welcome with Google and Microsoft sign-in in a Custom Tab, the Inbox with Gmail's split inbox and its unread counts, and threads with each message. Sign-ins are sealed by the Android Keystore, mail stays in the engine's encrypted store, and nothing goes to a backup. A debug build opens on sample mail with `--ez signedIn true`.
- **Add another address.** "Use another address" on Welcome, and Another address in the add-account sheet, add any IMAP account: Nimbra finds the servers and checks the password on both, or asks for them when it cannot (with the domain's usual names, the port moving with the security). Fastmail signs in with an API token, with a link to make one, and other JMAP servers with the password; IMAP stays a choice. A refused password says what to do, and for Gmail, Yahoo, AOL and iCloud links to how to make an app password; an iCloud+ address on your own domain asks for its iCloud address. The add-account sheet (Google, Microsoft or another address) shows the sign-in under way, and closing the sign-in page cancels it. Failures are alerts in the iOS app's words.
- **Anonymous usage counts**, as on the Mac and iOS: each time Nimbra opens, a release build sends one count to PostHog (EU) with the app version, `os: android` and the Android version, and whether it is the first open today. No ID that lasts, no address, nothing about your accounts or mail; never from debug builds. The README's Telemetry section shows the whole event.
