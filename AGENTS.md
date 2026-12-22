# AGENTS.md

> See [AGENTS.universal.md](./AGENTS.universal.md) and [AGENTS.android.md](./AGENTS.android.md) for shared conventions.
> Refresh: `make standards`

---

## Overview

`wallet` is an Android app (Kotlin, Jetpack Compose, personal sideload) for
loyalty cards, vouchers, gift cards, tickets, boarding passes and parcels.
Cards live in a local SQLite database and open in one tap, with full
brightness one more tap away; the phone's Google backup keeps a copy. Time-based rules
archive used and past cards and surface the card needed next in the grid,
a notification, two widgets and a Quick Settings tile. It is built for a
Galaxy A56 on One UI 9 (Android 17). The design, decisions and plan are in
`docs/design-options.html`.

---

## Where the details are

| Working on | Read |
|---|---|
| why storage, backup, codes, the grid's layout and order, dates, grouping, tickets, favourites, sharing, parcels or live flights work as they do | [docs/design-decisions.md](docs/design-decisions.md) |
| the design, the decisions and the roadmap as one page | [docs/design-options.html](docs/design-options.html) |
| the options compared for one feature: style, one-handed use, favourites, dates, flight info, icons, parcel returns, card kinds | the matching `docs/*.html` page (listed under Architecture) |
| what the user sees: setup, backup, live flight info, releases | [README.md](README.md) |

---

## Architecture

