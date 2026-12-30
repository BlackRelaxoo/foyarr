# Ideas beyond the official app

Functions the owner wants **in addition** to `docs/PARITY.md`. Agreed with the owner on
2026-12-20. Like PARITY, nothing here is dropped without asking the owner. The milestone column
is a proposal; the owner confirms it when the milestone brief is written.

Status: `agreed` (wanted, not started), `built`, `confirmed`, `open` (still to be discussed).

## Joining and connecting

| # | Function | Details | Milestone | Status |
|---|---|---|---|---|
| I1 | Invitation link | The owner presses "Invite someone" and gets a QR code or link to send. The guest gets the download, and on first start the server address and proxy are already filled in; only signing in is left. Optional expiry (for example 7 days) or single use. The link must contain no secrets. | 3 | built, untested on device (expiry 1, 7, 30 days or none; not single use: it needs a store Jellyfin does not offer, **accepted by the owner 2026-12-21**; the page works once the repository is public) |
| I2 | Find servers on the local network | Jellyfin discovery (UDP 7359). The first screen shows "Found on your Wi-Fi: <server name>" with the address that will be used; one press fills it in. An answer without a port or with an address the device cannot reach (Docker in bridge mode) falls back to that host on 8096 and the sender's IP on 8096; only an address where `/System/Info/Public` answers is offered. Explain in the help text that Docker in bridge mode needs port 7359/udp mapped. Same as the PARITY line. | 3 | built, untested on device (0.3.0-alpha.1 offered the server but could not add it: fixed, see PROGRESS) |
| I3 | Server status instead of errors | "Server not reachable, last online 5 min ago" with "Try again" and, with downloads in a later milestone, "Watch downloads". Wake-on-LAN button for admins in settings. | 3 | built, untested on device (\"Watch downloads\" waits for downloads) |
| I4 | NetBird as a third proxy | Next to Cloudflare Access and Pangolin, for every function of the app: SSO through the configured identity provider, password, PIN, and header authentication as the token for a device. Agreed 2026-12-30; the main case is a tester's Jellyfin behind the NetBird Reverse Proxy with a sign-in in front. NetBird-Only access (the TV runs NetBird's client) is documented, not built in. | 6 | built, untested on device and with a real NetBird |

## Netflix feeling

