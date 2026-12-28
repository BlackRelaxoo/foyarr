# Audit before going public (2026-12-24)

A review of the whole app at `0.4.0-alpha.3`, before it goes to friends and family and the
repository becomes public. Asked for by the owner: security, stability and speed on a weak box; no
new functions and no visible changes.

**Severity.** High: the app closes, loses the sign-in or exposes a secret in ordinary use. Medium:
the same in rarer conditions, or a protection that is weaker than it should be. Low: small or
theoretical; left for the owner to decide.

**Status.** `open` until the fix is on `main`; then the commit's subject is named. High and medium
findings are fixed one topic per commit, each with a test where it can be tested. The low findings
were decided by the owner on 2026-12-24. Commit numbers named here belong to the private archive, the public
repository starts without them.

How it was checked: by reading the code, by tests against a deliberately broken fake server, by the
release APK itself (`aapt`), and by comparing every library in the release with the OSV database.
**None of it was checked on a real TV.**

## Findings: high

| No. | Where | What can go wrong | Planned fix | Status |
| --- | --- | --- | --- | --- |
| H1 | `settings/SettingsRoute.kt`, `AppViewModel.switchKids` | The proxy session has expired and the person opens Settings, or switches "Kids' profile" on: the "sign in once more" signal is not caught there and **the app closes**. Found by a test that opens every screen on a broken server. | Catch it like everywhere else, so the app asks to sign in once more. Test: every screen against eight kinds of broken answers. | fixed: "Settings and the kids' switch survive an expired proxy session" |
| H2 | `core/auth/.../storage/SecretStore.kt` | Reading a stored value deletes it after **any** error. If the box's Keystore fails for a moment (known on cheap boxes, for example right after an update), servers, profiles and tokens are deleted and everybody has to sign in again. | Delete only what is certainly broken (wrong format or failed authenticity check). For a passing Keystore error: try again, keep the file. | fixed: "a busy Keystore or a full disk no longer signs everybody out" |
| H3 | `core/player/.../FoyarrPlayer.kt` (`loadControl`) | The video buffer lives in the app's memory and may grow to about 138 MB ("automatic"), 100 MB ("large") or 250 MB ("very large"). Weak boxes give an app 128 to 256 MB in all, and pictures take up to a quarter of it. A 4K film with a high bitrate can fill it: **out of memory, the app closes during the film.** | Cap the buffer at a share of the memory the app really has; unchanged where there is enough. | fixed: "the film's buffer leaves room for the app on boxes with little memory" |

## Findings: medium

### Sign-in page on the local network (port 8099)

| No. | Where | What can go wrong | Planned fix | Status |
| --- | --- | --- | --- | --- |
| M1 | `pairing/PairingSession.kt` | Protection against repeated messages compares the text of the nonce, not its bytes. The same message in another spelling would be accepted again by someone listening on the Wi-Fi. | Compare the decoded bytes. | fixed: "nobody on the network can replay, guess fast or block the phone page" |
| M2 | `pairing/PairingSession.kt` | The first message ("hello") of a phone can be repeated while the TV shows the same code; it opens a fresh session with an empty list of used nonces, so recorded messages could be sent again. | Remember used phone keys and nonces as long as the TV's own key pair lives. | fixed: "nobody on the network can replay, guess fast or block the phone page" |
| M3 | `pairing/PairingSession.kt` | Nonces of invalid messages are stored without a limit: somebody on the network can fill the memory. | Store them only after the message proved genuine, with an upper limit. | fixed: "nobody on the network can replay, guess fast or block the phone page" |
| M4 | `pairing/PairingSession.kt` | After 5 wrong tries there is a new code, but no pause: endless guessing, and the code on the TV keeps changing under the person's hands. | A pause that grows with every round of wrong tries. | fixed: "nobody on the network can replay, guess fast or block the phone page" |
| M5 | `pairing/PairingHttpServer.kt` | No limit for the total time of a request, for waiting connections, or for their number; `stop()` leaves open connections alone; a repeated error while accepting runs in a tight loop. One device on the LAN could block the page or keep the TV busy. | Total deadline per request, few connections at a time, close them on `stop()`, a short pause after errors. | fixed: "nobody on the network can replay, guess fast or block the phone page" |

