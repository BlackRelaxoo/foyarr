# Changelog

All notable changes to Foyarr are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.6.0-alpha.4] - 2026-12-30

Untested on devices.

### Added

- **Foyarr's own profile pictures:** 24 drawings, eight of them with a wink, and eight more for kids, each on black or
  one of four calm colours. Choose one after adding a profile without a picture, or in the profile's options.
- The picture is stored as the person's picture in Jellyfin, so other apps show it too. If the server does not allow
  that or does not answer, it stays on this TV, and Foyarr says so.
- Kids' profiles only get suitable ones. When a profile with a funny picture becomes a kids' profile, it gets the bear.

### Fixed

- Requests: pressing "Request" on a series right after its page opened could offer single seasons although Seerr only
  allows the whole series. The press now waits for Seerr's answer.

## [0.6.0-alpha.3] - 2026-12-30

Untested on devices; its speed on a TV is not measured.

### Added

- **Colour from the film:** once the focus rests on a title, the background softly takes on a very dark shade of its
  picture's main colour, on Home, the category pages, the details and the A to Z lists. Black and white pictures stay
  black, and so do "Smaller pictures" (low-power mode) and kids' profiles. "Reduce motion" changes it at once.
- Setting "Colour from the film" under "Appearance", on by default.

## [0.6.0-alpha.2] - 2026-12-30

Untested on devices.

### Added

- **Title logos instead of written titles,** where Jellyfin has one: on the large picture of Home, on the details
  page, the pause screen, the screensaver, the credits card and the card for the next film. Wide and tall logos look
  equally large, with a soft shadow for bright pictures.
- The credits card names what is ending.

### Changed

- The written title comes back when a logo does not load or could not be read on a dark picture, such as black
  letters. Before, such a logo left the title empty or invisible. Screen readers always hear the title.

## [0.6.0-alpha.1] - 2026-12-30

Untested on devices and with a real NetBird.

### Added

- **Jellyfin behind the NetBird Reverse Proxy.** Sign in with the phone or the remote: the server's password, its
  PIN, or your account (SSO), with a code from an authenticator app where one is asked for. Works for everything:
  pictures, films, subtitles, remote control, watching together, invitations and Seerr's direct connection.
- **"Advanced" → "NetBird":** a header instead of a sign-in, because NetBird ends every sign-in after 24 hours.
- "Sign in once more" offers "Advanced" when the server is behind NetBird.
- Clear messages when NetBird refuses a person, a header or a country, and when an address only works inside a
  private network such as NetBird's.
- Sign-in pages can show a QR code or a number on the TV when it has to be seen.

### Fixed

- The address typed on the first start is no longer lost when "Advanced" is opened afterwards.
- A title put next from another device while a film was still loading could disappear for a moment.

## [0.5.0-alpha.4] - 2026-12-28

Untested on devices and with a real Seerr.

### Added

- **Requests through the Jellyfin plugin "Foyarr Companion".** If the server has it, Foyarr finds it by itself:
  nothing to enter on the TV, and Seerr's key stays on the server. Without the plugin the direct connection works as
  before.
- **"Your requests" on Home:** how far each one is, such as "Waiting for approval", "Searching" or "Downloading ·
  64 % · about 12 min left" with a progress bar. Can be hidden and moved like every row.
- **Not out yet:** the date it can be had, such as "Out digitally on March 12", instead of "Searching".
- **"… is here now"** as a quiet notice, also during a film, and as a button on Home that plays it.
- **Series by season:** "Seasons 1 and 2 here, season 3 downloading (5 of 10 episodes)" on the series' page, and
  single seasons can be requested.
- **Discover:** what is popular but not here yet, what comes soon, and what is popular on streaming services.
- A page for titles that are not on the server, with "Request".
- Seerr may sit behind a proxy of its own: with a service token or a sign-in with the phone.

### Changed

- The Top 10 from trends also comes through the plugin.
- "Jellyseerr" is called Seerr now, as the project calls itself.

### Fixed

- Seerr no longer receives the name of the TV that is meant for Jellyfin.
- After a short break of the connection, the way back into a group could take 12 seconds.

