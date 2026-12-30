# Parity with the official Jellyfin app for Android TV

**Rule: nobody who switches from the official app to Foyarr may lose a function.** Foyarr adds proxy sign-in and a better experience on top; it does not trade functions for them.

Baseline: the functions visible in the official app's text resources on 16 December 2026 (around version 0.20). Use the official app and its public documentation to understand behaviour. Do not copy its code.

Status: `planned`, `partly built`, `built` (automated tests pass), `confirmed` (works on the owner's devices). `1.0.0` is only possible when every line is `confirmed` or the owner has crossed it out. Functions may move to a better place or work automatically, but then the line says how. Never remove a line silently. The status of milestone 1 is taken from its report; check it against the code before you rely on it.

## Sign-in and accounts

| Function | Milestone | Status |
|---|---|---|
| Server address, saved servers, several servers | 1, managing several servers 3 | built, untested on device (hold OK on "+" → "Servers and profiles": add, rename, move, remove; each server keeps its own profiles, proxy cookies and headers) |
| Find servers on the local network | 3 | built, untested on device (Jellyfin discovery on UDP 7359, "Found on your Wi-Fi" on the first screen with the address that will be used, checked before it is offered; 0.3.0-alpha.1 could not add a found server, fixed) |
| User and password, Quick Connect | 1 | built |
| Account picker, sort accounts, remove account or server | 1, sorting 3, complete removal 0.3.0-alpha.3 | built, untested on device (profiles grouped by server; order as added, last used first or A to Z; "Remove server" in the profile menu, Settings → Server (every profile, not only admins), Diagnostics and "Servers and profiles", with a confirmation and the PIN of each locked profile: signs every profile of that server out on the server if it answers, deletes their tokens, settings and home rows, the proxy cookies, the sign-in page's cookies, all cached images, preloaded episodes and the server's own settings, then the first-start screen if no server is left; "Reset app" in Diagnostics deletes everything like a fresh install) |
| Start with the last account, or always ask for credentials | 3 | built, untested on device ("When the app starts": Who's watching (skipped with one profile without PIN), always ask, the last profile; a PIN is always asked. After Android closed the app in the background it always asks who is watching, IDEAS C7. Back twice at the top of the home screen closes the app, IDEAS C8) |
| Sign-in through a proxy (beyond the official app): Cloudflare Access, Pangolin, NetBird | 1, NetBird 6 | built; NetBird untested on device and with a real NetBird |
| Clear messages for TLS, timeout, outdated or unfinished server | 1 | built |

## Browsing

| Function | Milestone | Status |
|---|---|---|
| Continue watching, Next up, Recently added, Because you watched | 2 | built, untested on device (plus mixed rows: people, genres, decades, collections and more) |
| My media: every library reachable, also home videos and mixed libraries | 2 | built, untested on device (own entry in the navigation rail; folders open further) |
| Choose and order home sections | 3 | built, untested on device (Settings → "Home and browsing" → "Home sections": show, hide, move; the curated rows are one section; home screen only) |
| Next up cutoff, row of season premieres | 3 | built, untested on device (30, 90, 180, 365 days or no limit, 365 by default as in Jellyfin web; "rewatching" switch; "Season premieres" row) |
| Library views: suggestions, genres, by letter, favourites, collections, all items | 2 | built, untested on device (curated Films, Series and genre pages, genre picker, A to Z grid with letter jump, My list, collections row and collection pages, My media) |
| Sort by name, date added, premiere date, community, critic and age rating, runtime, last played, random | 2 | built, untested on device (A to Z grid, also play count; kept per profile) |
| Filters: favourites, unwatched | 2 | built, untested on device (also genre, decade, 4K, HDR; kept per profile) |
| Image type (poster, thumbnail, banner), size, grid direction per library | 3 | built, untested on device ("View" on every grid, kept per library; also watched marks always, series only or never, and missing episodes on or off) |
| Watched and unwatched indicators, missing and unreleased episodes | 2, options 3 | built, untested on device (✓ and unwatched count on tiles, missing and unreleased episodes dimmed); options planned for 3 |
| Search with voice | 2 | built, untested on device (results while typing, the keyboard's button leads to them; voice where the TV has speech recognition; typing with the phone) |
| ~~Android TV home screen channels~~ and system-wide search | 3 | channels struck by the owner on 2026-12-20: Foyarr does not publish rows to the TV's own home screen (Android TV channels, Play Next, Google TV, Fire TV). System-wide search: built, untested on device, through Android's search provider for the last profile without a PIN (setting "Titles in the TV's search"); it can only work where the launcher asks apps (classic Android TV), not on Google TV or Fire TV, which search only partner catalogues. Since 2026-12-28 a title or a search from there first asks "Who's watching?" (with the PIN) and opens in the chosen profile) |
| Playlists: show, play, add to | 3 | built, untested on device (in My media and search; play in their order, shuffle; "Add to playlist" in every title menu, only playlists the profile may change, or a new one) |
| Delete items from the server, if the user may, with confirmation | 3 | built, untested on device (details → More, only when Jellyfin says the user may; "Keep" focused first) |

## Details

| Function | Milestone | Status |
|---|---|---|
| Resume, start over, play first unwatched, shuffle, play all | 2 | built, untested on device (series and collections play on through a queue, which the player follows) |
| Trailers (local), additional parts, specials, extras | 2 | built, untested on device (specials as their own season tab) |
| Online trailers, opened in another app | 3 | built, untested on device (Trailer button; several trailers, local and online, in one list) |
| Versions of the same title | 2 | built, untested on device (version button on the details page) |
| Audio and subtitle choice before playing | 2 | built, untested on device (sent to Jellyfin with the playback request; can be changed again in the player) |
| Chapters, cast and crew, guest stars, person page with age and filmography | 2 | built, untested on device |
| Similar titles, ratings, end time, media badges (4K, HDR, Dolby Vision, Atmos, DTS) | 2 | built, untested on device |
| Mark watched or unwatched, favourite | 2 | built, untested on device (hold OK everywhere, details page, episodes) |

## Video playback

| Function | Milestone | Status |
|---|---|---|
| Direct play, direct stream, transcoding, reported capabilities | 1 | built |
| Playback info | 1 | built |
| Audio track, subtitle track, quality, playback speed, zoom mode | 2 | built, untested on device ("Audio & subtitles" and "More" in the icon row of the player, panels from the right; tracks remembered per series, else the Jellyfin language settings; speed per series; zoom per profile) |
| Subtitle colour, background, edge, size, weight, position, delay, preview | 2 | built, untested on device (drawn by the app, live preview in settings and in the player; delay for the current playback) |
| PGS and ASS direct play, option to burn in while transcoding | 2 | built, untested on device (one switch each in settings; burned-in subtitles are named in the info overlay) |
| Media segments: ask, skip or nothing, for each type | 2 | built, untested on device (intro, recap, preview, credits, commercial) |
| Trickplay, chapters, skip length, back a little on resume | 2 | built, untested on device (preview pictures repeated in the device test of 0.4.0-alpha.2: fixed, checked against a real set of the demo server) |
| End time in the player ("Ends at 21:43", following the playback speed) | 2 | built, untested on device (found missing in the device test of 0.2.0-alpha.1; also for the chosen position while seeking) |
| Next episode with or without picture, timer length, queue, still watching | 2 | built, untested on device (card with picture, small card or off; 5 to 30 s) |
| Cinema mode: intros and previews before a film | 3 | built, untested on device (on by default as in the official app; needs an intro plugin on the server; "Skip to the film" with OK) |
| Refresh rate switching, scaling on TV or device, start delay | 2, options 3 | built, untested on device (refresh rate off by default; resolution when switching, start delay 0 to 10 s on the advanced playback page) |
| Audio output direct or stereo, night mode, passthrough per format | 3 | built, untested on device (night mode is Foyarr's own compressor; stereo and night mode turn passthrough off; only formats the TV reports are offered; each format is "Receiver", "TV decodes" (only with a decoder on the box, then never sent as bitstream) or "Server converts" (the device profile leaves the codec out, so Jellyfin converts only the sound, to Dolby Digital if the receiver takes it, else stereo AAC, and the picture stays direct); the sound check that sets them from "Can you hear this?", IDEAS W8, and "No sound?" in the player, IDEAS W9, are built, untested on device) |
| Override HDR formats, Dolby Vision profiles, codec levels, software codecs, FFmpeg audio | 3 | built, untested on device, except FFmpeg audio: **decided (owner, 2026-12-21): left out for good**, so Foyarr stays free of GPL code (the only ready decoder, Jellyfin's `media3-ffmpeg-decoder`, is GPL-3.0); the server converts audio the device cannot play. A sound check and "No sound?" in the player (IDEAS W8, W9) cover what FFmpeg would have fixed |
| Buffer size, maximum bitrate | 2, buffer 3 | built, untested on device (maximum bitrate at home and away, and per playback; buffer automatic, more or much more) |
| External player | 3, see note | built, untested on device ("Video player: another app"; VLC, MX Player and Just Player return the position; the local address only lives while the other app plays) |

**External player behind a proxy:** another app does not have the proxy session, so a normal link fails. Offer the stream through a local address on the device (`127.0.0.1`, random port, random path, only while playing) that adds the session. Never hand cookies or tokens to another app.

## Live TV

| Function | Milestone | Status |
|---|---|---|
| Channels, favourite channels, On now, Coming up, guide with filters | 4 | built, untested on device ("Live TV" in the rail, only when the server has it; "On now" also as a home section; never tried with a real tuner) |
| Channel change while watching, direct stream option | 4 | built, untested on device (Up, Down, channel keys, numbers, list with Left; direct stream in the options and the settings) |
| Recordings, schedule, record once or series with all options, cancel | 4 | built, untested on device (every option Jellyfin's own form has; only for users who may manage Live TV) |

## Music, photos, other

| Function | Milestone | Status |
|---|---|---|
| Artists, album artists, albums, songs, playlists, instant mix | 4 | built, untested on device (also genres, search, curated rows) |
| Queue, shuffle, repeat, background playback, now playing, lyrics if available | 4 | built, untested on device (how long it plays on after Home depends on the TV) |
| Photos and albums, slideshow with duration | 4 | built, untested on device (also random order and favourites) |
| Screensaver with age limit | 3 | built, untested on device (also "unwatched only"; titles without a rating are left out when a limit is set) |
| Books and audiobooks: check what the official app really offers on TV, then decide with the owner | – | **left out, decided by the owner (2026-12-22).** Nothing is lost: the official app hides book libraries and has no audiobook player |

## App

| Function | Milestone | Status |
|---|---|---|
| Remote control from the dashboard and from other Jellyfin apps: play, pause, stop, seek, next, previous, tracks, volume, "Play on this device", "Send message" | 5 | built, untested on device; tried on a computer with a real Jellyfin 12.4, not from the dashboard's own page (line added 2026-12-28: it was missing here, and Foyarr could not be controlled). Tested in the whole app against a fake server that sends what Jellyfin 12 sends. Photos cannot be sent to the TV; nothing arrives while the TV shows its own screensaver or another app, except for music that plays on |
| Watch together (SyncPlay groups) | 5 | built, untested on device; tried on a computer with Jellyfin's web client in the group, never with its other apps. For the household; across homes decided against (`docs/IDEAS.md`). Create, join, leave, who is in it, play, pause, jump, next and previous for everybody, the group's queue. Tested in the whole app with several devices against a fake server that keeps groups by Jellyfin 12.4's rules. Not in a kids' profile. Films, episodes and videos only: for music in a group the TV steps aside. Shuffle and repeat of a group are left to the other apps |
| Themes, clock display, backdrop options, remote button mapping | 3 | built, untested on device (instead of the official themes: an accent colour and three levels of darkening, **accepted by the owner 2026-12-21, confirmed 2026-12-24: the setting stays, champagne is the default**; green, purple and blue to choose, white and gold became champagne, and the focus frame is always white; background picture sharp, soft or off; clock in the menus, while watching, always or never, off by default (accepted); audio track and subtitle buttons, any spare key) |
| Crash reports to the own server only, off by default | 3 | built, untested on device (redacted, sent at the next start to the server of the last profile; the app's log optional) |
| Report playback capabilities, clear image cache, licences | 3 | built, untested on device (the report goes to the own server's log folder; licences read from the libraries at build time) |

## Beyond the TV app

Seerr requests: built in milestone 5, untested on device (`docs/IDEAS.md`, C5 and S1 to S6).

Later, not started (owner, 2026-12-30); nothing of it is dropped, the details are in `docs/IDEAS.md` under
"Later milestones":

| Function | Milestone | Status |
|---|---|---|
| Phone and tablet layout, Android only | 7 | planned |
| Downloads for watching offline, also through Cloudflare Access, Pangolin and NetBird | 7 | planned |
| Chromecast | 7 | planned; open question: a Chromecast cannot sign in to a proxy itself |
| iPhone and iPad | later, a milestone of its own | planned |