```
app/src/main/java/io/github/jsnjack/wallet/
  core/                     Plain Kotlin, no Android types; everything here has JVM tests
    Card.kt                 Card, CardKind, CodeFormat, Detail, Flight, Usage
    CardDraft.kt            The add/edit form's state, validation, boarding-pass fill-in, conversion to a Card
    DayTime.kt, Money.kt    Date with optional time (no zone); euro balances
    Bcbp.kt                 IATA boarding pass barcode text → passenger and legs
    Pkpass.kt               Apple Wallet .pkpass zip → CardDraft
    PassStrings.kt          A pass's translations (`en.lproj/pass.strings`) and which one suits the phone
    Airports.kt             IATA code → city table parsing
    Agenda.kt               Archive, retention, "Up next", reminders, next change
    CardGroups.kt           One flight's passes, one show's tickets, one pickup point's parcels: one tile, swipe
    CodeNumbers.kt          GS1 check digits, format guess for typed numbers, display grouping
    CodeMatrix.kt           ZXing: code → BitMatrix with no quiet zone
    CardLooks.kt            Text contrast, palette, colour for a name, monograms, hex
    Brands.kt               Bundled shop list for name suggestions and colours
    CardList.kt             CardOrder (A–Z or most used), search, favourites, quick access (favourites then most used)
    CardVersions.kt         "Last changed" times on save, edit and delete; which imported copies are newer
    CodeChoice.kt           One code per text, square codes first; the other format is altFormat
    TicketText.kt           E-ticket text (English, Dutch) → event name, date and time, door details, venue and address
    CardText.kt             A short note as a label under the name; a pass's reference under a long code
    DetailRows.kt           Ticket details in rows of up to four, wider for long values
    CardPlace.kt            A card's venue, address or coordinates as a maps search
    CardDates.kt            "Coming up" cards (every ticket; start or end within 30 days), their days and the date chip
    CalendarEntry.kt        A ticket's event for a calendar app: title, start, place
    Parcels.kt              Pickup and return details; guessed name and pickup date
    ParcelText.kt           Parcel email text → pickup or return, shop, carrier, date, place, PIN
    ParcelReminders.kt      Repeats: daily for pickups, every 3rd day for returns
    LiveFlight.kt           FlightRef (one flight on one day), LiveFlight, FlightCheck
    FlightStats.kt          flightstats.com flight tracker JSON → LiveFlight
    FlightLookups.kt        When to look a flight up, changes worth an alert
    FlightProgress.kt       A flight's day as a 0–100 progress bar, and when to redraw it
    CardJson.kt             Card format v4 (export bundle, database JSON columns)
    DraftJson.kt            Form drafts as JSON for the app's saved state (never in files)
    ExportCrypto.kt         Export file encryption: PBKDF2-HMAC-SHA256 + AES-256-GCM
  store/
    CardDatabase.kt         SQLiteOpenHelper v4: cards and usage counts; upgrades only add columns
    CardStore.kt            In-memory cards with write-through, StateFlows for the UI
    AppSettings.kt          Card order, archive retention, notifications, reminders already posted, live flights switch
    FlightStore.kt          Latest lookup per flight and the retry time after a failure
  flight/
    FlightStatsClient.kt    GET of one flight from flightstats.com's tracker data, no key
    FlightUpdater.kt        Due lookups (FlightWorker), lookup on opening a pass, scheduling
    FlightText.kt           Status labels shared by the code screen, Now Bar and notifications
  platform/
    CodeReader.kt           zxing-cpp: camera frames, images and PDF pages → ReadCode
    ReturnImageText.kt      ML Kit text recognition: a parcel email screenshot → text for ParcelText
    AirportTable.kt         Loads assets/airports.tsv once
    DayTimeText.kt          A date and time as text, for the screens and the widget
    CodeBitmaps.kt          BitMatrix → 1-pixel-per-module Bitmap, LRU cached
    Shortcuts.kt            Dynamic (top 3) and pinned launcher shortcuts
    Biometrics.kt           Framework BiometricPrompt (strong biometric or screen lock)
    CardShare.kt            A card as a picture (name, pixel-exact code, number) for the share sheet
  surface/
    Surfaces.kt             Refresh of everything outside the app; AgendaWorker runs it at the next change
    Notifier.kt             "Today" ongoing notification (Live Update on 36.1+, flight progress bar on 36+),
                            event and expiry reminders, flight change alerts (ParcelNotifications.kt: parcels)
    Widgets.kt              RemoteViews widgets: Up next (4×1) and Favourite cards (4×2)
    WalletTileService.kt    Quick Settings tile
  ui/
    WalletViewModel.kt      Screen stack, actions, imports, snackbar events, export/import
    WalletRoot.kt           Shows the top screen, snackbar, code chooser, notification permission request
    ImportPickers.kt        Screenshot and pass/PDF pickers, remembered by a screen that stays open
    GridScreen.kt           Bottom-up grid, favourites rail, Now Bar, ⋯ and long-press sheets
    CodeScreen.kt, ScanScreen.kt, CardFormScreen.kt
    ArchiveScreen.kt, SettingsScreen.kt   Full-height bottom sheets (ArchiveSheet, SettingsSheet)
    CardParts.kt            Big-type CardTile and MiniTile, pixel-exact CodeImage, DetailGrid, dates, usage text
    OneUi.kt                One UI parts: TitleBar, Group/GroupRow, WalletSwitch, WalletChip, WalletField, ToastSnackbar,
                            WalletSheet, SheetRow, ConfirmSheet, BottomButtons
    Theme.kt                Material 3 scheme and shapes from res/values(-night)/colors.xml (One UI teal)
  MainActivity.kt           Compose host; routes shortcut and share intents; holds the first frame until cards load
  WalletApplication.kt      Lazy CardStore, settings, flight lookups and surfaces; on-demand WorkManager
app/src/main/assets/airports.tsv   Bundled airport table (make airports)
scripts/airports.sh                Builds it from OurAirports (public domain)
docs/design-options.html           Design, decisions and roadmap (bunk-gui page)
docs/design-decisions.md           Each design decision, with its date and the options it replaced
docs/*.html                        Options compared: style-storybook, one-hand, favourites, dates,
                                   flight-info, icons, parcel-returns, card-kinds
```

External services:
- Android's Google backup (Auto Backup, `data_extraction_rules.xml`): the
  card database and settings, about once a day; no code of our own.
- `www.flightstats.com/v2/api-next/flight-tracker/{airline}/{number}/{y}/{m}/{d}`:
  the JSON behind flightstats.com's tracker pages, no key; unofficial.
