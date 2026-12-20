# Contributing to Nimbra for Android

Nimbra for Android is the Android companion to [Nimbra for Mac](https://github.com/nimbra-mail/desktop) and
[Nimbra for iOS](https://github.com/nimbra-mail/ios), written in Kotlin and Jetpack Compose. It follows the iOS app: same
features, same copy, same behaviour, so a change usually starts there.
It's small on purpose: fast, private, and nothing in it you didn't ask for. Thanks for wanting to help. This page is
the rules, and the things review keeps asking for, written down so you don't have to learn them there.

## What we take

Bug fixes are always welcome. For anything else (a new feature, a setting, a gesture, a restyle, a new provider),
open a [discussion](https://github.com/nimbra-mail/android/discussions) first and wait for a yes. Reviewing a pull
request takes longer than writing one, and a feature that doesn't fit gets declined however good the code is.

A crash, a regression, and something that shipped and behaves wrong are bugs. A new setting, a new gesture and a
restyle are features, even when the pull request calls them a fix.

The best help often isn't a pull request:

- **Duplicates.** Comment on the issue with a link to the original.
- **Fixed bugs.** If an open issue no longer happens on `main`, say so and give the commit.
- **A pull request that already covers your bug.** Test it and comment with what you saw. That beats a second one.

### Out of scope

- **Accounts, servers or sync of our own.** Nimbra talks straight to your mail provider. Nothing goes through a
  server of ours.
- **AI features in the base app.** Not now; open a discussion if you want to argue for one.
- **Bloat.** Anything that makes the app slower to open or heavier to use needs a very good reason.
- **Third-party packages** without a discussion first.

## Getting it running

You need JDK 17 and the Android SDK (Android Studio installs both).

```sh
./gradlew installDebug          # on a running emulator or device
adb shell am start -n com.riangle.nimbra/.MainActivity --ez signedIn true   # sample mail
```

The engine comes prebuilt from a nimbra-core release; no Rust is needed unless you change the engine. Never commit a
client id, a secret or a token: they go in the gitignored `local.properties`.

Where things live is in [Layout](docs/development.md#layout).

## What a good change looks like

### It matches the design and the iOS app

Every screen is drawn in [Figma](https://www.figma.com/design/s6tsR2l2X4MKmoA1dNlm4I/Nimbra?node-id=7409-376) first,
on the iOS page, and the Android app takes its frames with Android's own system pieces (Material sheets, predictive
back, the system bars and keyboard). A UI change looks like it was always there. Use `NimbraTheme.colors`, the
`NimbraTextStyle` styles and the building blocks in `design/` rather than new values, and match the spacing of the
screens next to it. "Looks close" isn't a match: compare screenshots at the same size, in light and dark, beside the
iOS app's.

Things review checks on every UI change:

- **Both themes.** Light and dark.
- **Font size.** Text is in sp and follows the size set on the phone; check the largest sizes too.
- **Kit icons.** The Figma kit's Lucide glyphs through `Icon(NimbraIcon.Name)`, never a Material icon in their place.
- **Accessibility.** Every icon-only control has a content description, rows read as one element, and selection is
  a state as well as a color.
- **Nothing snaps.** State changes animate, and respect the system's animation setting.

### It's simple

A bug that happens sometimes usually means two pieces of code disagree about who owns the state. Prefer the change
that removes code. A large change to save a little isn't worth it.

### Every setting is in the backup

Every setting a person can change in Settings travels in Settings › Backup. The engine's `Preferences` are in its
backup already. A setting the app keeps itself (`DeviceSettings`, or another store of its own) goes in `PhoneSettings`,
next to `DeviceSettings`, which writes it under the backup's `app.android` and checks it on import, with a test in
`PhoneSettingsBackupTest`. One left out on purpose says so in `PhoneSettings`' comment, with the reason. Never put a
secret in it.

### It's fast

Don't add work to launch or to the main thread, and keep views cheap to redraw. Anything cached has to stay correct.

### It's private and safe

- Secrets (sign-ins, tokens, passwords) live in the Keystore-sealed secret store only. Mail on disk goes through
  the engine's encrypted store, never shared preferences or a plain file, and nothing goes to a backup.
- Email HTML is untrusted: never run its scripts or load remote content it asks for by itself.
- TLS certificates are always checked.
- No new network calls beyond the user's own mail servers without a discussion first.

Found a security problem? Don't open an issue: see [SECURITY.md](SECURITY.md).

## Code style

- Kotlin, Jetpack Compose, `ViewModel` with `StateFlow`. Engine calls go through `EngineHost`, never on the main
  thread.
- The build adds no new warnings.
- One screen or component per file, in the folder it belongs to. Read the surrounding code first and match its
  naming and idioms, and the iOS app's names for the same things.
- Every user-visible string is a resource in `res/values/strings.xml`; mail content never is. No em dashes in copy.
- Doc comments say what a thing is for, in plain sentences, and the why goes in the commit message. Don't comment
  what the code already says.

## Testing

Reproduce the bug before you fix it, ideally with a test that fails. Then fix it and watch the same test pass.
Tests run the real code; a copy of the logic inside a test proves nothing about the app.

```sh
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest   # on a device or emulator
```

Never use a real mailbox in a test. Build fixtures with `example.com` addresses. Screenshots for issues, pull requests
and the README use the sample mail, never someone's real mail.

## Commit messages

Every commit follows [Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/):

```
<type>[optional scope]: <description>

[optional body]

[optional footer(s)]
```

- **Types:** `feat`, `fix`, `docs`, `style`, `refactor`, `perf`, `test`, `build`, `ci`, `chore`, `revert`.
- **Description:** lowercase, imperative mood, no period at the end. Say what changes for the user:
  `fix: keep the tab bar above the keyboard`, not `fix: update TabBar.swift`.
- **Scope** when it makes the area clearer: `feat(snooze): pick any time in the calendar`,
  `fix(thread): fold earlier messages after a reply`.
- **Body** for anything bigger than a one-liner: what changed and why, in plain sentences, after a blank line. When
  a change has several parts, describe each one.
- **Breaking changes** get a `!` after the type or scope and a `BREAKING CHANGE:` footer saying what breaks and what
  to do about it.

Pull requests are squashed when merged, so the pull request title becomes the commit subject on `main`. Write it as a
Conventional Commit too. CI checks it.

## Reporting a bug

Use the bug report form; blank issues are off, and feature ideas go to
[Discussions](https://github.com/nimbra-mail/android/discussions). The fastest bug to fix is one with a screen
recording. Include:

- the commit or version,
- your phone and Android version (or the emulator),
- the account type (Gmail, IMAP with the provider, Microsoft, or sample data),
- the steps, and how often it happens if it's only sometimes,
- the crash report, if it crashed.

Leave out real addresses, subjects and message text. Redact screenshots.

## Pull requests

- **Issue first.** Every pull request closes an issue: open one (or find it) before you start, and put
  `Closes #<issue>` in the description. Comment on the issue that you're taking it, so two people don't fix the same
  bug.
- **One problem per pull request,** with everything that fix needs: code, tests, docs. Cleanup, refactors and a
  second fix go in their own pull requests.
- **Show that it works.** Under Verification, say how you reproduced the bug and what you saw after the fix, with
  screenshots in light and dark, or a video for anything about motion or timing. "Tests pass" is not evidence.
- **Keep it green and mergeable.** CI (build, tests, the title check) passes, and the branch rebases cleanly on
  `main`.
- **Update the docs** a user would read: the README when what the app does changes, and [docs/development.md](docs/development.md) when how it is built changes.
- We don't owe a review or a merge, and a good pull request can still wait. Sometimes your work lands in a different
  shape; you stay on it as a `Co-authored-by:` trailer.

Releases, version bumps and anything posted publicly are the maintainer's job. Don't bump the version in a pull
request.

## Working with a coding agent

Using one is fine. Point it at this file, the README and [docs/architecture.md](docs/architecture.md) first. Check its diff yourself before
you open the pull request: you're the one answering for it. For risky logic (sync, sending, encryption, sign-in),
get a second review before and after, and reproduce each finding before acting on it. Never let an agent near a real
mailbox or your accounts while it tests.

## Licensing of contributions

By submitting a contribution, you agree that it is licensed under the same terms as the project: the GNU General
Public License v3.0 or later ([LICENSE](LICENSE)), with the app store permission in
[APP_STORE_EXCEPTION.md](APP_STORE_EXCEPTION.md). You keep your copyright. There is no contributor license agreement
to sign.
