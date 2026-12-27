# Foyarr, milestone 2: home screen, details, series and a complete player

Milestone 1 can sign in, switch profiles and play a film. Milestone 2 turns that into an app people enjoy using.

## What matters most

1. **No lost functions.** Whoever switches from the official Jellyfin app must find everything it can do. `docs/PARITY.md` is the binding list. Update its status with every feature, and tell me before you leave anything out.
2. **Proxy sign-in always works.** Every new feature goes through the one network layer and is tested behind the fake proxy.
3. **It feels great.** The app opens instantly, reacts to every key at once, remembers everything and rarely asks a question. If a function makes a screen crowded, move it into the menu on long OK, "More" or settings instead of dropping it. Defaults suit someone who never opens the settings.

All rules from `CLAUDE.md` and milestone 1 still apply: commit to `main`, versions, progress file, no private data, no code copied from other clients. Read `docs/PROGRESS.md` first.

New designs are `docs/design/07-home` to `13-films-row`. Films, names and the decorative title fonts in them are placeholders; the German text is final.

## Before you start

1. Read my device test results, if I gave you any, and fix those problems first. Anything that blocks sign-in or playback on a real device comes before every feature here.
2. Check every Jellyfin endpoint you plan to use against the SDK and the demo server (12.x) instead of relying on memory. If one named here does not exist or behaves differently, tell me and propose the closest alternative.
3. Work through phases A to D in order. After each phase, all checks are green and `docs/TESTING.md` contains the new steps. Publish a pre-release after each phase **only if I have confirmed that the signing secrets are set**; otherwise continue without tags.
4. Milestone 2 becomes `0.2.0`, with `0.2.0-alpha.1` and so on before it. Publish `0.2.0` only when I confirm it on real devices.

## Phase A: clean up milestone 1

- **Sign out needs the PIN.** Removing or signing out a PIN-protected profile asks for its PIN first. "Forgot PIN" is possible by entering that user's Jellyfin password.
- **Never lose a position.** If the server cannot be reached when playback stops, keep the position on the device and send it as soon as the connection or proxy session is back. Do not overwrite a newer position from another device.
- **Start over** exists wherever a film or episode can be resumed.

## Phase B: home screen

### Layout and movement

The focused title fills the screen. Rows sit below it. See `07-home` and `08-home-second-row`. Values are pixels on 1920×1080, divide by 2 for dp and sp.

| Item | Value |
|---|---|
| Title block | Left 96, bottom edge at 570 |
| Title | Jellyfin logo image, at most 700×130. Without a logo: Albert Sans bold, 96, at most 2 lines |
| Facts line | Year, length or seasons, genre, quality. 26, gap 32, no separators |
| Description | 720 wide, 2 lines, then ellipsis |
| Row title | Top 610, size 30 semibold |
| Tiles | Top 672, gap 28, radius 8 |
| Wide tile (Continue watching, Next up) | 372×209, progress bar 7 high, title and remaining time below |
| Poster tile | 200×300 |
| Distance between rows | 400 |

- The active row always sits at the same height. Moving down slides the next row into place; the row above fades out within 100 ms while moving 50 px up, so it never crosses the title block. The next row shows at 55 % opacity.
- The single focus frame glides and changes size between wide and poster tiles. Tiles do not scale.
- If a row is longer than the screen, the frame moves until the last visible place, then the row moves under it.
- Background and title block follow after 130 ms of rest. Crossfade 450 ms. Preload the images of the neighbours in all four directions.
- Every row remembers its position.
- The menu (Home, Films, Series, My list, Search, profile) is visible in the first row and fades out further down.
- **Back** jumps to the first row, then to the menu, then to the profile picker. It never closes the app by accident.
- **OK** in Continue watching and Next up plays at once. Everywhere else it opens the details. Holding OK opens a small menu: details, start over, mark as watched, add to my list, remove from Continue watching.

### Rows

Fixed at the top, when not empty: Continue watching, Next up, Recently added films, Recently added series.

Below them a long, mixed list, loaded while scrolling:

| Row | Source |
|---|---|
| Because you watched "{title}" | Similar items for recently finished titles |
| More with {actor}, More by {director} | People from titles this person finished |
| Genres, and combinations that exist in the library | For example Science fiction, Dark thrillers, Action comedies |
| Films of the 90s, Under 100 minutes | Item queries |
| Top rated and not yet seen | Community rating, unplayed |
| Started and forgotten | Progress, not touched for 30 days |
| Watch again | Watched more than 12 months ago |
| Collections | Box sets |
| Seasonal | Halloween in October, Christmas in December, by tags and genres |

Rules:

- Mix the order daily per profile, with the date and profile as seed. It stays the same for the whole day, so people find things again.
- Genres this person watches often come first.
- A row needs at least 6 titles. A title appears in at most 2 of the mixed rows on one day. Never two rows of the same kind in a row.
- Do not invent filler when the library is small. A short page is fine.
- All of this is computed on the device from Jellyfin data. No external services, no tracking.
- Row titles are complete translatable sentences in both languages, never glued together from fragments.