- Google Play Services: downloads ML Kit's text recognition model the first
  time a screenshot's text is read (`ReturnImageText`).

---

## Key Flows

1. **Open a card.** `WalletViewModel` loads `CardStore` on start (the first
   frame waits). A tap pushes `Screen.Code`; `CodeScreen` fixes its
   pages when it opens (the card's group from `CardGroups`, or the card
   alone), keeps the screen on, and counts a use after one second on a
   page.
2. **Add a card.** ＋ opens `ScanScreen` (CameraX + zxing-cpp). The first
   drawable code replaces the scanner with the form (`CardDraft.scanned`).
   Picked or shared images go through `CodeReader.readImage`; "Type number"
   opens an empty form whose format follows `CodeNumbers.guessFormat` until
   the user picks one; only then does the form show the code type picker.
   A scanned, imported or saved code keeps its type behind "Change code
   type", because changing it can make the card unreadable at the till.
3. **Delete.** A deleted card becomes a blank tombstone (`Card.tombstone`),
   hidden everywhere; undo saves the old card again with a new time.
4. **Import a file.** Shared or picked files go to `WalletViewModel.importFile`,
   which sniffs the bytes: a zip is read by `Pkpass`, `%PDF` pages are
   rendered and read by `CodeReader.readPdf`, anything else is read as an
   image. Codes with the same text count once (`CodeChoice`), keeping the
   other format as `altFormat`. Each `ReadCode` knows its page; on Android
   15+ `readPdf` also returns each page's text, which `TicketText.readPage`
   turns into the form's name, date and details (`CardDraft.withTicket`).
   Several codes open a chooser with a picture of each; when every code is
   on its own page it offers "Add both/all", which queues one form per code
   (`addAllChoices`). `importScreenshots` reads many images (the Google
   Wallet route) and queues one form per card found.
5. **Archive and agenda.** `Agenda` decides from `usedAt`, `expires` and,
   for tickets and boarding passes, `event` whether a card is archived; the
   ViewModel ticks a clock every minute. `Surfaces.refresh` runs after card
   changes (debounced), after flight lookups, from widget updates and from
   `AgendaWorker`, which it schedules for `Agenda.nextChange` (at least
   next midnight). It deletes cards past the
   retention, posts or cancels notifications and redraws widgets, then has
   `FlightUpdater` schedule the next lookup. The tile redraws itself each
   time the Quick Settings panel opens.
6. **Live flight info.** Unless Settings turns it off, `FlightUpdater.schedule`
   finds the earliest lookup `FlightLookups.next` asks for among current
   boarding passes (grouped by `FlightRef`) and enqueues `FlightWorker`
   (unique work "flights", network required). `runDue` looks up what is
   due, a second apart; `CodeScreen` calls `refreshOnOpen` for each page. A
   result goes to `FlightStore`, fills in a pass's missing departure time,
   posts an alert for a gate, time or cancellation change, and refreshes
   the surfaces. A failed lookup, or a response that is not the expected
   JSON, keeps the last result and makes background lookups wait 10 minutes.
   On Android 16+ the "today" notification for a flight carries a
   `Notification.ProgressStyle` bar from `FlightProgress`; `Surfaces`
   schedules `AgendaWorker` every 10 minutes while the bar moves.
7. **Share a card.** The long-press menu and the code screen call
   `WalletViewModel.shareCard`: `CardShare` draws the name, the code at
   whole pixels with a quiet zone, and the number into a PNG in
   `cache/shared/`, served by the FileProvider `<applicationId>.files`, and
   sends it with the name as `EXTRA_TEXT`. A shared image arriving with text
   becomes the form's name (`importFile(nameHint)`) when the code has none.

---

## Build & Run

