# Foyarr, milestone 4: navigation rail, player extras, family and admin, Live TV, music and photos

Milestones 1 to 3 are built. On the STRONG Leap-S3 4K the owner confirmed on 0.3.0-alpha.3: every
sign-in path, server discovery, DTS converted to Dolby Digital by the server, "Remove server" and
the settings gear. Milestone 4 starts with a new navigation, then builds every IDEAS line marked
for milestone 4 and the remaining PARITY lines (Live TV, music, photos).

This brief is meant to run **overnight without the owner**. Work through all phases in order and
do not wait for answers between them. When a decision is needed, take the most reasonable one,
write it into `docs/PROGRESS.md` under decisions, and go on.

## What matters most

The owner's priorities in `CLAUDE.md` apply, and `docs/IDEAS.md` is binding like `docs/PARITY.md`.
In addition:

- The navigation rail in phase A changes every screen. Get it right before anything else, and keep
  every focus path working.
- Live TV, music and photos are new areas. Build them in the same style and quality as films and
  series, not as a quick list.
- New options go into settings or menus. The best experience must come without opening settings.

## Before you start

1. Read `CLAUDE.md`, `docs/PROGRESS.md`, `docs/PARITY.md` and `docs/IDEAS.md`. Update `CLAUDE.md`
   and `docs/PROGRESS.md` so they point to this brief.
2. If I send device test results at any time, fixing them comes first.
3. Check every Jellyfin endpoint and library version against the real source. If something does
   not exist or behaves differently, choose the closest alternative and note it.
4. Versions: `0.4.0-alpha.n` during this milestone. Milestone 3 stays open until I confirm it.
5. After **each phase**: full check green, pushed to `main`, CI green, `docs/TESTING.md` has the
   new device steps, PARITY and IDEAS updated, `docs/PROGRESS.md` says which phase is next. That way
   any interruption can continue with "continue".
6. Never start the release workflow. At the very end prepare `0.4.0-alpha.1` and tell me to press
   the button.

## Phase A: navigation rail

Replace the top menu with a left navigation rail, as Netflix and Google TV do.

- **Collapsed:** 72 px wide on 1920×1080, inside the existing left margin, so content does not move.
  Icons from the top: Home, Films, Series, My list, My media, Search, and later Live TV, Music and
  Photos when those libraries exist on the server. At the bottom: Settings (gear) and the profile
  picture. A dark gradient from the left behind the rail keeps the icons readable on bright
  backdrops. Current section white, others light grey.
- **Expanded:** when the focus moves left past the first item of a row, the rail slides open in
  about 250 ms and shows a label next to every icon. The rest of the screen dims; nothing moves.
  The focus starts on the current section. Focus style as our buttons (white background, black icon
  and label).
- **Keys:** up and down move within the rail; the page changes only on OK. Right or Back closes the
  rail and returns the focus exactly where it was. On the home screen Back first goes to the top,
  then opens the rail (changed by the owner on 2026-12-25: a second Back closes the app instead,
  IDEAS C8). The Menu key opens the rail with the focus on Settings. The profile picture
  opens the profile switch; the old profile panel and the top menu go away.
- Hidden in the player, the screensaver and the pause screen. "Reduce motion" turns the slide into
  a short fade.
- The top area of every page is now free of navigation; let the title block and backdrop use it.
- Update all focus tests, take new screenshots of every main screen into `docs/screenshots/`, and
  check them against the designs.

## Phase B: player extras

IDEAS W10, W12, W13, W14, W16 to W21, as described there. Notes:

- **Audio delay (W10):** check first whether Media3 can shift audio when it goes unchanged to the
  soundbar. If not, shift the picture instead or explain the limit in the setting. Test with the
  emulator clips.
- **Clear track lists (W16):** check what is already shown and fill the gaps; use the same names on
  the details page.
- **After a film (W21):** never more than one automatic suggestion without a key press.

## Phase C: family and comfort

IDEAS C1, C4, C5, N5, N11, W7 and W22.

- **Phone as remote (C1):** reuse the phone page and its encryption from sign-in. While the remote
  is open, the TV shows a small note "Phone connected" and a way to disconnect it.
- **Kids' profile (C4):** a profile setting, only an adult with Jellyfin admin rights or the
  profile's PIN can switch it. Calm interface, large tiles, only titles allowed by the Jellyfin
  parental rating, no settings, no "Remove server", no delete. Leaving needs an adult's PIN.
- **Jellyseerr requests (C5):** the server address and an API key are entered once by an admin and
  stored like other secrets; every request goes through the one network layer. If Jellyseerr sits
  behind the proxy too, it uses the same proxy session. Hide everything when it is not set up.
- **Silent trailer (N5)**, **Coming soon (N11)**, **automatic quality away from home (W7)**,
  **low-power mode on its own (W22)**.

## Phase D: for the owner as admin

IDEAS A1 and A2.

- **Who is watching (A1):** Jellyfin sessions, for admins only.
- **Update notice (A2):** the repository is still private, so build it but keep it switched off,
  and explain in `docs/PROGRESS.md` what has to happen when the repository becomes public.

## Phase E: Live TV

PARITY lines for Live TV. Build the whole area even though the demo server has no channels: use a
fake Live TV backend in the tests that answers like Jellyfin 12.

- Channels as a guide in the familiar style (time axis, channels as rows, now marked), favourite
  channels, On now, Coming up, filters.
- Channel up and down while watching, with a small info card; direct stream option.
- Recordings and timers: record once or the series with the options Jellyfin offers, cancel.
- Everything through the proxy, including the live streams.
- If the server has no Live TV, the rail item and every Live TV row stay hidden.

## Phase F: music and photos

PARITY lines for music and photos.

- **Music:** artists, album artists, albums, songs, playlists, instant mix. A player with queue,
  shuffle, repeat, "now playing" with the cover large, lyrics if the server has them. Playback in
  the background with a media session; check how Fire OS and the STRONG box treat background apps
  and keep playing as long as the platform allows.
- **Photos:** albums and a slideshow with a chosen duration.
- **Books and audiobooks:** do not build. Check what the official app offers on TV, write the
  result into `docs/PARITY.md` and `docs/PROGRESS.md`, and ask me in the final report.

## Testing without a TV

As before: fake proxy, demo server, fake backends for Live TV, emulator for playback, screenshots
of every new screen, focus tests for every path. Especially:

- the rail on every screen, from every edge, with and without "Reduce motion"
- a kids' profile can never reach settings, adult titles or deleting
- the phone remote refuses a second phone and stops when the TV leaves the screen
- Live TV and music through the fake proxy, including an expiring proxy session

## At the end

Prepare `0.4.0-alpha.1` (version, changelog, release notes with what to test first) and tell me to
press the release button. Report what works, how it was tested, what only I can test, every
decision you took without me, the PARITY and IDEAS status, and the three biggest risks for
milestone 5.
