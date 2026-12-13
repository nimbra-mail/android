# Architecture

Nimbra for Android is a Jetpack Compose app over [nimbra-core](https://github.com/nimbra-mail/core), the mail engine every Nimbra app shares. The engine does the mail: accounts, sign-in, servers, the encrypted store, listing, sending. The app shows it and keeps it current. It is laid out like the iOS app, layer for layer, so a change in one ports to the other.

```
Screens (Compose)                    features/*, design/*
        │  read AppState, call AppModel
AppModel (ViewModel, StateFlow)      model/AppModel.kt
        │  engine(accountId) { … }
EngineHost                           engine/EngineHost.kt
        │  engine threads: off the main thread and Dispatchers.Default
MailEngine (interface)               engine/MailEngine.kt
        │
com.riangle.nimbra.core.Engine       (Rust, UniFFI + JNA) + KeystoreSecretStore, SystemDnsResolver, EngineFolders
```

| iOS                          | Android                              |
| ---------------------------- | ------------------------------------ |
| `AppModel` (`@Observable`)   | `AppModel` (`ViewModel`, `StateFlow<AppState>`) |
| `EngineHost`, `BlockingWork` | `EngineHost`, `engineThreads`        |
| `MailEngine`, `SampleEngine` | `MailEngine`, `SampleEngine`         |
| `KeychainSecretStore`        | `KeystoreSecretStore`                |
| `SystemDNSResolver`          | `SystemDnsResolver`                  |
| `NimbraTextStyle`, color sets | `NimbraTextStyle`, `NimbraColors`   |
| `Icon(.name)`                | `Icon(NimbraIcon.Name)`              |
| `Localizable.xcstrings`      | `res/values/strings.xml`             |

## The engine layer (`engine/`)

- **`EngineHost`** owns the engine for the app's lifetime. `EngineHost.live(context)` opens it off the main thread in the app's own folders, with the Keystore secret store and the system's DNS resolver; the engine keeps its folders for the process's life, so there is one per process. Every call goes through `call { engine -> … }`, which runs it on an engine thread, tries a busy call again after 2, 4, 8, 16 and 30 seconds, and maps what it throws to a `MailError`.
- **Engine threads.** Every engine method blocks, some for as long as a server takes. They run on a cached thread pool of their own, never the main thread or `Dispatchers.Default`, side by side: the engine guards its own state, and a quick read of the store must not wait behind a slow refresh.
- **`EngineFunctions`**: the engine's free functions the app calls (what undoes an action, whose remote images load, the snooze times, a typed time, an unsubscribe link, fetching a remote image), behind an interface on `EngineHost` so the sample mail never reaches the web and the JVM tests, which have no native engine, can answer them.
- **`MailEngine`** is `EngineInterface`, the engine's whole generated interface, which `Engine` implements. The app never names `Engine` elsewhere, so previews, the demo and tests run on `SampleEngine`, which delegates to `unsupportedEngine()` (every call throws `Unsupported`) and overrides only what it serves.
- **`KeystoreSecretStore`**: each secret sealed with AES-256-GCM under a non-exportable Keystore key, its service and account bound in as associated data, in a file named by their SHA-256 under `noBackupFiles/secrets`. `NotFound` and real errors stay apart; errors name only the step, and nothing is logged.
- **`SystemDnsResolver`**: MX and TXT lookups through `android.net.DnsResolver.rawQuery`, five seconds at most, answers read by `DnsMessage`.
- **`EngineFolders`**: `noBackupFiles/nimbra` for the store and settings, `cache/nimbra` for what can be fetched again. Backups and device transfers exclude everything (`data_extraction_rules.xml`).
- **`OAuthConfig`**: the client ids from `local.properties` (through `BuildConfig`), checked for shape, and each provider's redirect.

## The engine on Android

nimbra-core's `scripts/build-android-core.sh` builds `nimbra-ffi` with cargo-ndk for arm64-v8a and x86_64 (API 29), and generates the Kotlin bindings (package `com.riangle.nimbra.core`) from the library's metadata, as `build-ios-core.sh` does the Swift ones. On Android the engine differs from iOS in two places, both in core:

- SQLCipher uses OpenSSL's libcrypto, built from source into the engine (there is no CommonCrypto or system libcrypto to link).
- TLS checks certificates against Mozilla's roots only, for now: the system's verifier on Android needs JNI set up by the app first.

## AppModel (`model/`)

One `AppModel` per activity, holding an immutable `AppState` in a `StateFlow`. Screens read the state and call the model; strings stay in the screens (a `Notice` is worded by the screen from resources). As on iOS, `AppModel.kt` holds the state, `start` and the error handling, and each area is a file of extension functions: `AppModelAccounts.kt`, `AppModelMailboxes.kt`, `AppModelReading.kt`, one per iOS `AppModel+<Area>.swift`.

**Listings.** `listings[ListingKey(account, mailbox)]` holds any mailbox's threads as far as they are listed; `ListingKey.every(mailbox)` (an empty account) is every account's merged, and `ListingKey.allInboxes` is All inboxes. `showListing(key)` loads what the device keeps (`cachedThreads`, or `cachedAllInboxes`/`cachedEveryMailbox`), then `refresh` brings it up to date with the account's mailboxes and counts; `loadMoreMailbox(key)` adds the next page (a merged list asks each account for a page more). The Inbox tab lists every account's inbox merged on the phone (`inboxMergesAccounts`), or the account picked in its menu.

**Split inbox.** A Gmail account has chips: Inbox (the whole inbox, `split == null`), then Primary, Updates, Promotions and Social, each with its unread count from `cachedCounts`.

**Errors.** `engine(accountId, report) { … }` returns null on failure: offline sets `isOffline` (never an alert), a gone sign-in adds the account to `signedOut`, and `report = true` (what the person did) shows `alert`, a `MailError` the root shows with its title and words, as the iOS app's alerts. `reached(account)` clears the first two when a call got through. The model hands words to screens as `Words` (a string resource, or the engine's own words), so every string the app writes stays a resource.