### Speed

- Show the last known home screen from a local cache at once, then refresh quietly. Never move anything under the focus while refreshing; apply changes to visible rows on the next visit.
- Load rows three ahead. Ask the server for images in the size they are shown.
- Placeholders in final size, no spinners.
- Add a macrobenchmark for scrolling and for cold start, plus a baseline profile.
- Targets on a real Fire TV: home visible within 1.5 s after choosing a profile, at most 5 % slow frames while holding a direction key. Show both values in Diagnostics.
- "Reduce motion" in settings: no sliding, only short fades. Suggest it once if the device keeps missing the target.

**Done when** a library with 2,000 titles scrolls through 40 rows without losing focus or jumping.

## Phase C: details, series, lists and search

**Film** (`09-film`): the rows slide away, the background stays and the title block moves down and grows to 116 %. Buttons: Resume or Play, Start over, Trailer (only if one exists locally), My list. Below: remaining time, audio, subtitles. Scrolling down shows chapters, cast and crew, extras, and similar titles. If there are several versions, the button row has a version choice. Person pages show age and filmography from the library.

**All details:** media badges (4K, HDR, Dolby Vision, Atmos), ratings, end time, audio and subtitle choice before playing, mark as watched.

**Series** (`10-series`): same scene. The first button names the episode to continue with. Seasons are tabs, changing them swaps the episodes without reloading the screen. The season and episode to continue with are preselected. Unwatched episodes show no description that could spoil them if the person turned on "Hide spoilers" (off by default).

**Films and Series are curated pages, not alphabetical lists** (`12-films`, `13-films-row`). They use the same scene, focus frame and row rules as the home screen, limited to that category, and are just as long:

- *Films:* Continue watching, New for you, Because you watched, moods and genre combinations, Under 100 minutes, decades, directors and actors, film series and collections, Top rated and not yet seen, Watch again.
- *Series:* Next up, New seasons and episodes, Started series, Because you watched, genres, Short series with one season, Finished series you can watch to the end, Top rated and not yet seen.
- The order is mixed separately from the home screen, so the same rows do not appear at the top of both.
- Two buttons below the menu: **All genres** opens a large genre picker, and every genre has its own curated page built the same way. **Films A to Z** opens the complete poster grid for people who look for something specific, with a quick letter jump, all sort orders and filters (genre, decade, unseen, favourites, 4K, HDR). The choice is remembered per profile.
- If someone has several film or series libraries, the page combines them, and a picker limits it to one.
- **My media** is reachable from the menu and lists every library, including home videos and mixed ones.

**My list:** Jellyfin favourites.

**Search:** results while typing, films, series, episodes and people separately. Voice input where the device supports it. "Type with your phone" reuses the phone page.

## Phase D: player

- Audio and subtitle selection. Remember the choice **per series**, otherwise use the language preference of the Jellyfin user.
- Subtitle size, position, background and delay. Text subtitles are drawn by the app. Image subtitles (PGS) are shown directly when possible; burning them in on the server is the last resort, and the info overlay says so.
- Skip intro and Skip recap from Jellyfin media segments, shown only while the segment lasts. Setting: ask, skip automatically, never.
- Next episode: card during the credits with a 10 second countdown that can be cancelled. After three episodes without any key press, ask whether someone is still watching.
- Seeking with preview images (trickplay) when the server has them. Holding the key gets faster in steps. OK confirms, Back returns to the old position.
- Chapters, playback speed (remembered per series), zoom mode and quality can be changed while watching.
- Media segments for every type, each with ask, skip or nothing.
- PGS and ASS subtitles directly where the device can do it. Subtitle colour, edge and weight with a live preview.
- Match the display refresh rate to the film, with a setting because some TVs go black for a moment. Off by default until I have tested it.
- Quality limit: separate for the home network and for away. Home is unlimited by default.
- Controls hide after 4 seconds. The first Back hides them, the second leaves.
- The progress bar uses a colour from the artwork with at least 3:1 contrast against the dark background, otherwise white.

## Testing without a TV

Continue as in milestone 1: screenshots of every screen compared with the designs, focus tests for every path including long rows, dialogs and empty states, and the emulator for real playback. Also cover:

- fake libraries with 0, 5, 200 and 2,000 titles
- very long German titles, missing artwork, missing logo
- a server that answers after 3 seconds, and one that disappears while scrolling
- changing profiles: nothing of the previous profile is visible, not even for one frame
- the daily mix is stable within a day and different the next day

## Not in this milestone

These come later and are **not cancelled**. The milestone for each is in `docs/PARITY.md`:

- **3:** all remaining settings and video functions, external player, screensaver, playlists, Android TV home channels, several servers, switch between home and outside address, update check
- **4:** Live TV with recordings, music, photos
- **5:** phone and tablet, downloads, Chromecast, SyncPlay, Seerr
- **1.0.0:** every line in `docs/PARITY.md` is confirmed

## At the end

Report as last time: what works, how it was tested, what only I can test, where you deviated and why, the updated parity status, and the three biggest risks for milestone 3.