### Stored secrets

| No. | Where | What can go wrong | Planned fix | Status |
| --- | --- | --- | --- | --- |
| M6 | `storage/SecretStore.kt` | An error while **writing** (full storage, Keystore) goes through to the caller and can close the app, also from inside a network request that brought a new cookie. | Keep the value in memory, log the kind of error, try again on the next write. | fixed: "a busy Keystore or a full disk no longer signs everybody out" |
| M7 | `storage/SecretStore.kt` | Files are renamed into place without being flushed to the disk first. Pulling the box's plug at the wrong moment can leave empty files: signed out. | Flush before renaming. | fixed: "a busy Keystore or a full disk no longer signs everybody out" |

### Network

| No. | Where | What can go wrong | Planned fix | Status |
| --- | --- | --- | --- | --- |
| M8 | `core/network/ServerInterceptors.kt` | The Jellyfin token and a proxy's device token are added by host name only. If the server (or someone in between) redirects from `https` to `http` on the same host, they travel **unencrypted**. Cookies are safe, they are `https` only. | Send nothing secret over `http` to a server that is saved with `https`. | fixed: "secrets never travel unencrypted, and a bad header no longer closes the app" |
| M9 | `core/network/ProxyChallenge.kt`, `ServerReachability.kt` | While Jellyfin restarts behind nginx or Cloudflare, the proxy answers with an error page (HTML, 502, 503, 52x, 530). The app takes it for a login page and asks to "sign in once more", which cannot work then. | A 5xx error page counts as "server not reachable", which has its own message already. **This is the one fix a person can see: the right message instead of the wrong one.** | fixed: "an error page while the server restarts is no login page" |
| M10 | `core/network/ServerProbe.kt`, `core/data/.../Updates.kt` | The very first answer of an address, and GitHub's list of versions, are read without a size limit. A wrong or hostile address could send without end until the memory is full. | Read at most 1 MB. | fixed: "no answer can fill the memory" |
| M11 | `signin/AdvancedOptionsScreen.kt`, `ServerInterceptors.kt` | A header name or value with a character that is not allowed (a line break or a special letter from copy and paste) closes the app on the first request, and again after every start. | Drop such characters around the value; never let a bad header through to a request. | fixed: "secrets never travel unencrypted, and a bad header no longer closes the app" |

### Logs and crash reports

| No. | Where | What can go wrong | Planned fix | Status |
| --- | --- | --- | --- | --- |
| M12 | `core/network/log/AppLog.kt` | Error texts name the server's IP address ("failed to connect to …/203.0.113.5"); only the host name is removed. | Remove IPv4 and IPv6 addresses, also in crash reports. | fixed: "no server address or stored token in a log or a crash's text" |
| M13 | `AppLog`, `ServerRepository`, `ProfileRepository`, cookies | Tokens, device tokens and cookies loaded from storage after a restart are not on the list of values to remove; only those from a fresh sign-in are. No place was found that logs them, but the safety net has a hole. | Register them when they are read. | fixed: "no server address or stored token in a log or a crash's text" |
| M14 | `CrashReports.kt` | When the app closes by a crash, Android writes the error text to the system log, with host or IP address in it. | Hand Android the same crash with a cleaned text. Not possible for every kind of crash, see L9. | fixed: "no server address or stored token in a log or a crash's text" |

### Web view of the proxy sign-in

| No. | Where | What can go wrong | Planned fix | Status |
| --- | --- | --- | --- | --- |
| M15 | `signin/WebViewLoginBrowser.kt` | On a box short of memory Android may end the web view's own process; without an answer to that, Android closes the whole app. | Answer it: the sign-in shows "could not load", with "try again". | fixed: "a missing or lost web view is a message, not a crash" |
| M16 | `SignInFlow`, `SilentSignIn` | A TV without a (working) web view: creating it throws and the app closes. | Same: the existing "could not load" message. | fixed: "a missing or lost web view is a message, not a crash" |
| M17 | `signin/WebViewLoginBrowser.kt` | The switch that lets tests trust one test certificate exists in the release app too (never set there). | Ignore it unless the app is a debug build. | fixed: "a missing or lost web view is a message, not a crash" |

