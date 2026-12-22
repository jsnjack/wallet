# Wallet

An Android app for loyalty cards, vouchers, tickets and boarding passes.
Cards are stored on the phone and open in one tap. Your phone's Google
backup keeps a copy, with nothing to set up. The design and the plan for later versions are in
`docs/design-options.html`.

## Using it

The main grid shows cards in their brand colours, A to Z from the top-left.
Settings → "Card order" can put the most used cards first. That order starts
bottom-right by your thumb whenever there are no parcels and nothing is
coming up; otherwise the grid opens at the top.
All tickets and boarding passes sit above the rest, with cards that start or
end within 30 days, under a heading for each day: "Today · Tue 22 Dec",
"Friday 25 December". Tickets without a date follow under "Other tickets", where "Add date"
on the tile opens the form. "Add to calendar" under a ticket's code opens your
calendar app with the name, time and place filled in. A
card with a date carries a chip saying when, such as "Today 20:30",
"Fri 07:05", "Ends Sun" or "From 1 Dec". Tap a card to show its code; swipe
down to close it. The code opens at your normal screen brightness; tap
"Full brightness" at the top when a scanner struggles, and it stays on until
you close the code. QR codes show at about the size Google Wallet uses, so a
till scanner held close sees all of the code; tap the code or "Larger code"
to make it fill the width. Search and the add button sit at the bottom of
the screen.

The add button opens the camera, which reads the code as soon as it is in
view. You can also pick a screenshot or photo, share an image to the app
from another app, or type the number. The app suggests a colour for common
Dutch and European shops and checks the check digit of EAN and UPC numbers.
A typed number gets a guessed code type you can change; a scanned code keeps
the type it was read with unless you tap "Change code type".

Long-press a card to add it to your favourites, pin it to the home screen,
edit it, share it, require a fingerprint or screen lock before its code
shows, or delete it. Favourites sit in a strip above the search bar and stay
where you put them: long-press one and drag it sideways to move it. The app
icon's long-press menu and the widget list them in the same order.

Parcels to pick up or drop off appear under **Parcels** in the main grid,
between the dated cards and All cards, earliest deadline first. Share the email's
QR code screenshot to Wallet, or use **More → Add parcel**. Wallet reads the
code and the text around it and picks **Pick up** or **Drop off** for you.
The first text recognition attempt may download a model through Google Play
Services. Most parcels save with one tap: Wallet fills in a name, the
carrier, the pickup point and the locker code when the email has them. A
pickup's **Pick up by** date comes from the email, or else from the
carrier's usual hold time (3 days for Amazon, Budbee and InPost, 9 for DHL,
14 for Vinted Go and Homerr, 7 for others); change it if it is wrong.
Set **Drop off by** when a shop gives you a return date. With notifications
on, Wallet reminds you every day about pickups and every three days about
returns. Tap the reminder to open the QR, or use **Remind every day** or
**Remind every 3 days** on the code screen to mute that parcel. When you
have it, tap **Mark picked up** or **Mark dropped off** to stop its
reminders and move it to **Archive → Parcels**.

Share (in that menu or at the bottom of a code) sends a picture of the code
with the card's name. Anyone can show the picture at a till; Wallet on
another phone imports it like a screenshot, with the name filled in.

Vouchers can have a start date ("Valid from"), an expiry date and a PIN,
gift cards and memberships the same dates, gift cards a balance, and tickets
a date, a start date and a seat. A card that becomes valid today shows in Up
next. "Mark as used" moves a voucher to the archive;
expired cards and past tickets and flights move there by themselves and are
deleted after the period chosen in Settings (one year by default).

