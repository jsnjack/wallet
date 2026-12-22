# Design decisions

Each entry says what was decided and why, with the date and the options it
replaced. `AGENTS.md` summarises the decisions that cross packages.

- **Local first.** The SQLite database is the main copy and all cards are
  held in memory, so nothing on the path from icon to code waits for disk
  scans or the network.
- **Framework SQLite, not Room.** One table of a few hundred rows read once
  at start; Room's annotation processor would add build complexity with no
  query to gain from. Usage counts are a separate table because they change
  on every view.
- **Google backup instead of Drive sync** (decided 2026-11-19). Drive sync
  needed a Google Cloud project with an OAuth client before it could work,
  and the user wants no setup. `data_extraction_rules.xml` puts `wallet.db`
  and all shared preferences into Android's cloud backup and device
  transfer, which restore on a new phone or a reinstall signed with the
  same key; a first `bmgr backupnow` run succeeded on the phone. The sync
  code and the "Restore from Google Drive" screen were removed. Export files are always
  password-encrypted because they can end up anywhere.
- **Pixel-exact codes.** `CodeMatrix` encodes with no margin;
  `CodeImage` scales by whole pixels with no filtering, on a white panel in
  both themes. QR codes get a UTF-8 charset hint only for non-Latin-1 text,
  because the ECI marker it adds confuses some shop scanners.
- **Small square codes, full width on a tap** (decided 2026-11-19 after
  a Bringmeboxes.com scanner struggled with a full-width QR code). QR,
  Aztec and Data Matrix codes fit a 168 dp square, the size Google Wallet
  draws them (a 29-module QR code at 14 px per module on the A56, 2.7 cm),
  because a scanner held close to the phone must see the whole code; the
  full-width code was 5.7 cm. A tap on the code or "Larger code" fills the
  width on every page until the code screen closes. Barcodes and PDF417
  keep the full width, which is already close to Google Wallet's.
- **Normal brightness, full brightness on a tap** (decided 2026-11-20).
  Every card used to open at full brightness, which glared while the user
  looked through tickets days ahead. The code screen now opens at the
  phone's brightness; the "Full brightness" pill (a switch: outlined off,
  filled on) turns it on for every page until the screen closes, like
  "Larger code". A rule that brightened only cards due now (tills always,
  tickets on the day, passes from the Up next window) was offered and
  declined. The screen still stays awake on every code. The override is
  a window attribute, so it ends when the app leaves the screen.
- **Raw scan text.** `CodeReader` uses zxing-cpp's `PLAIN` text mode so GS1
  and similar codes can be drawn again exactly as read.
- **Text colour by WCAG contrast.** White when it reaches 3:1 (large or bold
  text), otherwise near-black; Albert Heijn's light blue gets dark text.
- **One UI 9 style, compact** (decided 2026-11-19 from
  `docs/style-storybook.html`). Teal accent, grouped rounded containers,
  glossy tiles with a soft shadow, a dark "Now Bar" capsule for Up next,
  One UI switches, chips and toasts, and Material Symbols Rounded weight
  300 line icons (Apache 2.0, converted to vector drawables). One UI's tall
  title area is replaced by a 60 dp title bar so content uses the screen.