```bash
make check        # debug APK + JVM tests + Android lint
make build        # debug APK → bin/wallet.apk, version from monova
make install      # build + adb install -r
make test         # JVM unit tests (core/)
make lock         # rewrite the Gradle lockfiles after a dependency or toolchain change
make logs         # adb logcat -s Wallet
make airports     # refresh assets/airports.tsv from OurAirports
make release-apk  # minified, non-debuggable APK signed with the personal key → bin/release/wallet.apk
make release      # check, signed release APK to the GitHub release and install page
make publish-apk  # retry the install-page upload
```

Any Java 17+ runtime starts `./gradlew`; Gradle runs the build on JDK 25
(`gradle/gradle-daemon-jvm.properties`), downloading it when missing. The
SDK path is in `local.properties`; the build pins platform 37.0 and build
tools 37.0.0 and the Makefile checks for them. Toolchain: Gradle 9.8.1,
AGP 9.4.1 with its built-in Kotlin 2.4.21, Compose BOM 2026.09.00.

Version: `make build` passes `-PappVersion` from `monova`;
`versionCode = major * 1,000,000 + minor * 1,000 + patch`. Without commits or
without the property the version is 0.0.1, code 1, for local use only.

Supported: Android 13+ (`minSdk` 33), target 37. Permissions: camera,
internet (flightstats.com), biometric, notifications, promoted notifications
(Live Updates). Tested over adb on a Galaxy A56 (SM-A566B, One UI 9,
Android 17): the screens in light and dark mode, the v1 → v2 database
upgrade, image, multi-screenshot, PDF and .pkpass import, boarding pass
reading, "Up next", the promoted "today" notification, voucher "Mark as
used", the archive, search, the Settings sections and a Google backup run
(`bmgr backupnow`). Not yet tested on a device: camera scanning of a real
card, biometric unlock, the widgets, sharing, the flight progress bar, live
flight info and parcel pickups. The Quick Settings tile was tested with
`cmd statusbar add-tile` / `click-tile` and removed again.

Signing: local builds and every release use the debug keystore
(`~/.android/debug.keystore`), the personal app key (alias
`androiddebugkey`, certificate SHA-256 `53d59ccc…13ebf`). So a release
updates a locally installed build in place and keeps its cards, and
Google backup restores into either. Android refuses an update signed with
another key; moving to a new key means export, uninstall, install, import.
Every machine that releases needs that same keystore: `release-apk` refuses
an APK whose certificate differs from `APP_CERT_SHA256` in the Makefile.

Releases: the only published build is the APK on the GitHub release.
`make release` checks that the tree is clean and pushed, runs `make check`,
builds the APK with `make release-apk` (`assembleRelease` with R8 minify and
resource shrinking, signed with `apksigner` and the debug keystore, then
verified) and uploads `bin/release/wallet.apk` with `grm` to the release
`v<monova version>`; `make publish-apk` puts it on the install page
(jsnjack/android-apps). Earlier published builds
got a version code of at least 15001 (a floor of 15000 plus one); a local
build installed over a released one needs a version code at least as high.
The debug APK stays local, because installed over the real app it would let
`run-as` read the card database.

Logging: tag `Wallet`. Log counts, HTTP status codes and error
messages only; card names, numbers, notes and account addresses are
personal data and are never logged. `CodeMatrix` errors name the format,
never the code. Flight lookups log the flight's state and HTTP statuses,
never the flight number or date, and parser errors only by type,
because their messages quote the response.

---

## Design Decisions

Each decision, with its date and the options it replaced, is in
[docs/design-decisions.md](docs/design-decisions.md). These cross packages:

- Local first: the SQLite database is the main copy and all cards are held
  in memory. Framework SQLite, not Room.
- Android's Google backup (`data_extraction_rules.xml`) instead of Drive
  sync; export files are always password-encrypted.
- The card format and the database grow additively: new fields have
  defaults and new columns are added with `ALTER TABLE`.
- The archive is derived from dates; only "used at" is stored.
- Codes are pixel-exact: no margin, whole-pixel scaling, a white panel in
  both themes.
- One-handed by default: nothing interactive sits at the top except the code
  screen's "Full brightness" switch.