## [0.5.0-alpha.3] - 2026-12-28

Untested on devices and with Jellyfin's own apps in the same group.

### Added

- **Watch together** (Jellyfin's SyncPlay), for several screens in the household: make a group, join one, see who
  is in it, leave it. Whoever starts, pauses or jumps does it for everybody; whoever joins starts where the others
  are; when one has to load, the others wait. In the menu on the left and under "More" in the player, if Jellyfin
  allows it for the user. Not in kids' profiles.
- In the player a quiet "Together · 2" beside the clock, and short notices when somebody joins or leaves.

### Fixed

- After "Sign in once more" during a film it goes on where it was, not where it had been opened. In Live TV the
  channel chosen last comes back.

## [0.5.0-alpha.2] - 2026-12-28

Untested on devices.

### Changed

- **The TV's own search asks who is watching.** A title or a search text from there first shows "Who's
  watching?", with the PIN where the profile has one, and then opens in the chosen profile. The picker says
  what waits. Until now it opened in the last profile at once.

### Fixed

- A title from the TV's search no longer goes missing when the last profile has a PIN.
- A title that is on another server or hidden from the chosen profile says so, instead of a page that never
  loads.

## [0.5.0-alpha.1] - 2026-12-28

Untested on devices and with a real dashboard.

### Added

- **Remote control.** Foyarr can be controlled from Jellyfin's dashboard and from other Jellyfin apps, like
  the official app: play, pause, stop, jump, next and previous, sound track and subtitles, volume, "Play on
  this device", "Play next", "Add to queue", showing a title and typing text. For films, episodes, channels
  and music, also behind Cloudflare Access and Pangolin.
- **Messages from the dashboard** show as a quiet notice at the top, also during a film, for as long as the
  sender chose. Several come one after the other.
- The server hears how loud the TV is, so that other apps can show it.

### Changed

- Foyarr keeps a connection to the server open while it is on the screen or plays music.

## [0.4.0-alpha.8] - 2026-12-27

The first public version, from a fresh repository with a new signing key. **Copies up to 0.4.0-alpha.7 have
to be uninstalled once.** Untested on devices.

### Added

- Updates inside the app are switched on, now that the releases are public: the notice on start, "Update
  available" in the menu and "Check for updates" in the settings, built in 0.4.0-alpha.6. This version finds
  the next one by itself.
- A README for testers, a security policy with a private way to report problems, and a form for bug
  reports.
- "About and licences" names Java's library for older Android versions (`desugar_jdk_libs`, GPL-2.0 with
  the Classpath Exception), with its text and source. It has been in the app since the beginning.

### Changed

- The invitation page, the source link and the update check use the address `BlackRelaxoo/foyarr`.

### Fixed

- "About and licences": TMDB's logo was drawn 1 % too narrow.
- External player: a connection that comes in at the very moment Foyarr closes the player's address gets
  nothing any more.

### Security

- An update has to carry the same signing key as the installed app. Foyarr checks that itself now, before it
  hands the file to Android, which has always checked it.

## [0.4.0-alpha.7] - 2026-12-26

From the owner's first test on a Fire TV (0.4.0-alpha.6). Untested on devices.

### Changed

- The keyboard's own button ("Next", "Done", "Go") closes the keyboard and goes on to the next field or
  button. Signing in, saving and connecting still happen at once.
- Search: the keyboard's button moves the focus to the first result.

### Fixed

- Fire TV: text fields can be left. Back closes the keyboard, the next Back goes back. Before, Back,
  "Next" and "Done" did nothing and only Home led out. This holds for every text field, and for the
  sign-in page of Cloudflare Access or Pangolin on the TV.
- Phone as remote: Back on the phone closes the TV's keyboard first instead of leaving the page.

## [0.4.0-alpha.6] - 2026-12-25

From the owner's device test of 0.4.0-alpha.5. Untested on devices.

### Added

- Top 10 from real trends when Jellyseerr is set up: what the world watches this week, only titles
  the server has, in the order of the trends. Films only on the Films page, series only on the Series
  page, mixed on Home. Fewer than 5 matches, no Jellyseerr or a kids' profile: the server's Top 10 as
  before. The row's title says what it is based on.