Boarding passes fill themselves in from the barcode (IATA BCBP): flight,
route with city names, seat and booking reference. Passes for the same
flight, such as yours and a travel companion's, share one tile ("2
passengers"); on the code, swipe sideways from one passenger to the next.
Tickets with the same name and time share a tile the same way. Apple Wallet
`.pkpass` files and e-ticket PDFs can be shared to the app or picked with
"PDF or pass" in the scanner. On Android 15 and newer the text of a PDF
ticket fills in the form: the event name, date and time, and doors, hall,
row, seat, venue and address; the buyer's name, numbers and price are left
out. A PDF with several tickets, one per page, offers "Add both" (or "Add
all"): one form per ticket, each filled from its own page, and the tickets
then share one tile. When a ticket prints its code as a QR code and as a
barcode, Wallet shows the QR code with a "Show as barcode" switch under it,
for a scanner that only reads barcodes. A card with a venue, an address or
an Apple Wallet location shows it under its name, and "Map" at the bottom
opens it in Google Maps.

A boarding pass also shows its gate, terminal, departure time and status
from flightstats.com, updated through the day of the flight, and after
landing the baggage belt (see "Live flight info" below). The "Up
next" row and the notification show them too, and a gate change, a new
departure time or a cancellation sends an alert. On Android 16 and newer the
notification also shows the flight as a progress bar, from four hours before
departure through boarding to landing, in One UI's Now Bar.

An "Up next" row on top of the grid shows a boarding pass from the day
before the flight, a ticket on the day of the event, or a voucher that
expires today or tomorrow. The same card appears as an ongoing notification
on the day (a Live Update on Android 16 QPR2 and newer, shown in One UI's
Now Bar), in the "Up next" home screen widget and in the Quick Settings
tile. When nothing is due yet, the widget shows the next ticket or flight and
its date. A reminder arrives at 09:00 the day before a ticket's event and the
day before a card expires. The
"Favourite cards" widget shows the four most used cards.

Google Wallet has no export, so cards move over as screenshots: open each
card in Google Wallet, take a screenshot of its barcode, then use Settings →
"Import Google Wallet screenshots" (or share the screenshots to Wallet). The
form opens for each card in turn so you can name it.

Settings exports or imports all cards as one file encrypted with a password.

## Backup

Your phone's Google backup includes Wallet with no setup: the cards and
settings go to your Google account about once a day (when the phone is idle,
charging and on Wi-Fi) and come back by themselves when you set up a new
phone or reinstall Wallet. `adb shell bmgr backupnow io.github.jsnjack.wallet`
runs it at once. A backup only restores into a Wallet signed with the same
key, so keep a copy of the signing key (`~/.android/debug.keystore` for local
builds). An export gives an extra copy you can keep anywhere, and moves cards
to a build signed with another key: export, uninstall, install, import.

## Building

Any Java 17 or newer runtime starts the build. Gradle runs it on JDK 25
(`gradle/gradle-daemon-jvm.properties`) and downloads that JDK into
`~/.gradle/jdks/` when none is installed. On Fedora:

```bash
sudo dnf install java-25-openjdk-headless
```

The Android SDK path goes in `local.properties` (`sdk.dir=…`) or
`ANDROID_HOME`. With only the command-line tools installed, add the pinned
components with:

```bash
sdkmanager 'platform-tools' 'platforms;android-37.0' 'build-tools;37.0.0'
```

The app supports Android 13 and newer (`minSdk` 33) and is built for a
Galaxy phone on One UI 9 (Android 17). It asks for the camera, to scan
cards, and uses the network only for live flight info (Settings can turn it off).

```bash
make check     # build, unit tests and Android lint
make install   # build bin/wallet.apk and install it over adb
make logs      # the app's log lines (counts and errors, no card data)
make airports  # refresh the bundled airport table from OurAirports
```

The committed `*.lockfile`s pin every library and Gradle plugin, transitive
ones included, and the build fails when a resolved version differs from
them. After changing a dependency or the toolchain, run `make lock` and
commit the lockfiles with the change.

The app asks for the notification permission the first time you save a card
with a date, for the "today" notification and reminders.

## Live flight info

Live flight info needs no account or key. It reads the data that
flightstats.com's own flight tracker pages load. That is not an official
service: it can change or stop without notice, and the pass then simply
shows no live information. It covers about yesterday to tomorrow, so a
flight is looked up the day before and then more often on the day: every 30
minutes from four hours before departure, every 15 minutes in the last hour,
and once after landing, about a dozen lookups per flight. One lookup serves
every passenger on the flight, and opening the pass on the day asks again
when the information is more than ten minutes old. Only the airline, flight
number and date are sent. FlightStats has no boarding status; Wallet shows
scheduled, in the air, landed, cancelled or diverted, and the delay from
the times. Settings → Live flight info turns it off.

## Releases

Wallet is published only as a signed APK on its GitHub releases:
https://github.com/jsnjack/wallet/releases. Commit and push `master`, then
run `make release`; it runs the checks, builds a release APK (minified, not
debuggable), signs it with the personal key (`~/.android/debug.keystore`,
alias `androiddebugkey`, certificate SHA-256 `53d59ccc…13ebf`) and uploads
it as `wallet.apk` to the app's GitHub release and to the install page
https://jsnjack.github.io/android-apps/. To install an update, open that page on the phone and tap
Install under Wallet. Local builds are signed with
the same key, so a release installs over a local build and keeps the cards.
Earlier published builds got a version code of at least 15001; a local build
installed over a released one needs a version code at least as high.