### Crashes and hangs

| No. | Where | What can go wrong | Planned fix | Status |
| --- | --- | --- | --- | --- |
| M18 | `AppContainer.backgroundScope`, music, phone remote | Work in the background has no last safety net: any unexpected error (a full disk while saving) closes the app, although nobody is waiting for the result. | A net that logs the error and goes on. | fixed: "an error in the background ends that work, not the app" |
| M19 | `core/player/.../LocalStreamServer.kt` | The relay for external players catches network errors only; a malformed request from another app on the TV closes Foyarr. | Answer 400. | fixed: "a malformed request to the relay for other players is refused" |
| M20 | `update/AppUpdates.kt` | Starting the installation of an update can fail in ways that are not caught. Has no effect yet: the update check is off until the repository is public. | Catch them, show the existing "did not work" message. | fixed: "an update Android refuses is a message, not a crash" |
| M21 | `AppContainer`, `SecretStore`, `Settings`, `MainActivity.onStop`, choosing and removing a PIN | Reading (8 to 10 files at start) and writing encrypted values, and hashing a PIN, happen on the thread that draws the screen. Every Keystore call takes tens of milliseconds on a cheap box: slower start, small stutters when a setting changes. | Read ahead in parallel at start, write in the background in order. StrictMode in debug builds shows what is left. | fixed: "PIN hashing and storage off the main thread, StrictMode in debug builds" |

### Speed

| No. | Where | What can go wrong | Planned fix | Status |
| --- | --- | --- | --- | --- |
| M22 | `rail/Rail.kt` | The left rail is recomposed as a whole in every frame while it slides open. | Measure; move the slide into the drawing phase. | fixed: "the rail slides without composing its entries in every frame" |
| M23 | `home/HomeScreen.kt` | A new row builds up to 14 tiles in one frame while scrolling down. | Measure; fewer tiles first, the rest in the next frames. | no change needed: built, measured and taken out again. On the emulator the longest frame did not get shorter, and layout work grew by 43 % (see "Measurements") |
| M24 | `app/src/main/baseline-prof.txt` | The profile that tells Android what to compile ahead is written by hand and rough. | Record a real one on an emulator, keep it if the numbers are better. | open: one is recorded (commit e6914e6) but could not be compared, so the app keeps the old one (see "Measurements") |

## Findings: low, decided by the owner

Decided on 2026-12-24: L2, L5, L7, L8, L10, L13 and L17 are fixed, L11 is built the way the owner
wants it (not as recommended), all others stay as they are.