- Back twice at the top of Home closes the app; in a kids' profile only with an adult's PIN.
- The app's version at the bottom of the open navigation rail.
- For new versions: a notice on start with what is new, "Update available" in the rail, and "Check for
  updates" in the settings. Still switched off while the repository is private.
- "About and licences" shows the version and TMDB's attribution.

### Changed

- Back at the top of Home no longer opens the rail; Left and the Menu key do.
- Test versions are offered as updates to whoever runs one, unless switched off.

### Fixed

- Series with many seasons: every season can be reached. Before, the focus jumped to the corner after
  the tenth or so, and "Resume" could not be reached any more.
- Back leaves the player while a title is still loading.
- The TV guide says "Loading …" until the programmes on screen are there. Before, a later part that
  came first made it look complete, and Right could skip a programme.

## [0.4.0-alpha.5] - 2026-12-24

Screen readers, "Who's watching?" after Android closed the app, and the small findings of the review
the owner decided on. Untested on devices.

### Added

- After Android closed Foyarr in the background, "Who's watching?" always comes first, with the PIN
  where the profile has one. The same profile returns to where that person was, with the way back;
  another profile starts at its home. In a kids' profile everyone else stays behind an adult's PIN.

### Fixed

- Screen readers (TalkBack, Fire TV's VoiceView) can read the home screen, Films, Series, genres and
  My list: every title with its facts, its row and its place, the buttons and the page's name. Posters
  elsewhere are one stop instead of several. Without a screen reader nothing looks different. Never
  tried with a real screen reader.
- Home: after something was played, going Back from another title leads to that title, not to the
  one played before.
- Kids' profile with a PIN of its own: pressing Back twice at its PIN after a start of the app opened
  the child's home.
- Search opened by the TV's own search keeps what was typed since when Back returns to it.

### Security

- Waiting after wrong PINs can no longer be cut short by changing the TV's clock.
- "Remove server" also clears the pictures the sign-in page had cached.
- The phone page is never offered on an address the internet can reach.
- Every cookie of a header is removed from the log, not only the first; backup rules name every area
  Android knows; the build names its GitHub actions by commit.

## [0.4.0-alpha.4] - 2026-12-24

Corrects two things that made 0.4.0-alpha.3 slower. Untested on devices.

### Changed

- When the app opens straight into a profile, the rows of the last time show at once. The start
  screen with the wordmark stays only when there are none yet; its "rr" lies still for the first
  second.
- The home screen builds a new row at once again. Spreading its tiles over several frames did not
  make scrolling smoother and cost more work.

### Fixed

- With the new start screen of 0.4.0-alpha.3 the posters came about a second later than before
  (measured on an emulator, see `docs/AUDIT.md`).

## [0.4.0-alpha.3] - 2026-12-24

Fixes from the device test of 0.4.0-alpha.2, new player controls, hardening before Foyarr goes to
friends and family, a new logo and accent colour. Untested on devices. All findings of the
hardening and what became of them: `docs/AUDIT.md`. The release notes on GitHub name only the
player's part: they were written before the rest was added.

### Added

- Player: a row of icons under the timeline, each with its label: play/pause, previous and next
  (episode, or chapter in a film), "Audio & subtitles", "Episodes" (series) and "More".
- The previous episode can be opened from the player.
- New logo: a proper adaptive launcher icon (round without gaps, monochrome layer for themed
  icons), a new banner, and the wordmark in the sign-in wizard and on the licences page.
- The wordmark while the app starts, only as long as the start takes (from Android 12 the system's
  splash screen with the icon), and a thin line at the top edge while pages load. "Reduce motion"
  keeps both still.
- A ring that runs down on the card of the next episode.

### Changed

- The player's menus are panels that slide in from the right beside the running picture ("Reduce
  motion": a short fade). "Audio & subtitles" has audio on the left and subtitles on the right and
  stays open after a choice; "Episodes" shows the season as a list.
- Player keys: with the controls hidden, Up and Down only show them. Down goes from the timeline to
  the icons. Back closes a panel, then hides the controls, then leaves. Up no longer opens the
  playback info; it is under "More" and on the Info key.
- Subtitles move beside a narrow panel, so a new style is visible while it is chosen.
- One accent colour, champagne: progress bars, new and unwatched badges, a bar beside the active
  entry of the rail, the player's timeline (no longer coloured from the film's picture), the chosen
  track, settings that are on, PIN dots and the check after signing in. The focus frame is always
  white. "Accent colour" offers champagne, green, purple and blue; white and gold became champagne.