- **One-handed by default, no mode to switch on** (decided 2026-11-19 from
  `docs/one-hand.html`, options A + D + C's swipe-down). Short grids sit at
  the bottom; in "Most used" order the grid is right-to-left and bottom-up
  (`reverseLayout`, RTL with LTR content), so the most-used card sits
  bottom-right. Up next is fixed just above the favourites rail, in reach
  and visible however far the grid scrolls. Nothing interactive sits at the
  top except the code screen's "Full brightness" switch, which the user
  chose to keep there (2026-11-20): the ⋯ button opens a sheet with Archive, Settings and imports; long-press menus,
  confirmations, the code chooser, Settings and Archive are bottom sheets;
  the code screen closes with a swipe down (nested-scroll overscroll) or
  Done; the form has Cancel/Skip and Save at the bottom; the scanner's close
  and torch are at the bottom.
- **A–Z by default** (decided 2026-11-19). Cards keep their place, so the
  grid can be learned; frequent cards are already one tap away in the rail,
  Up next, shortcuts and the widget. A–Z reads like a page from the
  top-left (the user chose it over A–Z from the thumb); favourites keep
  their alphabetical place. Settings → "Card order" switches to most used.
- **Dated cards get their own section** (decided 2026-11-19 from
  `docs/dates.html`, layout B). "Coming up" sits above the grid with
  full-size tiles, soonest first, and those cards are not repeated below;
  it hides during a search, where every match shows. Every tile with a date
  worth knowing carries a chip from `CardDates.next`: events from today on,
  start dates ahead, end dates within 30 days (amber within a week). The Now
  Bar keeps today and tomorrow at the bottom.
- **Every ticket is in "Coming up"** (decided 2026-12-22). A ticket is for
  one occasion, unlike a loyalty card, so tickets and boarding passes without
  a date are there too, after the dated cards; a separate Tickets section and
  leaving them in All cards were rejected. Most-used order opens at the top
  while "Coming up" has cards, as it does for parcels, because opening at the
  bottom could leave the section out of sight.
- **"Coming up" has a heading per day** (decided 2026-12-22). "Today · Tue 22
  Dec", "Tomorrow · …", then the full weekday and date replace the single
  "Coming up" title, because the small chip on a tile did not make the day
  obvious. Tickets without a date go under "Other tickets". Each day starts
  a new row.
- **Tickets remind the day before** (decided 2026-12-22), at 09:00 like
  expiring cards, one reminder per show, gone at midnight. Boarding passes
  have none, because their notification shows from 24 hours before departure.
  With nothing "Up next", the widget shows the next ticket or flight.
- **Calendar through the calendar app's own screen** (decided 2026-12-22).
  `ACTION_INSERT` fills in the name, time and place, never the code, and the
  user saves the event there, so Wallet needs no calendar permission.
- **Cards can start later** (decided 2026-11-19): `Card.validFrom` for
  vouchers, gift cards, memberships and tickets, from the form or from
  ticket text ("Valid from", "Geldig vanaf"); `.pkpass` has no such field.
  The code still shows before then, with "Valid from …" under it; Up next
  says "Valid from today" on the day.
- **Several tickets in one file become one form each** (decided
  2026-11-19 from a real Ticketmaster PDF: two pages, one ticket each, every
  code printed four times). Each form is filled from its own page, so seats
  stay right; a single shared form was rejected because edits would apply
  to every ticket. The saved tickets group into one tile.
- **The other code format is a switch, not a second code** (decided
  2026-11-19). A ticket's QR code and barcode hold the same text, so only
  the format is stored; QR is the default because camera scanners read it
  more reliably from a screen, and "Show as barcode" covers scanners that
  read only barcodes.
- **Maps through Google's documented search link.** The Map button in the
  code screen's bottom bar (in place of Copy) opens
  `https://www.google.com/maps/search/?api=1&query=…`, which the Maps app
  handles and a browser falls back to; no Maps SDK or key. The venue shows
  under the card's name as plain text, so nothing to tap sits at the top.
- **Ticket details from PDF text, parcel details from screenshot text**
  (decided 2026-11-19; screenshots added 2026-12-01). Android 15's
  `PdfRenderer.Page.getTextContents` reads e-ticket PDFs with no new
  library. Parcel emails arrive as screenshots of their QR code, so
  `ReturnImageText` reads the text around the code with ML Kit's Latin text
  recognizer from Play Services (closed source); Play Services downloads the
  model on first use, so the APK does not carry it. Only `ParcelText` uses
  that text, so a ticket screenshot's details still need typing.
- **Passes are read in the phone's language, and a ticket's date can come
  from a field** (decided 2026-12-22 from a real museum ticket). That file
  kept its words in `*.lproj/pass.strings` and its date only in a field, so
  the card showed keys such as "tickets_value" and had no date. `Pkpass`
  picks one translation at import (`PassStrings.rank`: phone's languages,
  English, any). `relevantDate` still wins, then `relevantDates`, the
  event's start in `semantics`, and last the first date field that is not
  about an order or validity. A short `altText` is kept as the detail
  "Reference" and shown under a code too long to read out.
- **A short note is a label** (decided 2026-12-22): one line of at most 24
  characters shows under the name on the tile and the opened card, for
  example whose loyalty card it is. Longer notes stay under the code; a
  locked card's note stays off its tile, and parcel notes are instructions,
  so they never move. Renaming the card instead would spoil the shop's name.
- **Groups instead of swiping through everything** (decided 2026-11-19).
  Boarding passes with the same airline, flight number, departure airport
  and date form one tile ("2 passengers"), whatever their booking
  reference; tickets with the same name and event date and time form one
  tile too. The code screen swipes only within a group, so a loyalty card
  opens alone and nobody slides to the wrong card at a till. Other flights
  of a booking are separate tiles. Up next, the notification, widgets and
  tile show one card per group; deleting a grouped tile from the grid
  deletes the whole group, while Edit → Delete removes one card.
- **App icon: Big-type W** (decided 2026-11-19 from `docs/icons.html`,
  idea 1, replacing the ticket icon). The launcher icon is the app's own
  card tile: teal gradient, a name line at the top left and a giant W
  cropped by the launcher's mask at the bottom right. The monochrome layer
  has the same shapes for themed icons.
- **Big-type tiles** (decided 2026-11-19): brand colour, the name at the
  top, a giant monogram or plane bleeding off the bottom-right. Usage
  ("Used 3×, last 2 days ago") shows on the code screen, measured before the
  current visit.
- **Favourites rail plus favourites outside the app** (decided 2026-11-19
  from `docs/favourites.html`, ideas 2 + 4). Favourites reuse the `pinned`
  field, so the file format and database are unchanged. The rail sits above
  the bottom bar, fills right to left like the grid, and hides during a
  search. Favourites never move by use (the user disliked that): they keep
  the order the user dragged them into (long-press and drag in the rail;
  long-press and let go opens the menu; TalkBack has "Move left/right"),
  stored as card ids in `AppSettings.favouriteOrder`, and favourites not
  arranged yet follow A–Z; favourites also stay in the grid (the user prefers duplicates to
  missing cards). Shortcuts, the favourites widget and the Quick Settings
  tile (when nothing is up next) use `CardList.quickAccess`: favourites
  in the rail's order, then the most used cards.
- **Google Wallet import is by screenshot.** Google Wallet and Samsung
  Wallet offer no export to other apps; a screenshot of each card's barcode
  is read like any image, several at once.
- **Archive is derived, not stored.** Only "used at" is stored; expiry and
  past events are computed from dates each time, so changing a date moves a
  card in or out of the archive. Retention deletes create tombstones. A
  boarding pass with a live lookup stays until two hours after the flight
  lands (or leaves, without a landing time), so a flight delayed past
  midnight keeps its alerts and its after-landing lookup.
- **Widgets use RemoteViews, not Glance.** Two small fixed layouts do not
  justify the Glance dependency; tiles are tinted with
  `setBackgroundTintList`.
- **Card format and database grow additively.** New fields have defaults
  and new columns are added with `ALTER TABLE`, so older export files read
  fine and an upgrade keeps every stored card (v3 added `altFormat`, v4
  `validFrom`).
- **Brand list is approximate.** `Brands.ALL` holds names and approximate
  colours only, never number prefixes, so nothing guesses a shop from a
  number.
- **Live flight info from FlightStats, free and without a key** (decided
  2026-11-19; it replaced AeroDataBox, which needed a RapidAPI key and a
  monthly allowance and which the user rejected). Of the no-key sources
  tested on real flights, flightstats.com's tracker JSON was the only one
  with gates, terminals, belts and times in one small response (FlightAware
  needs a 500 KB page, Flightradar24 lacked gates, adsb.lol has positions
  only, Schiphol's site answered 403). It is unofficial and may break; a
  failure just means no live information. Settings has an on/off switch
  (on); the old key and allowance entries are erased from the phone.
- **A shared card is a picture, not a file format** (decided 2026-11-19).
  Anyone can show the picture at a till without the app, Wallet imports it
  with the existing image route, and no import format has to stay stable.
  Name and colour travel as the share text and the brand list; dates,
  notes and PIN do not.
- **Parcels: pick up or drop off** (decided 2026-12-06,
  `docs/card-kinds.html`): one Parcel chip with a Pick up | Drop off switch
  that the email text sets. A new parcel gets a name and, for a pickup, the
  email's date or the carrier's usual hold (`Parcels.holdDays`; too long
  beats too short), so most save with one tap.
- **Lookups follow the flight's day** (`FlightLookups`): once 24 hours
  before (or 08:00 the day before when the pass has no time), every 30
  minutes from 4 hours before departure, every 15 minutes in the last hour,
  once 10 minutes after the expected landing; a flight the service does not
  know is tried once more at 06:00 on the day, or 4 hours before the
  departure on the pass if that is earlier. About 12–15 lookups per
  flight, shared by every passenger on it. The schedule runs on instants
  (`LiveFlight.departureAt`/`arrivalAt`), because departure and landing
  are local times at different airports.