| No. | Where | What | Possible fix | Decision |
| --- | --- | --- | --- | --- |
| L1 | `docs/SECURITY.md`, sign-in page | Someone who can **change** traffic in the home network at the moment of sign-in could guess the 6-character code offline (about 900 million possibilities). `SECURITY.md` already says that the page does not protect against such an attacker, but praised the code too much; the text is corrected. | A longer code would help little, because such an attacker can replace the page itself. | Stays (owner): a longer code would not stop such an attacker. |
| L2 | `signin/LanAddress.kt` | If a TV has a public IPv4 address (very rare), the sign-in page would listen on it. | Refuse public addresses; phone sign-in would then not work on such a TV. | **Fixed**: "offer the phone page on private addresses only". A TV with only a public address says that there is no home network; signing in with the remote works. |
| L3 | `network_security_config.xml` | `http` is allowed for every address and certificates installed by the user are trusted. Needed: a home server can have any name, and many use `http` or their own certificate at home. | A question before the first `http` sign-in outside the home network. Visible, so your decision. | Stays (owner): it would be one more question, and Cloudflare and Pangolin use `https` anyway. |
| L4 | `ServerDiscovery.kt` | Any device in the network can answer the search for servers with a false name. The person sees the address and still has to sign in. | None planned; Jellyfin's search has no proof of origin. | Stays (owner): nothing to fix on our side. |
| L5 | `data_extraction_rules.xml` | The rules do not list Android's `device_*` areas. The app stores nothing there, and backup is off altogether. | Add them for completeness. | **Fixed**: "leave every area Android knows out of backup and transfer". |
| L6 | `MusicService` | Exported, as Android's media control needs it. Other apps can read title, artist and cover of the music, but not control it (checked in Media3 1.11.1). | Limit it to system apps; may break car or watch remotes. | Stays (owner): harmless, and other remotes need it. |
| L7 | Profile PIN | The waiting time after wrong tries uses the TV's clock; setting the clock forward ends it early. | Also count the time since start; ends at a restart. | **Fixed**: "a changed clock no longer ends the wait after wrong PINs". The wait is measured by the time since the TV started. After a restart of the TV its clock counts again: restarting **and** changing the clock still ends the wait early. |
| L8 | `WebViewLoginBrowser.kt` | Cookies and stored data are deleted with "Remove server"; the web view's picture cache is not. | Clear it too. | **Fixed**: "remove the login pages' cached pictures with the server". |
| L9 | Crash output | A crash on a plain thread is written to the system log by Android itself before the app is asked. Only debug tools on the TV can read that log. | None possible. | Stays (owner): cannot be fixed. |
| L10 | `AppLog.kt` | The pattern for "Cookie: a=1; b=2" removes only the first cookie. No place logs such a header. | Extend the pattern. | **Fixed**: "remove every cookie of a header from the log". |
| L11 | Process death | If Android ends the app in the background, it opens at the profile picker or at home again, not at the screen left. No crash (tested from 23 screens). | Restoring the place would be new behaviour, and must not go around a PIN. | **Built differently** (owner): the picker always comes first, then the same profile returns to its place. See below. |
| L12 | External player | If Android ends Foyarr while an external player plays, that playback stops, because the relay lives in Foyarr. Untested on a TV. | A foreground service with a notification. | Stays (owner): until it has happened on a TV. |
| L13 | GitHub workflows | Actions are named by version (`@v7`), not by a fixed commit. A hijacked action could read the signing secrets. | Pin the two used in the release job to commits. Recommended before going public. | **Fixed**: "name actions by commit, and start the emulator by hand only". All workflows, not only the release. |
| L14 | Git history | No password, token, key, private address or e-mail in any file of any commit (all 178 read by script). The history itself does not become public. | Publish a fresh repository without the old history, as you decided on 2026-12-21. | Stays (owner): solved by the fresh repository, see `PUBLISHING.md`. The files were searched once more for private data on 2026-12-27. |
| L15 | Guava 33.3.1 (comes with Media3) | CVE-2026-102554: memory exhaustion when Java-deserialising hostile data. Foyarr and Media3 never do that here, so it cannot be reached. The only known vulnerability among 181 libraries (OSV, 2026-12-24). | Comes with the next Media3; or force 33.7.2. | Stays (owner): comes with the next Media3. |
| L16 | `Updates.kt` | `REPOSITORY_IS_PUBLIC` is `false`, so the app does not look for updates; until then new versions have to be installed by hand. | Switch it on when the repository is public. | **Fixed** on 2026-12-27, when the repository was public (step 7 in `PUBLISHING.md`). Since 0.4.0-alpha.8 the app compares the signing keys itself. |
| L17 | `home/HomeScreen.kt` | Android's screen reader (TalkBack) got nothing from the home and category pages: one unnamed area that takes the remote's keys lay over the whole page. Only the menu on the left was readable. Found because the benchmark could not see the rows either. | Every title and button is there for a screen reader. | **Fixed** (owner, 2026-12-24): "screen readers can read the home screen and the category pages", see below. |

### L11: after Android closed the app in the background

- **"Who's watching?" always comes first,** with the person who was in focused. That holds whatever
  "When the app starts" says, and with a single profile too. A profile with a PIN asks for it.
- **The same profile** returns to the screen it was on, with the way back. Home, the category
  pages, My list, A to Z, My media, "Coming soon", search, details, people, music, Live TV and
  recordings also have their place and focus again. The TV guide opens on the channel watched last,
  as always. What was playing leads to the screen it was started from, as always when the app goes
  to the background; menus and the pages inside the settings are closed.