- While Jellyfin restarts behind a proxy, its error page counts as "server not reachable", no longer
  as a reason to sign in again.
- The video buffer never takes more memory than the TV gives the app.
- The rail slides without being built again in every frame, and the home screen builds a few tiles
  per frame while scrolling instead of a whole row.

### Fixed

- Preview pictures while seeking repeated after the first sheet, and only a few showed for sets
  Jellyfin 12 had imported.
- "What did they say?" goes back to the subtitle set before (off or another track), and Jellyfin no
  longer remembers the temporary one as the person's choice.
- Skipping a film's credits started the suggested title at once; now its card with the countdown
  shows first.
- The credits card also shows for films without cast data, with what comes next.
- The app closed when the proxy's session had expired and the settings were opened or "Kids'
  profile" was switched.
- A short failure of the TV's key store could delete every sign-in; now only values that are really
  damaged are given up.
- The app closed on a full disk, on a TV without a (working) web view, on a header with characters
  that are not allowed, and on a malformed request to the relay for other players.
- Files with sign-ins could be empty after the power was cut at the wrong moment.

### Security

- Sign-in page on the local network: messages cannot be replayed, guessing gets slower with every
  round, and nobody can block the page or fill the TV's memory with it.
- Tokens are never sent over plain `http` after a redirect from `https`.
- Logs and crash reports no longer contain IP addresses, nor tokens and cookies loaded after a
  restart.

## [0.4.0-alpha.2] - 2026-12-22

Fixes from the device test of 0.4.0-alpha.1. The fixes themselves are untested on devices.

### Fixed

- Pages scroll fully back to their top when the focus is on their top row: film, series, person,
  Live TV and music pages, the settings and other long lists.
- A series page shows the series' own description again at the top, not that of the last episode.
- Back returns to the entry a screen or menu was opened from, with the list where it was: settings
  and every page in them, the profile's options, servers, library view and filters, details pages,
  search, Live TV, music and the player's options.
- Back while the licences were still loading left the settings.

### Changed

- Back from the PIN pad leads to the profile's options when it was opened there, and Back from
  "Add a server" and "New profile" to the list or the "+" they were opened from, instead of always
  to the last profile.
- Back from the options of a recording returns to the programme's menu instead of closing it.

## [0.4.0-alpha.1] - 2026-12-22

Milestone 4: navigation rail, player extras, kids' profiles, phone remote, requests, Live TV, music
and photos. Untested on devices.

### Added

- Navigation rail on the left: icons in the margin, open with Left at the edge or the Menu key.
- Player: audio delay per output, "Find subtitles", "What did they say?", chapter keys, season
  overview over the picture, "Stop after this episode", credits card, a suggestion after a film,
  the question "already seen?", and clear names for audio and subtitle tracks.
- Phone as remote: arrows, playback keys, seek bar and typing, encrypted, one phone at a time.
- Kids' profiles: calm screens with large tiles, only titles Jellyfin allows, left only with an
  adult's PIN.
- Requests through Jellyseerr, also behind the proxy, and "It arrived" on the home screen.
- Silent trailers in the title area (off by default) and "Coming soon" for series.
- Automatic quality away from home, and a low-power mode for TVs that do not keep up.
- "Who is watching" for Jellyfin admins.
- Live TV: what is on, guide, favourite channels, recordings and series recordings, a channel
  player with numbers and quick flipping.
- Music: curated rows, artists, albums, songs, playlists, genres, instant mix, search, a queue with
  shuffle and repeat, "Now playing" with synchronised lyrics, and playback in the background.
- Photos: albums and a slideshow with a chosen duration and order.
- Update notice through GitHub; built, but switched off until the repository is public.