**Reading.** `open(key)` reads a thread's messages into `opened` (what the device keeps, else the server's), reads its neighbours ahead, and marks it read as Preferences say. Done, Trash, Move to Inbox and snoozing take the thread out of every listing at once and offer Undo in a `Toast`; a refusal puts it back. HTML mail shows in `features/thread/web/MailWebView`: a WebView with no JavaScript at all (the mail's or Nimbra's), a Content-Security-Policy that blocks everything remote, every request answered by the app (only `nimbra-image:` ones, with the engine's fetch, once images are allowed), no navigation, files, storage or cookies. What iOS's own scripts do is done without one: images are pointed at the scheme in the HTML, wide mail is fitted by the view's overview mode, and light mail is darkened by the system's algorithmic darkening. Attachments are written under the cache's `attachments/` (`AttachmentFiles`) and handed to other apps one file at a time through the FileProvider.

**Writing.** `AppState.composer` is the message being written (`Composer`, a state holder whose fields are Compose state, as iOS's `@Observable` one), shown over the tabs by `features/compose/ComposeScreen`; back is iOS's swipe down (closes and saves to Drafts), and only Close asks. It opens from the Compose button (`startCompose`), an answer (`startAnswer`), a Drafts row (`openDraft`: `draft` by its id for one saved here, else `draftForThread`) or a `mailto:` link (`openMailto`, from mail and from other apps' intents), and saves itself once typing pauses (`saveDraft`, which answers the draft's id and thread; Gmail moves a draft that is not a reply to a new thread at every save, so `savedDrafts` keeps every thread it was listed under). Send holds the message for the undo time (`queueSend`, `OutgoingSend`) with Undo and a countdown in the toast; offline it waits (`waitForConnection`) and goes with `catchUp`, and an earlier run's mail comes back through `unsent`. Send later is `scheduleSend` and `sendDue`; `catchUpOutbox` and `outboxDeadline` are what `stayOnTime` and the background refresh call. The message is edited in `ComposeEditor`: the Mac's editor page (`assets/compose_editor.html`, the one iOS runs) in a web view that runs only that page's own script, answers every request itself and serves only the page, follows no link, and talks to the app through a `WebMessageListener` on the page's own origin. The HTML a message is saved and sent as, and a saved draft taken apart again, are the engine's (`messageHtml`, `messageHtmlQuoting`, `draftParts`, `splitDraftHtml`, `textToHtml`, on `EngineFunctions`), so quoted and forwarded mail only reaches the editor as the engine made it.

**Sign-in.** `signIn(provider, again)` asks the engine for the provider's page and sends it to `MainActivity`, which opens it in a Custom Tab; `isSigningIn` stays on until it ends. The redirect comes back through the manifest's intent filters to `finishSignIn(uri)`, which takes it only while a sign-in started here waits for that scheme, and only once. The app coming back to the front without an answer means the page was closed: `signInPageClosed()` cancels the sign-in, which is no failure.

**Adding an account.** `addingAccount` opens the add-account sheet (09 · Add account, or straight to 10 · IMAP setup from Welcome). IMAP setup's steps live in `ImapSetup`, a state holder the screen owns (as iOS's `@State`), which calls the model's `discoverServers`, `discoverJmap`, `addImapAccount`, `addJmapAccount` and `addJmapPasswordAccount`; a refused password comes back as a `PasswordRefusal` with the provider's app-password help.

## Staying current and notifications

**One engine per process.** `SharedEngine` opens the engine once; the activity's model, the background refresh and a notification's answer all use it. `BackgroundModel` hands background work the model on screen when there is one, so what it changes shows at once, else a model of its own over the shared engine with the same `Upkeep` (the notifier, the notification store, the refresh scheduler and the clock).

**In front** (`AppModelRefresh.kt`, iOS `AppModel+Refresh.swift`). The root runs `stayCurrent` while the app is started (`repeatOnLifecycle(STARTED)`, started over when another account is shown): `refreshAll` brings every account's inbox and counts up to date, then it waits on the shown account's `ChangeWatch` (the engine's `watch`) at most `checkIntervalSeconds`, and refreshes again; offline, it waits for the network (`NetworkPath`, the default network's `ConnectivityManager` callback, which `followNetwork` keeps in `hasNetwork`), then tries again after 2, 5, 10, 20 and 30 seconds. OFFLINE shows (`showsOffline`) only with no network or once two of those tries failed too (`isOfflineConfirmed`), so a call that fails while Android is still handing the app its network is not shown. After each refresh the inbox's 10 newest threads are read ahead (`readInboxAhead`), as an opened thread's neighbours are (`prepareNeighbours`, in the list shown last, `lastShown`, else the inbox, another listing, Search's results or the snoozed ones). An opened thread that finds the app offline waits for the network (10 seconds at most) before it says it could not be loaded, and is read again once the connection or the network is back (`retryUnreadable`). A cancelled wait cancels the watch, which frees its engine thread. `stayOnTime` catches the outbox up on coming to the front, then wakes snoozes and catches the outbox up (`catchUpOutbox`: an earlier run's unsent mail, send later, what waited for the connection) at the soonest deadline (`pendingWork` and `outboxDeadline`); it is the app's one outbox loop. `learnContacts` runs alongside. Leaving the front, `enteredBackground` sets the badge, flushes and asks for the next refresh; toasts the outbox shows meanwhile are kept until `enteredForeground`.

**In the background** (`AppModelBackground.kt`, `background/BackgroundRefresh.kt`). WorkManager runs `RefreshWorker` every 15 minutes at most with a network, and once more at the soonest deadline when it comes sooner (`BackgroundRefresh.earliest`). It runs iOS's background refresh: `wakeDue`, `checkForChanges`, notifications read elsewhere taken away, the outbox (`catchUpOutbox`, which posts no notification), within a budget, then the badge, a flush and the next refresh asked for.

**Notifications** (`AppModelNotifications.kt`, iOS `AppModel+Notifications.swift`). After each refresh, `checkForNewMail` asks each account's server what is new since its cursor (kept in `NotificationStore`, as the per-account switches and whether 16 · Ask was shown); the engine names the first few new threads (never blocked senders) and counts the rest, and `MailNotification.newMail` words them. Each is posted under its `acct:<account>:<thread>` id as its tag, so a thread never shows twice, and only alerts once; an account's are bundled under a silent summary of their own (Android bundles a group only under one). One check runs at a time in the process. The first new mail in front brings up 16 · Ask, then Android's own prompt (Android 13 and later). A tap opens the thread in the Inbox (`notifiedThread`), its buttons (Done and Mark as read, and Delete when turned on in Settings, kept in `NotificationStore.buttons`) run without opening the app (`NotificationActionReceiver`), and a thread read elsewhere loses its notification once the inbox lists it read. New mail wears its sender's picture when one is found within three seconds (`withPictures`, shown as the large icon). The snoozes' returns notify at their time: `scheduleSnoozeReturns` (in front, leaving it, after a background refresh, whenever the snoozes, the per-account switches or Preferences change) sets an alarm for each, the soonest 64 (`SnoozeAlarms`, `SnoozeReturnReceiver`), and takes back those unsnoozed, answered or of an account switched off. They are exact where Android lets Nimbra set exact alarms (`SCHEDULE_EXACT_ALARM`, granted at install on Android 12 and 13, never asked for after), otherwise allowed while idle but inexact, so one can show a few minutes late while the phone dozes. `wakeDueSnoozes` then shows only the returns whose alarm did not go off (`NotificationStore.scheduledReturns`, `pendingReturns`), so none shows twice and one lost to a restart still shows.

**Push** (Gmail Pub/Sub, Microsoft Graph) is not on Android: the push relay (`nimbra-mail/push`) only speaks APNs. It needs FCM support in the relay before the app can register for it.

## Settings, pictures and contacts

**Settings** (`features/settings/`, `AppModelSettings.kt`) is a full-height sheet with its own pages, opened from the account menu in Inbox and Mailboxes (`openSettings`, `showsSettings`). Switches and menus change one of the engine's `Preferences` (`setPreference`): shown at once, put back with an alert when refused, and reading and the badge follow what was kept. What the engine does not keep (the theme and its colors, the Contacts switch, Anonymous usage counts) is `DeviceSettings`, in the app's own preferences. The colors (`ThemeColors`, the Mac's palettes) make `NimbraColors` through `NimbraTheme(dark, theme)`, so every screen, the accent and the primary fill follow them.

**Senders' pictures** (`SenderPictures`, iOS's port): an avatar (`SenderAvatar`) shows its initials, then says it shows (`show`) and goes (`hide`) with a slot of its own; what the device keeps is read for the frame's avatars in one call (`cachedSenderPictures`), the rest asked of the network four at a time, each decoded at its size on an engine thread (`Images.avatar`). A miss waits a day; a failure is asked again when the app is back in front or online. The sources (Profile Pictures) are `avatarSources`. **Account pictures** (`AppModelAccountPictures.kt`): the one chosen with the system's photo picker (scaled to a JPEG first, `AccountPicture`), else the provider's photo, decoded once into `accountPictures`; `ownPicture` puts them on the user's own mail.

**Contacts** (`SystemContacts`, `engine/DeviceContacts`): off until turned on in Privacy & Security, which is the only time READ_CONTACTS is asked. While on and allowed, the cards are read off the main thread (`ContactsContract`, photos as `ContactThumbnail`) and handed to the engine (`setSystemContacts`) at launch, back in front and two seconds after a change (a `ContentObserver`); off, refused or cleared, the engine forgets them (`clearSystemContacts`). The demo reads `SampleContactSource`'s cards, never the phone's.

## Adding a feature

1. **An engine call.** Every engine method is already on `MailEngine`. Give `SampleEngine` an answer for the ones the demo and tests need.
2. **Model.** Add the state to `AppState` and the methods to `AppModel<Area>.kt` as extension functions on `AppModel`. Call the engine through `engine(accountId)`; use `reached` after a call that proved the server answers.
3. **Screen.** `features/<screen>/`, built from its Figma frame with the components in `design/`, as the iOS screen does it.
4. **Tests.** JUnit in `app/src/test`, on `SampleEngine`.