---

## Gotchas

- `adb shell am start … --grant-read-uri-permission` cannot grant MediaStore
  URIs, so a shared image from adb arrives without access; the app reports
  "could not be read". Test imports through the photo picker or a real share.
- The phone locks during long adb sessions; a blind tap at the bottom right
  of the lock screen opens the camera. Check `topResumedActivity` before
  tapping or taking screenshots.
- `AgendaWorker` reschedules itself with `ExistingWorkPolicy.REPLACE`, which
  cancels the running run, so `Surfaces.refresh` schedules it last, after
  `FlightUpdater.schedule`: a later suspending call would not run. Doze can
  delay the run, so a morning reminder may arrive late.
- A picker registered with `rememberLauncherForActivityResult` inside a
  sheet that closes as the picker opens never gets its result: the sheet's
  callback is gone when the picker returns. `ImportPickers` are remembered
  by the screen under the sheet.
- `PdfRenderer` needs a seekable descriptor; a PDF shared as a stream is
  not one. `CodeReader.readPdf` writes the bytes already read to the cache
  and renders one page at a time.
- A deleted card's pinned shortcut is disabled, and `requestPinShortcut`
  throws for a disabled ID; `Shortcuts` enables restored cards' shortcuts
  before updating them and before a pin request.
- `WalletViewModel` keeps the screen stack, the form and the import queue
  in its `SavedStateHandle` (`DraftJson`), restored after the cards load so
  a restored code screen finds its card; the code chooser is not kept.
- `Intent.setClipData` returns nothing, so it cannot be chained; the share
  intent sets the clip separately so the read grant reaches the app picked
  in the chooser.
- A PDF's stored text order follows its columns, not the page: on the
  Ticketmaster ticket the buyer's name shares a line with the venue's
  postcode. `TicketText` takes only the postcode and one-word city from such
  a line, never the rest of it.
- `.pkpass` dates with a venue offset ("+01:00") keep their clock time; a
  UTC date ("Z") says nothing about the venue and is read in the phone's
  zone, or a show at 00:30 would be stored a day early.
- A number typed in digit groups ("6012 3456 7890 1234") is stored without
  the separators whatever its format (`CardDraft.codeTyped`); scanned text
  is kept exactly as read.
- ZXing's Code 39 writer switches to extended mode for lowercase, so
  `canEncode` accepts lowercase text; only non-ASCII text fails.
- FlightStats answers an unknown flight, and one more than about a day
  ahead, with HTTP 200 and `{"data":{}}`; its times are local at each
  airport ("2026-11-19T07:20:00.000"), with the same moments in UTC in the
  `…UTC` fields ("2026-11-19T06:20:00.000Z"), and its status codes are S,
  A, L, C, D, R, NO, U and DN. It has no boarding or gate-closed status.
- `FlightUpdater.schedule` does nothing while a lookup holds its lock:
  REPLACE would cancel a running `FlightWorker` mid-request, and the
  lookup schedules the next run itself when it is done.
- `Notification.Builder.setRequestPromotedOngoing` is API 36.1: guard with
  `SDK_INT_FULL >= VERSION_CODES_FULL.BAKLAVA_1`, not `SDK_INT >= 36`.
- `ProcessCameraProvider.awaitInstance` is an extension function; it needs
  `import androidx.camera.lifecycle.awaitInstance`.
- zxing-cpp builds its Kotlin result classes from native code;
  `proguard-rules.pro` keeps `zxingcpp.**` for minified builds.
- Shortcut updates are rate-limited for background apps; `Shortcuts.update`
  runs from the ViewModel and logs and skips when the limit is hit.
- A Material snackbar with an action defaults to `Indefinite`; Undo
  snackbars pass `SnackbarDuration.Long`.
- A `ModalBottomSheet` is its own window and hides the screen's snackbar;
  `WalletSheet` shows `LocalSnackbar` inside the sheet.
- The phone used for testing holds the user's real cards: install with
  `adb install -r` only, never uninstall or clear data.