| # | Function | Details | Milestone | Status |
|---|---|---|---|---|
| N1 | More curated rows | For home, Films and Series pages: moods from genres and tags ("Feel-good", "Not for the faint-hearted", "To laugh", "True stories", "Switch off"); time of day and week (thrillers in the evening, long films at the weekend, family films on Sunday afternoon); "For the whole family" when several profiles are on the device; "Popular with you all" (liked by other profiles on this server, unseen by you); "Because you liked X" from thumbs up; "Complete to binge" (finished series, all episodes present); "Short and good" (one season or episodes under 30 min); "Hidden gems" (well rated, rarely watched here); "Just arrived" grouped by today, yesterday, this week; "Long time no see" (favourite series with new episodes); anniversaries ("Released 30 years ago today"); original language ("Korean series") when there are enough titles; award winners and classics when tags allow; "Continue the series" (part 2 is here, part 1 was watched). Same rules as milestone 2: daily mix, at least 6 titles, no duplicates. | 3 | built, untested on device (moods, time of day, together, because you liked, binge, short, gems, timeline, long time no see, anniversaries, countries, awards, classics, film series) |
| N2 | Top 10 on this server | Most watched in the last 7 days, with large outlined numbers next to the posters. | 3 | built, untested on device (server-wide for admins from Jellyfin's activity log, otherwise from the profiles on this TV; with Seerr set up, S6 takes its place) |
| N3 | Surprise me | Button on the home screen, optionally asks "How much time do you have?" (30, 60, 90 min, any). Picks an unwatched title that fits. | 3 | built, untested on device (opens the title's details page) |
| N4 | Thumbs up, thumbs down, favourite | Stored in Jellyfin so all devices know it. Feeds the curated rows. | 3 | built, untested on device (Jellyfin's like/dislike rating, `/UserItems/{id}/Rating`) |
| N5 | Silent trailer in the background | Starts after the focus rests 2 s. Off by default, never on weak devices. | 4 | built, untested on device (only trailers stored on the server that play without conversion) |
| N6 | Episode preview | Focus on an episode shows its picture and description larger. | 3 | built, untested on device |
| N7 | Recently added as a timeline | Today, this week, this month. | 3 | built, untested on device (labels on the posters of "Recently added") |
| N8 | Automatic collections | For example "All Marvel films in order", from Jellyfin collections and film series. | 3 | built, untested on device |
| N9 | Person pages | Picture, short biography, filmography from the library. | 3 | built, untested on device (person page from milestone 2) |
| N10 | New episodes hint | Note on the home screen plus a row "New for you". No push notifications. | 3 | built, untested on device |
| N11 | "Coming soon" page | Upcoming episodes of the series in the library with their air dates, grouped by day, from what Jellyfin knows (missing and unaired episodes, for example filled in by Sonarr). Hidden when Jellyfin knows of no upcoming episodes. | 4 | built, untested on device (button on the Series page) |

## Watching

| # | Function | Details | Milestone | Status |
|---|---|---|---|---|
| W1 | Pause screen | After 30 s paused: picture dimmed, "You're watching: <title>, S2 E4", episode description, rating, "Ends at 22:41 if you continue now". After 5 min it turns into the screensaver. | 3 | built, untested on device |
| W2 | Screensaver | After 3 min without a key press in the menus: large pictures from the library crossfade slowly, with title, year, rating and one line of description. Any key goes straight to that title. Times adjustable, option "unwatched only", kids' profiles see only their titles. Runs inside the app before the system screensaver takes over (no burn-in). | 3 | built, untested on device |
| W3 | End time in the player | "Ends at 22:41". | 2 | built |
| W4 | Preload the next episode | Starts loading during the credits so it plays at once. | 3 | built, untested on device |
| W5 | Sleep timer | After this episode, after 30, 60 or 90 min. Quieter and darker towards the end. | 3 | built, untested on device |
| W6 | Intro skipping without a server plugin | The app remembers where episode 1 was skipped and suggests the same from episode 2. A server plugin always wins. | 3 | built, untested on device |
| W7 | Automatic quality away from home | Lowers quality before buffering when the connection gets tight. At home always original. | 4 | built, untested on device (simulated connections only, not tried on a real slow one) |
| W8 | Sound check | In Advanced playback: plays a short test sound in Dolby Digital, Dolby Digital Plus, DTS, TrueHD and Atmos through passthrough, asks "Can you hear this?" for each, and sets passthrough from the answers. A device can report a format its soundbar or receiver cannot play (the owner's box reports DTS passthrough, the soundbar shows "unsupported"). Agreed 2026-12-21. Built: our own 6-second tone that walks the 5.1 speakers, made with `tools/soundcheck/make-sounds.sh` in DD, DD+, DTS and TrueHD; sent as a bitstream only (no decoder offered), so silence means the receiver cannot play it; a format the box cannot send at all is switched to decoding at once. **Atmos has no test sound:** no free tool can make one; Atmos travels inside DD+ or TrueHD, and the screen says so. 0.3.0-alpha.3 (device test of alpha.2: DTS answered "No" still went to the soundbar): "No" now means "Server converts": the device profile sent to Jellyfin leaves the format out, so Jellyfin converts only the sound (Dolby Digital if the soundbar passed that check, else stereo AAC) and copies the picture. "TV decodes" is offered only where MediaCodecList lists a decoder, and the player then never sends that format as a bitstream (Media3 1.11 ignored the restriction before, which was the cause). | 3 (after the device test fixes) | built, untested on device |
| W9 | "No sound?" in the player | An entry in the player's options that switches the current playback to audio the server converts (stereo or a format the device decodes) at once, at the same position, without leaving the player. Agreed 2026-12-21. Built: "No sound?" at the end of the options asks the server again with a profile that allows only stereo AAC or MP3 and no bitstream, so Jellyfin converts the sound and keeps the picture; it carries on into the next episode, ends when playing ends, and choosing it again goes back. | 3 (after the device test fixes) | built, untested on device |
| W10 | Audio delay | Adjust audio against the picture in steps of 10 ms (-500 to +500 ms), with a live preview while watching. Remembered per device and audio output (soundbar, TV speakers), because soundbars often lag. Must also work when the sound goes unchanged to the soundbar; if that is technically impossible for a format, say so in the setting. | 4 | built, untested on device (the picture moves instead of the sound, so it also works for sound passed through unchanged) |
| W12 | Find subtitles | When a film has no subtitles in the wanted language, "Find subtitles" in the player searches through Jellyfin (remote subtitles, needs a provider plugin such as OpenSubtitles on the server) and downloads the chosen one. Hidden when the server has no provider. | 4 | built, untested on device |
| W13 | "What did they say?" | One key (or an entry in the options) goes back 10 s and shows subtitles just for that part, then goes back to what was set before (off, or another track). | 4 | built; did not turn off in the device test of 0.4.0-alpha.2, fixed, untested on device |
| W14 | Next and previous chapter | A key to jump to the next or previous chapter, when the film has chapters. | 4 | built, untested on device (also as icons in the player, for films) |
| W16 | Clear track lists | Audio tracks show language, codec and channels, for example "Deutsch · Dolby Digital 5.1 · Standard" or "English · DTS-HD MA 7.1 · Commentary", plus "→ converted to Dolby Digital" when the server converts it. Subtitles show language, type and format, for example "Deutsch · Erzwungen · SRT", "English · SDH · PGS", "external" for downloaded ones. The current choice is marked, and the same names appear in the details page. Check what milestone 2 already shows and fill the gaps. | 4 | built, untested on device |
| W17 | Season overview in the player | "Episodes" in the icon row of the player shows all episodes of the current season with progress, without leaving the player; another season can be picked. OK plays that episode. | 4 | built, untested on device (a panel from the right, owner 2026-12-23; a key can be set) |
| W18 | "Already watched" hint | Starting an episode that was already watched asks once: "Watch again" or "Continue with the next new episode". Not asked for films, and never again in the same session for that series. | 4 | built, untested on device |
| W19 | "Stop after this episode" in the player | A quick entry under "More" in the player; uses the sleep timer (W5). | 4 | built, untested on device |
| W20 | Credits card | During the credits a card shows cast, music if known, and what comes next. Does not cover the credits for people who want to watch them; Back hides it. | 4 | built, untested on device |
| W21 | After a film: what next | At the end of a film the next part of its film series is suggested, like the next episode for series. Without a film series, a Netflix-style suggestion: one film or series picked from "Because you watched" and the curated rows, with a short countdown that can be cancelled. Never autoplays more than one suggestion in a row without a key press. | 4 | built, untested on device (tested with and without a credits segment, in a Jellyfin collection and not in one; the suggestion comes in the last 20 s only, so scenes after the credits are not cut) |
| W22 | Low-power mode on its own | The app measures stutter (the frame values from Diagnostics). On a device that keeps missing the target it switches to "Reduce motion" and smaller images by itself and says so once, with a way back. | 4 | built, untested on device |

## Comfort and family

| # | Function | Details | Milestone | Status |
|---|---|---|---|---|
| C1 | Phone as remote | Same phone page as sign-in, no app needed: D-pad, seek, pause, audio, subtitles, keyboard. | 4 | built, untested on device |
| C2 | Continue on the TV | Jellyfin keeps positions across devices. In addition, "Continue on the TV" from the phone. | 7, with the phone layout (owner, 2026-12-30) | agreed |
| C3 | Skip the profile picker | Only when the device has exactly one profile without a PIN. Can be switched off. | 3 | built, untested on device (\"When the app starts\", on by default) |
| C4 | Kids' profile | Calmer interface with large tiles, Jellyfin parental ratings, no settings. Leaving needs an adult's PIN. | 4 | built, untested on device (an adult is any profile with a PIN that is not a kids' profile; also on the picker of C7, and to close the app with C8) |
| C5 | Requests through Seerr | When search finds nothing, offer "Request". The person is told when it arrives. Extended by S1 to S5 below. | 4 | built, untested on device (since milestone 5 through the plugin, or directly as before; the note is a button on the home screen, and S3) |
| C6 | Screen reader | Blind people can use Home and the category pages with TalkBack or Fire TV's VoiceView: every title is read with its facts, its row and its place. Asked for by the owner on 2026-12-24 (L17 in `docs/AUDIT.md`). | 4 | built, never tried with a real screen reader (Home, Films, Series, genres, My list, the menu on the left, pages with posters; player, Live TV, music and photos not looked at) |
| C7 | Back to your place | After Android closed Foyarr in the background, "Who's watching?" always comes first (with the PIN where the profile has one), whatever C3 says. The same profile returns to where that person was, another profile starts at its home. Decided by the owner on 2026-12-24 (L11 in `docs/AUDIT.md`). | 4 | built, untested on device (not after "Force stop" or a restart of the TV: there C3 decides) |
| C8 | Back twice closes the app | At the top of Home the first Back shows "Press Back again to close Foyarr", the second within about 2 seconds closes it. Everywhere else Back goes back step by step, and the player is left first. In a kids' profile closing needs an adult's PIN. Decided by the owner on 2026-12-25. | 4 | built, untested on device (before, Back opened the rail there; Left and Menu still do) |

### C5 extended: requests through Seerr (agreed 2026-12-24)

Jellyseerr is called Seerr now. S1 to S5 came with milestone 5 (phase D), on the TV; the phone comes
with its own later milestone. S6 came first, with 0.4.0-alpha.6, and also goes through the plugin now.

| # | Function | Details | Milestone | Status |
|---|---|---|---|---|
| S1 | "Your requests" row on Home | Each request with its status: "Waiting for approval", "Searching", "Downloading · 64 % · about 12 min left", "Preparing", "Ready", and a champagne progress bar. From Seerr's request status, its media status and the download status Seerr gets from Radarr and Sonarr. | 5 | built, untested on device (can be hidden and moved like every row of Home) |
| S2 | Not released yet | When nothing can be downloaded yet, the digital release date ("Out digitally on 12 March") instead of "Searching". | 5 | built, untested on device (without a digital date: on disc, in cinemas or on TV; TMDB often knows no digital date for films only just announced) |
| S3 | Notice when it arrives | "<title> is here now" with "Play", when the app opens or as a quiet notice during playback. | 5 | built, untested on device (asked every five minutes while the app is on the screen; "Play" is a button on Home, the notice during a film takes no focus) |
| S4 | Series by season | "Seasons 1 and 2 here, season 3 downloading (5 of 10 episodes)". | 5 | built, untested on device (on the series' page, with "Request seasons", and on the page of a title that is not here) |
| S5 | Discover through Seerr | Rows such as "Coming soon", "Trending but not here yet", "Popular on <service>", each title with "Request" on one press. Posters only through Seerr's image proxy. | 5 | built, untested on device ("Discover" on Home; a title opens on a page of its own with "Request" in focus, films also have it in the menu of a held OK, series ask which seasons) |
| S6 | Top 10 from real trends | With Seerr set up, the Top 10 is what the world watches this week (TMDB's trends through Seerr; no TMDB key in the app and no call to TMDB), matched with the library by TMDB's number: only titles the server has, in the order of the trends. A list of films on the Films page, of series on the Series page, a mixed one on Home. Fewer than 10 matches: as many as there are; fewer than 5, or no Seerr: the server's Top 10 (N2). The row's title says what it is based on. Asked at most once a day, posters from Jellyfin, TMDB's attribution under "About and licences". Decided by the owner on 2026-12-25. | 4 | built, untested on device and without a real Seerr (a fake one that answers like its source; kids' profiles keep N2 and never ask Seerr); with the plugin the TV asks for the finished list |

**Connection (owner decision, 2026-12-24)**

- **Preferred: a Jellyfin server plugin "Foyarr Companion"**, new and small, written from scratch,
  in its own public repository `BlackRelaxoo/foyarr-companion`, built there by a session of its own
  (owner, 2026-12-28). `docs/API.md` there is the contract. **Both sides are built** (2026-12-28) and
  were tried together in a real Jellyfin 12.4 with a fake Seerr, never on a real server.
  - It holds the Seerr address and API key on the server only.
  - It offers Foyarr exactly the endpoints C5 and S1 to S6 need, under Jellyfin's own
    authentication, and passes the Jellyfin user on to Seerr, so approvals and quotas count per
    person.
  - Foyarr then reaches Seerr through its normal Jellyfin connection, whatever proxy is in front of
    Jellyfin. No Seerr key and no second proxy sign-in is stored on devices.
  - Foyarr detects the plugin by itself and uses it first; it shows only what the plugin says it can do.
  - **S6 (owner, 2026-12-25):** the plugin keeps Seerr's trends for a day, matches them with the
    library itself and hands out Jellyfin's ids, so the TV no longer reads the TMDB number of every title.
- **Fallback without the plugin: the direct connection of C5**, extended so Seerr can sit behind a
  different proxy than Jellyfin (for example Jellyfin behind Cloudflare Access and Seerr behind
  Pangolin).
  - Seerr gets its own proxy settings: preferably a Pangolin access token (headers
    `P-Access-Token-Id` and `P-Access-Token`, entered once by an admin), otherwise its own phone
    sign-in.
  - The admin key then sits on that device. For devices outside the household the app recommends
    the plugin.
  - Built with both ways (2026-12-28), any two proxy headers, not only Pangolin's. S1 to S5 work the
    same; a saved connection stays unused while the plugin is there.
- **Radarr and Sonarr** are never contacted by the app or the plugin directly. Progress and time
  come only from Seerr.
- **Licence:** the plugin is GPL-3.0, Foyarr stays Apache-2.0 and contains no plugin code; it only
  talks to the plugin over HTTP. No code is copied from existing plugins such as Jellyfin Enhanced.
  Details in `docs/LICENSING.md`.

## For the owner as admin

| # | Function | Details | Milestone | Status |
|---|---|---|---|---|
| A1 | Who is watching | Who watches what right now, bandwidth, direct or transcoded. Only for Jellyfin admins. | 4 | built, untested on device |
| A2 | Update notice in the app | "A new version is available" with what is new, and install with one press (download the APK from the GitHub release, then hand it to the Android installer). Only release builds; test versions are offered to whoever runs one, and to others if switched on. Extended by the owner on 2026-12-25: a notice on start with what is new and "Update now" / "Later", "Update available" in the rail while there is one, "Check for updates" in the settings. Needs the public repository, so it was off until then. Fire TV and Android TV both need "install unknown apps" allowed for Foyarr; explain that once. | 4 | built and switched on since 0.4.0-alpha.8 (2026-12-27, the repository is public), untested on device, tested in the whole app against a fake GitHub. Debug builds stay off and say why. It only accepts an APK signed with the key of the installed app (owner, 2026-12-26); before, only Android itself checked that. Android's installer and reading the keys on a real device are untested |

## Decided against for now

Do not build these unless the owner brings them up again:

- Continue watching on the TV's own home screen (Android TV Play Next, Google TV, Fire TV). Google TV and Fire TV only show allowlisted partner apps, and the owner dropped it on 2026-12-20. This also removes the matching PARITY line for "Android TV home screen channels"; ask the owner before changing PARITY.
- Watching together **across homes**. SyncPlay for the household is built (milestone 5, owner, 2026-12-28; untested on device); invitations, chat and tuning for slow lines between homes stay out.
- "Tonight for us", profile colours, screen time limits, device list with remote sign-out, library locks per profile.
- Large text and contrast mode, subtitle language rules, volume levelling, Google Assistant.
- Statistics per profile, year in review, cinema intro.
- "Never boring" variation of row formats.
- Dialogue boost (W11) and picture adjustments per film (W15), dropped by the owner on 2026-12-21.

## Design

Decided by the owner on 2026-12-24, built, untested on device. Pictures: `docs/design/logo.png`,
`icon.png`, `icon-round.png`, `banner.png` (and `.svg`), drawn by `tools/logo/make-logo.py`.

| What | Rule |
|---|---|
| Colours | Background #000000, light #F4ECDF (logo only), accent #D6B98A ("champagne"). Tokens in `core:designsystem` (`FoyarrColors`), never literals in screens. No amber. |
| White and champagne | **White shows where the focus is. Champagne shows what is active, or how far along something is.** |
| Champagne is for | watched-progress bars; the "new" and unwatched badges; the bar beside the active item in the rail; the "rr" of the start screen; the thin line at the top edge while content loads; the watched part of the player's timeline; the countdown ring of the next episode; the check mark of the chosen track; settings that are on; filled PIN dots; the check after signing in with the phone; in music and Live TV the playing song, the position and the line for "now" |
| "Accent colour" | The setting stays (owner, 2026-12-24): it replaces the official app's themes. Champagne is the default; green, purple and blue to choose. |
| Never champagne | the focus frame (white, with every accent colour), placeholders of rows (grey), ratings, errors |
| Contrast | At least 4.5:1 on black and on dark posters; at least 3:1 for a progress bar on a white poster (the bar's track was darkened a little for that). `AccentTest` checks it. |
| Wordmark | "foyarr" in Albert Sans SemiBold, letter-spacing -0.03em, "foya" light and "rr" champagne. On the start screen, in the sign-in wizard and on the licences page. |
| Icon | "fr" from the wordmark on black, adaptive with a monochrome layer; pictures for Android 7. Banner: the wordmark on black. |
| Start | The wordmark on black from the key press (from Android 12 the system's own splash with the icon), only as long as the start takes. Straight into a profile, the rows of the last time show at once; only when there are none yet, the wordmark stays until the server has sent some. After one second the "rr" then fades and brightens slowly. "Reduce motion": it stays lit. |

Agreed by the owner on 2026-12-29 and 2026-12-30, for milestone 6:

| # | Function | Details | Milestone | Status |
|---|---|---|---|---|
| D1 | Title logos instead of text | Jellyfin's Logo image of a film or series on the large picture of Home, the details page, the pause screen, the screensaver and the credits card. The written title stays for screen readers, and comes back when there is no logo, when it does not load or cannot be read on the background. | 6 | built, untested on device (`0.6.0-alpha.2`) |
| D2 | Colour from the film | When the focus rests, a very dark gradient in the main colour of the title's picture behind the content. Never changes the accent or the contrast rules above. "Reduce motion": no crossfade. Low-power mode and kids' profiles: black. Setting "Colour from the film", on by default. | 6 | built, untested on device (`0.6.0-alpha.3`) |
| D3 | Foyarr's own profile pictures | About 24 avatars in Foyarr's style, a third of them funny, a few calm colour variants, and friendlier ones for kids. Drawn by a script in `tools/`, nothing copyrighted. Saved as the Jellyfin user image, or only on the device if the server does not allow it. | 6 | built, untested on device (`0.6.0-alpha.4`); pictures in `docs/design/avatars`, drawn by `tools/avatars/make-avatars.py` |

## Later milestones

Written down by the owner on 2026-12-30. **Not started, do not start.**

**Milestone 7: phone and tablet, Android only**

| Function | Details | Status |
|---|---|---|
| Layout | The same look as on the TV: black, champagne, Netflix-like rows. A bar at the bottom instead of the rail. | agreed |
| Downloads | For watching offline, also through Cloudflare Access, Pangolin and NetBird. "Watch downloads" of I3 comes with them. | agreed |
| Chromecast | Open question: a Chromecast cannot sign in to a proxy itself. | agreed, way open |
| "Continue on the TV" (C2) | From the phone to the TV, at the same position. | agreed |
| The phone as a remote inside the app | In addition to the web page of C1, which stays. | agreed |

**iPhone and iPad:** a milestone of its own after that.

## Still open

- **Design:** empty states with one action, optional click sounds. (Icon, banner, start screen, title logos and profile pictures are decided, see "Design" above.)