- **Another profile** starts at its home, and the first person's place is thrown away.
- **Only when Android closed the app by itself.** After "Force stop", a restart of the TV or leaving
  the app with Back nothing is kept, and "When the app starts" decides as before. A title chosen in
  the TV's own search still opens directly in the last profile if that has no PIN.
- **Kids' profiles (C4):** the picker shows, but for everyone else, for options, new profiles and
  servers an adult's PIN is asked, as when leaving the profile. An adult's own PIN is enough for
  their own profile.
- **What is kept, and where:** ids of titles, names of genres and folders, and the search text, in
  Android's memory for this app only; never a token, cookie or address. About 40 KB after 40 pages
  deep (Android allows about 500 KB).
- **Checked by** `ReopenedTest` (both cases, PIN, kids, closed twice in a row, the focus on 13 kinds
  of pages) and `ProcessDeathTest` (23 screens): the saved state goes through bytes into a new
  activity with a new app container. **Not checked on a TV.** AA1 to AA6 in `TESTING.md`.

Found on the way and fixed:

- **A child's own PIN could be walked around.** Needed: a kids' profile with a PIN of its own, and
  Foyarr closed while the child was in. At the next start, Back twice from the PIN pad led to the
  child's home. Never into another profile. Fixed: "a child's own PIN cannot be walked around with
  Back".
- **Home forgot the place.** After a film was played from Home, opening another title and going Back
  led to the film played before, not to the title just opened. Fixed: "home keeps its place after
  something was played".

### L17: what a screen reader gets now

- **Every title of every row** on Home, Films, Series, genres and My list can be reached with the
  arrow keys, and so can the buttons and the menu on the left. A title is read with its facts, then
  the row and its place in it. OK opens or plays, holding OK opens the menu; while a menu is open,
  only the menu can be read. Each page says its name when it opens.
- **The other pages with posters** (A to Z, My media, search, people) could be read before, but the
  picture, the title, the line under it and the watched mark were a stop each. Now it is one stop per
  poster, with "Watched" or the number of episodes that are left.
- **With a screen reader on,** the rows of these pages lie 15 dp closer together, because a screen
  reader can only go to what shows. Without one everything looks as before.
- **Checked by** `ScreenReaderTest` and `ScreenReaderAppTest`: a stand-in for a screen reader walks
  through the pages using only what the app gives Android. All ten tests fail when the old area is
  put back.
- **Not checked:** a real TalkBack or Fire TV's VoiceView, neither runs on a computer. The stand-in
  follows Google's description of TalkBack on a TV; the real one may choose another neighbour here
  and there. Z1 to Z8 in `TESTING.md`. The player, Live TV, music and photos were not looked at for
  this.

## Checked and fine

- **Sign-in page:** runs only while a sign-in, phone typing or the phone remote is open; listens on
  the TV's own LAN address only, not on all; the code is valid for 10 minutes; one phone at a time;
  small limits for every part of a request; checks the `Host` header (no DNS rebinding); strict
  content policy; nothing from the internet; values travel encrypted.
- **Storage:** every token, cookie, header, setting and cached home screen is encrypted with
  AES-256-GCM under a key from the Android Keystore. No `SharedPreferences`, nothing in plain text.
  Jellyfin passwords are never stored.
- **Backup:** `allowBackup="false"`, no backup and no device transfer; the files also lie in the
  folder Android never backs up.
- **Exported parts:** the main screen (launcher, search, links to one title by id: no way around a
  PIN or the kids' mode), system search (guarded by Android's own permission, only for the last
  profile, never for one with a PIN) and the music service (L6). The update receiver is private.
- **Web view:** JavaScript is on because login pages need it; no bridge into the app, no access to
  files, no mixed content, certificate errors stop the page, cookies are deleted with "Remove
  server" and "Reset app".
- **Certificates:** no trust-all, no disabled host name check anywhere; one HTTP client for
  everything.