### Changed

- The top menu and the profile panel are gone; everything in them is in the rail and the settings.
- The Menu key opens the rail (on Settings) instead of the settings themselves.
- Back at the top of the home screen opens the rail; the profile picker is behind the profile
  picture.

### Fixed

- The TV's own screensaver could start in the middle of a film.
- The player was sometimes used outside the main thread, which could end the app.

## [0.3.0-alpha.3] - 2026-12-21

Fixes from the device test of 0.3.0-alpha.2, settings next to the profile picture, removing a
server and resetting the app. Untested on devices.

### Added

- "Remove server" in the profile menu, in Settings → Server (for every profile) and in
  Diagnostics, with a confirmation and the PIN of each locked profile. It signs every profile of
  that server out on the server, deletes their sign-ins and settings, the proxy and sign-in page
  cookies, cached images and preloaded episodes, and returns to the first-start screen when no
  server is left.
- "Reset app" in Diagnostics: signs every profile out on its server, then deletes all of the
  app's data, like a fresh install.
- A settings gear in the top menu next to the profile picture; the Menu key opens Settings from
  anywhere on the home screen.

### Fixed

- "No" in the sound check now means the server converts that format: the device profile leaves
  the codec out, so Jellyfin converts only the sound (to Dolby Digital if the receiver takes it,
  else stereo AAC) and the picture stays direct. Before, a DTS film still went to the soundbar as
  DTS without sound.
- Turning passthrough off, stereo and night mode had no effect on the bitstream: Media3 1.11
  ignores the audio capabilities given to its sink builder when a context is set. A filtering
  audio sink now keeps every format that should not pass through out of the bitstream.
- "TV decodes" is only offered for formats the box has a decoder for.
- Removing a server left the sign-in page's cookies behind, so adding it again skipped the proxy
  sign-in.


## [0.3.0-alpha.2] - 2026-12-21

Fixes from the device test of 0.3.0-alpha.1, the sound check and "No sound?". Untested on
devices.

### Added

- Sound check in Advanced playback (IDEAS W8): a short test tone in Dolby Digital, Dolby Digital
  Plus, DTS and TrueHD, sent to the receiver as a bitstream only; "Can you hear it?" sets
  passthrough per format. No Atmos tone: no free tool can make one.
- "No sound?" in the player's options (IDEAS W9): the server converts the sound to stereo at
  once, at the same position; it stays on for the next episodes until playing ends.

### Fixed

- The home screen stayed empty after signing in: every Jellyfin request now runs off the main
  thread (Android stopped the SDK reading answers there).
- A failing row no longer empties the page; when nothing can be loaded, the page says so and
  offers "Try again".
- A server found on the Wi-Fi could not be added when its answer named no port or an address the
  TV cannot reach (Docker); Foyarr now tries the answer, that host on 8096 and the sender on 8096,
  and offers only an address that answers.
- Installers and file managers can open the app ("Open" after installing).
- A next episode fetched ahead and then dropped no longer leaves its start in the cache now and
  then.

### Changed

- First-start screen: found servers on the left with the address that will be used, the QR code
  keeps its place, "Advanced options" is "Advanced".
- Foyarr is licensed under the Apache License 2.0; the licences screen lists Foyarr itself and
  links the Jellyfin SDK's source for the exact version inside the app.
- Every release also carries the R8 mapping file.

## [0.3.0-alpha.1] - 2026-12-20

Milestone 3: connecting, curation, watching comfort and the remaining settings, plus the fixes
from the device test of 0.2.0-alpha.1. Everything new is untested on devices.

### Added

- Connecting: servers on the local network found by themselves; several servers, each with its
  own profiles and proxy session; server status with "last online" instead of error messages;
  Wake-on-LAN for admins; invitation links for guests (QR code, optional expiry).
- Curation: more curated rows (moods, time of day, binge, short, hidden gems, anniversaries,
  countries, awards, classics, film series), Top 10, timeline labels and new episodes; thumbs up
  and down; "Surprise me"; episode preview on series pages; automatic collections and person
  pages; choose and order the home sections; Next up cutoff and rewatching; picture type, size
  and grid direction per library; watched and missing episode options; playlists; deleting from
  the server; online trailers; titles in the TV's own search (classic Android TV).
- Watching comfort: pause screen after 30 seconds and screensaver (also in the menus) with age
  limit and "unwatched only"; sleep timer that gets quieter and darker; intros learned from a
  skip in episode 1 where the server has none; the next episode fetched ahead; cinema mode with
  the server's intros and trailers.
- Advanced playback: resolution when switching the refresh rate, start delay, buffer size, stereo
  or direct audio, night mode, passthrough per format, HDR and Dolby Vision on or off, highest
  H.264 and HEVC level, software decoders first.
- Another app as video player (VLC, MX Player, Just Player), also behind the proxy, through an
  address that only lives on the TV while it plays.
- Appearance: accent colour, background picture sharp, soft or off, darkening, clock; audio and
  subtitle buttons on the remote.
- Clear image cache, report playback capabilities to the own server, crash reports to the own
  server (off by default), licences.
- Releases are built and signed by a button in GitHub Actions.

### Fixed

- Back leaves the player and goes back step by step in menus.
- Releasing a held OK no longer presses the first button of the next screen.
- "Enter with the remote" signs in to Jellyfin on the TV.
- Stored values no longer go through the Keystore on every read (slow start on some boxes).
- The player shows when the film ends, as in the official app.

## [0.2.0-alpha.1] - 2026-12-19

First signed test build. Contains milestone 1 and milestone 2 (home screen, details, series,
lists, search and the complete player). Everything is untested on devices.

### Added

- Home screen with curated rows, a single gliding focus frame and a cached last state.
- Details pages for films, series, episodes and people; Films and Series pages with curated rows,
  genres and an A to Z grid with sort and filters; My list, My media and search with voice and
  the phone as keyboard.
- Player: audio and subtitle choice remembered per series, subtitles drawn by the app with style,
  position and delay, PGS and ASS played directly, skipping intros and credits from media
  segments, next-episode card and "Still watching?", trickplay seeking, chapters, speed, zoom,
  quality while watching, quality limits at home and away, refresh-rate matching.
- "Start over" when holding OK on a started title; "Forgot PIN?" with the Jellyfin password.

### Changed

- Signing out of a server and removing a profile ask for the profile's PIN.
- A position that could not be sent (no network, expired proxy session) is kept on the device and
  sent later, unless another device has a newer one.

## [0.1.0-alpha.1] - 2026-12-16

Not published: the signing secrets were set only during milestone 2, so its content first ships in
0.2.0-alpha.1.

First test build for real devices: sign in through the proxy with the phone, profiles, and
playing a film. Everything is untested on devices so far.

### Added

- Sign-in with the phone as keyboard: QR code on the TV, encrypted phone page (English and
  German), Cloudflare Access and Pangolin-like login pages in a WebView on the TV, Jellyfin sign-in
  by password or Quick Connect. "Enter with the remote" without a phone.
- "Sign in once more" when the proxy session expires, also in the middle of a film, which then
  continues at the same time.
- Advanced options: custom headers with Pangolin and Cloudflare service token presets.
- Profiles ("Who's watching?") as Jellyfin users, with the last watched film as background,
  optional PIN with lockout, profile options and Diagnostics.
- A temporary film grid with resume progress.
- Playback with a device profile from what the TV reports, direct play first, HLS transcoding
  otherwise; resume, progress reports, play and pause, 10-second seeking, and an info overlay with
  the transcode reason and the time to the first picture.
- Encrypted storage of cookies and tokens with an Android Keystore key; redacted log that can be
  downloaded on the phone page.
- CI: lint, unit tests, debug build and browser tests on every push; debug APK and Android TV
  emulator tests on demand; signed release APK on `v*` tags.

Versions up to 0.4.0-alpha.7 were released in a private repository; there are no downloads and no tags of
them here.

[Unreleased]: https://github.com/BlackRelaxoo/foyarr/compare/v0.4.0-alpha.8...HEAD
[0.4.0-alpha.8]: https://github.com/BlackRelaxoo/foyarr/releases/tag/v0.4.0-alpha.8