- **WebSocket:** the app opens none, so there is nothing to reconnect; it asks the server instead.
  (True for this audit. Since 0.5.0-alpha.1 there is one, for remote control: `ServerSocket` and
  `ServerConnection`, through the one HTTP client.)
- **Proxy session expires during playback:** the player stops, asks to sign in, and goes on at the
  same place (tested with a fake proxy, and on an emulator with real playback).
- **Release APK:** shrunk and obfuscated with R8, resources shrunk, not debuggable; the mapping file
  is published with each release. Label "Foyarr" and icons for all densities (160 to 640 dpi) are
  right, see "Known quirks" in `TESTING.md`.
- **Pictures:** asked from Jellyfin in the size in which they are shown.

## Measurements

**All numbers come from an Android TV emulator on GitHub's machines (Android 14, 2 processors, no
graphics chip), none from a TV.** The release code was measured, against a made-up server. Such a
machine is slow and every run gets another one: only versions in the same row can be compared, and
the times say nothing about how long it takes on a box.

### Start

Cold start, median of 20 starts per version, in milliseconds. "Posters" is the time until the home
screen shows pictures, which is what a person waits for. The first frame alone misleads: with the
new design it is the start screen, and that is quick to draw.

| Run | What | Before | Hardened, old design | 0.4.0-alpha.3 (hardened, new design) | Later try |
| --- | --- | --- | --- | --- | --- |
| 1 | first frame | 3058 | | 2009 | |
| 1 | posters | 5651 | | **6923** | |
| 2 | first frame | 1723 | 1791 | 1299 | 1328 (a) |
| 2 | posters | 4138 | 3896 | **5159** | 4663 (a) |
| 3 | first frame | 3716 | 3674 | 2585 | 2675 (b) |
| 3 | posters | 6955 | 6835 | **8049** | 8257 (b) |

(a) The "rr" lies still for the first second. (b) Also nothing is composed again when the start
ends; that did not help.

- **The hardening did not make the start slower.** Reading the stored values off the main thread
  and with one Keystore operation instead of ten does not show on the emulator either, which has no
  slow secure hardware.
- **The new start screen did: in 0.4.0-alpha.3 the posters come 1.0 to 1.3 s later** (16 to 25 %).
- In 0.4.0-alpha.4 the start screen no longer appears when rows are known from the last time, which
  is every start of a profile but its first. **Whether that wins the time back is not measured:** GitHub stopped
  running jobs for this repository before (account limit).

### Scrolling and the rail

The app's own work while browsing 12 rows, and while opening and closing the rail; median of 10
passes, in milliseconds. How many frames come late cannot be said: without a graphics chip every
frame takes about 130 ms, whatever the app does.

| Run | What | Before | After |
| --- | --- | --- | --- |
| 1, with M23 | home: composing / layout | 955 / 445 | 979 / **637** |
| 2, without M23 | home: composing / layout | 630 / 310 | 630 / 307 |
| 3, without M23 | home: composing / layout | 606 / 345 | 563 / 257 (5 passes) |
| 1 | rail: composing | 309 | **221** (-28 %) |
| 2 | rail: composing | 84 | **68** (-19 %) |
| 3 | rail: composing | 75 | **54** (-28 %) |

- **M22 (rail) helped,** M23 (a few tiles per frame) did the opposite and was taken out. It is in
  0.4.0-alpha.3 and gone in 0.4.0-alpha.4.
- Scrolling the home screen costs what it did before the hardening.

### Open

- **The start of 0.4.0-alpha.4** and **M24:** GitHub → Actions → "Benchmark" → "Run workflow", part
  "start" (about 40 minutes of the account's time). It compares before, 0.4.0-alpha.3, the current
  state, and the current state with the recorded profile.
- **One pass in run 3 failed:** the app was opened again after browsing, and the TV's launcher was on
  screen instead, with its own introduction. Once in about 60 openings of the newer versions. Four such
  openings in a row work in a test (`WarmStartTest`), so it is not known whether the app closed or
  the launcher came to the front. The benchmark now prints crashes.
- **Memory while playing 4K** was not measured: the emulator cannot decode 4K. H3 limits the buffer by
  calculation; Y12 in `TESTING.md` tries it on the box.
