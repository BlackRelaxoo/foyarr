# Progress

Last updated: 2026-12-30. Commit numbers and tags of versions up to 0.4.0-alpha.7 that are named in this file
belong to the private archive; the public repository starts with one commit.

## Current state

- **Milestone:** 6 (NetBird as a third proxy, then design polish; TV only), see
  `docs/milestones/06-netbird-and-design.md` and "Milestone 6" below. Binding lists:
  `docs/PARITY.md` and `docs/IDEAS.md`.
- **Milestones 1 to 5 are built but not finished:** they stay open until the owner confirms them on
  devices. Confirmed so far on the STRONG Leap-S3 4K with `0.3.0-alpha.3`: every sign-in path,
  server discovery, DTS converted to Dolby Digital by the server, "Remove server" and the settings
  gear; R2 on `0.3.0-alpha.1`. Everything else is **untested on device**.
- **Keep GitHub Actions runs few** (owner, 2026-12-24): the full check locally before every push, small
  commits batched into one push, and never "Benchmark" without asking the owner first.
- **`0.4.0-alpha.6` is released and tested** by the owner on a Fire TV Stick 4K, 1st generation (Fire
  OS 6, Android 7.1, API 25), on 2026-12-26, the first test on a Fire TV: "surprisingly smooth", one
  serious bug (no text field could be left) and a cosmetic note on the icon, see "Device test of
  0.4.0-alpha.6" below. The owner did not say which steps in `docs/TESTING.md` were done, so nothing is
  marked as confirmed.
- **`0.4.0-alpha.7` is released** (2026-12-27, the last version of the private repository): every text field
  can be left with Back and with the keyboard's own button, on Fire TV and Android TV. No device test
  reported yet.
- **`0.4.0-alpha.8` is released** (2026-12-27, the first public version, signed with the new key): no new
  functions, but updates inside the app are switched on (A2). No device test reported yet. Still open for the
  owner: AD1 to AD10, AC1 to AC13, first on the Fire TV, then what is left of AB1 to AB12, AA1 to AA6, Y4, Y5,
  Y13, Z1 to Z8 (screen reader), Y1 to Y13 and X1 to X13 in `docs/TESTING.md`. Not measured: the start since
  alpha.4 and M24 (recorded profile), both need "Benchmark", so ask first.
- **`0.5.0-alpha.4` is released** (2026-12-28, all of milestone 5; `0.5.0-alpha.1` to `0.5.0-alpha.3` were
  phases A to C and were not released). No device test reported yet: AH, AG, AE and AF in `docs/TESTING.md`.
- **Branches:** the cloud environment only allows pushes to its session's branch (now
  `claude/kind-lamport-lqiwjb`). The release workflow runs from `main`, so before the button is pressed `main`
  has to be moved forward to that branch (a fast-forward), with the owner's permission.
- **Owner instructions (2026-12-30):** milestone 6: NetBird sign-in, then title logos, colour from the film and
  profile pictures, phases A to D in order without asking; one push per finished phase after the full local
  check, a new `0.6.0-alpha.n` after each phase, then tell the owner when to press the release button. The main
  case of phase A is a tester's Jellyfin behind the NetBird Reverse Proxy with a sign-in in front. Phone and
  tablet (milestone 7) and iPhone and iPad are only written down. Do not start milestone 7.
- **Owner instructions (2026-12-28, second message):** the plugin "Foyarr Companion" is built in parallel by
  its own session in `BlackRelaxoo/foyarr-companion`; its contract is `docs/API.md` there. Never change that
  repository from here, read it only. Phase D starts only when that file exists; if it does not when the other
  phases are done, tell the owner and stop. Detect the plugin through its capabilities endpoint and use it
  first, the direct connection is the fallback; S1 to S6 on top, tested against a fake plugin that follows
  `docs/API.md` exactly.
- **Owner instructions (2026-12-28):** milestone 5 may start, TV only. Phone and tablet layouts, downloads,
  Chromecast and "Continue on the TV" (C2) move to a later milestone, nothing is dropped. Phases A to D in
  order without asking; one push per finished phase after the full local check; a new `0.5.0-alpha.n` after
  each phase, then tell the owner when to press the release button. Stop only where a phase needs a step from
  the owner. Do not start the phone and tablet milestone.
- **Owner instructions (2026-12-27):** the repository is public, steps 1 to 6 of `docs/PUBLISHING.md` are done.
  Step 7: switch on updates inside the app (A2), with its test, screenshots and docs; the version stays
  `0.4.0-alpha.8`. The signing secrets are set with the new key. One push to `main` after the full local
  check, then tell the owner to press the release button. Nothing else, no other features.
- **Owner instructions (2026-12-26, second message):** prepare publishing Foyarr as a fresh public
  repository, but publish nothing, create no repository and change no settings. The owner renames this
  repository to `foyarr-archive` (stays private) and creates a new, empty, public `BlackRelaxoo/foyarr`; the
  files go there as one commit without the old history. A **new** signing key: installed copies are
  uninstalled once, said so in the README and the first public release notes. Search everything for private
  data and fix it; check every link and that updates are only accepted with the key of the installed app;
  README for testers, `SECURITY.md`, a form for bug reports, licences complete, TMDB's attribution if its
  pages can be reached; `docs/PUBLISHING.md` for the owner. One push to `main` after the full local check,
  then say which steps are the owner's.
- **Owner instructions (2026-12-26):** device test of `0.4.0-alpha.6` on the Fire TV Stick 4K. Every text
  field must be leavable: Back closes the keyboard first, then goes back; the keyboard's Next/Done goes
  to the next field or button, in the search to the results. One shared text field, tests for Back and
  the keyboard's actions in every field, steps for Fire TV. The icon on Fire TV only if nothing changes
  on Android TV, otherwise a note. One push to `main` after the full local check, prepare the next
  alpha, tell the owner when to press the release button. Do not start milestone 5.
- **Owner instructions (2026-12-25):** device test of `0.4.0-alpha.5`. Fix the season selector, with a
  focus test on a series of 25 seasons. Top 10 from Seerr's trends (S6), with TMDB's attribution, and
  a note for the plugin. Back twice on Home closes the app; a kids' profile needs an adult's PIN. The
  version at the bottom of the open rail. Updates: notice on start, rail entry, check in the settings;
  switched off while the repository is private, tested against a fake release server. One push to
  `main` after the full local check, prepare the next alpha, tell the owner when to press the release
  button. Do not start milestone 5.
- **Owner instructions (2026-12-24, fifth message):** fix L2, L5, L7, L8, L10 and L13 in one push.
  L11 differently from the recommendation: after Android closed Foyarr in the background always the
  profile picker first (with the PIN where the profile has one); the same profile returns to where
  that person was, another one goes to its Home; a test for both cases. All other L items stay as
  recommended. Decisions in `docs/AUDIT.md`. Prepare the next alpha and tell the owner when to press
  the release button.
- **Owner instructions (2026-12-24, fourth message):** the setting "Accent colour" stays, it
  replaces the official app's themes, and champagne stays the default. Fix L17 with a test. One
  line and a recommendation for each of L1 to L16, fix nothing of it yet. The rules for GitHub
  Actions above; they are in `CLAUDE.md` as well.
- **Owner instructions (2026-12-24, third message):** docs only: requests through Seerr extended by
  S1 to S5 and the connection decision (plugin "Foyarr Companion" preferred) written to
  `docs/IDEAS.md`, planned for milestone 5; plugin licence checked in `docs/LICENSING.md`. Neither
  milestone 5 nor the plugin repository is started.
- **Owner instructions (2026-12-24, second message):** new logo and accent colour, design only, no
  other changes to behaviour or wording. Built after the hardening pass, released together with it.
  - Colours: background #000000, light #F4ECDF, accent #D6B98A ("champagne"), no amber anywhere;
    tokens in `core:designsystem`, no literals in screens.
  - Wordmark "foyarr" in Albert Sans SemiBold, letter-spacing -0.03em, "foya" light and "rr"
    champagne, as vector paths (the font is not shipped; OFL-1.1 goes into `docs/LICENSING.md`).
    Icon: "fr" from the same wordmark. Adaptive icon (foreground inside the 66 dp safe zone, black
    background, monochrome layer, round), legacy PNGs square and round for API 25, banner with the
    wordmark, also legible on Fire TV.
  - Start: wordmark on black only as long as the start takes; SplashScreen API with the "fr" icon.
    The wordmark wherever the app shows its name in large type (sign-in wizard, About).
  - Rule: white shows where the focus is; champagne shows what is active or how far something is.
    Used for: progress bars and the "New"/unwatched badge; the active item in the rail; "rr"
    brightening slowly on the start screen instead of a spinner, and a thin line at the top edge
    while content loads; the watched part of the player's timeline and the countdown ring of "Next
    episode"; the check mark of the chosen track; switches that are on, filled PIN dots, the check
    after phone sign-in. Not for the focus frame (white), placeholders (grey), ratings or errors.
    "Reduce motion" stops the brightening. Check the contrast on black and on dark posters.
  - Logo, icon and banner as images in `docs/design`; `docs/IDEAS.md`, screenshots and
    `docs/TESTING.md` (round icon, banner on Fire TV, start screen) updated.
  - Prepare the next 0.4.0 alpha, tell the owner when to press the release button. Do not start
    milestone 5.
- **Owner instructions (2026-12-24):** hardening pass before Foyarr goes to friends and family and
  the repository becomes public. No new features, no changes to design, wording or behaviour the
  user can see. Step 1: review security, stability and performance, every finding in
  `docs/AUDIT.md`. Step 2: fix high and medium findings, one topic per commit, with tests; leave
  low ones for the owner; record start time and scrolling before and after, and say what was
  measured on an emulator. Check the release APK's label and icons (the box's installer shows the
  generic icon and the class name after installing) and note it as a quirk if the APK is right.
  Prepare `0.4.0-alpha.4`, tell the owner when to press the release button. Do not start
  milestone 5.
- **Owner instructions (2026-12-23):** device test of `0.4.0-alpha.2` on the STRONG Leap-S3 4K. Fix
  the trickplay pictures (with a test on a real set) and "What did they say?" (back to what was set
  before). Replace the player's menus on Up and Down by a row of labelled icons under the timeline
  and panels from the right. Check the credits card and the suggestion after a film with and
  without a credits segment, in a film series and not in one. Prepare `0.4.0-alpha.3` and tell the
  owner when to press the release button. Do not start milestone 5.
- **Owner instructions (2026-12-22):** device test of `0.4.0-alpha.1` on the STRONG Leap-S3 4K:
  two findings, "everything else works". Fix that pages do not scroll fully back to their top, and
  that Back does not return to the entry it came from, in every nested menu and list, with focus
  tests. Books and audiobooks are left out. Prepare `0.4.0-alpha.2` and tell the owner when to
  press the release button. Do not start milestone 5.
- **Owner instructions (2026-12-21, fifth message):** milestone 4 may start; work through phases A
  to F without waiting, push and update this file after every phase, prepare `0.4.0-alpha.1` at the
  end and report. Decisions needed on the way are taken and written down under "Milestone 4
  decisions". Never start the release workflow.
- **Owner instructions (2026-12-21, fourth message):** "No" in the sound check means the device
  profile tells the server the codec is not supported, so Jellyfin converts only the sound (Dolby
  Digital if the soundbar takes it, else stereo AAC) and the picture stays direct; "TV decodes"
  only with a real decoder (MediaCodecList), and then never passthrough. Check the device profile
  and Media3's audio sink. A settings icon next to the profile picture, the Menu key opens
  settings on the home screen. "Remove server" (profile menu, Settings → Server) with a
  confirmation, deleting everything of that server; "Reset app" in Diagnostics; mark the PARITY
  line "remove account or server". Prepare `0.3.0-alpha.3`. Do not start milestone 4.
- **Owner instructions (2026-12-21, third message):** put the sound check and "No sound?" into
  `0.3.0-alpha.2`: move the commits from the session branch onto `main`, update the changelog and
  the release notes (with S1 to S4), wait for green CI, tell the owner to press the release
  button, then delete the branch so only `main` is left.
- **Owner instructions (2026-12-21, second message):** Apache-2.0 confirmed: add `LICENSE` and the
  licence notes; APKs go to people outside the household only after the repository is public,
  which will be a fresh repository without the old history. Prepare `0.3.0-alpha.2` with the
  device test fixes and tell the owner when to press the release button. Then build the sound
  check (W8) and "No sound?" (W9), stop and report. Do not start milestone 4.
- **Owner instructions (2026-12-21):** fix the device test notes of `0.3.0-alpha.1` first, most
  serious first, then stop and report; do not start milestone 4. Decisions: FFmpeg audio left out
  for good (the server converts audio); propose Apache-2.0 and check every dependency, no
  `LICENSE` file until confirmed; design, accent colour instead of themes, clock off, invitations
  not single use and mood rows from 6 titles accepted; the owner's first name never appears in
  the repository (rule in `CLAUDE.md`); new: sound check and "No sound?" in the player.
- **Owner instructions (2026-12-20, milestone 3):** start milestone 3; update `CLAUDE.md` and this
  file to point to it; work through phases A to E without waiting. The retest of the milestone 2
  fixes is still open; if results arrive, fix them first. Versions `0.3.0-alpha.n`; at the end
  prepare `0.3.0-alpha.1` and ask the owner to press the release button.
- **Owner instructions (2026-12-20):** fix the device test findings first, most serious first,
  then stop and report. No new features.
- **Owner instructions (2026-12-19):** the signing secrets are set, so `v*` tags are allowed.
  The first signed release is `v0.2.0-alpha.1` (milestone 1 and milestone 2 so far), prepared in
  commit `e1d4f00`; `0.1.0-alpha.1` was never published. The cloud session may not push tags
  (the git proxy answers 403), so the owner pushes the tag on `e1d4f00`.
- **Owner instructions (2026-12-19):** "Owner's priorities" added to `CLAUDE.md` for every
  milestone; lists of milestones, phases and decisions are kept here.
- **Owner instructions (2026-12-16, milestone 2):** start milestone 2 now; no device test results
  yet, signing secrets not set. Work through phases A to D without waiting, then stop and report.
  **No `v*` tags**, keep everything marked "untested on device", do not mark milestone 1 as
  finished. No function of the official app may get lost, proxy sign-in must keep working
  everywhere, and the app has to feel great to use.
- **Owner instructions (2026-12-16, milestone 1):** no TV tests possible for now, signing secrets
  not set. **No `v*` tags** until the owner says the secrets are in; then publish the current
  state as `v0.1.0-alpha.1`. Replace device tests as far as possible. Keep the Cloudflare and
  generic proxy code isolated behind `ProxyLogin`.

## Milestones

| Milestone | Brief | State |
|---|---|---|
| 1: foundation (sign-in, proxy, profiles, play a film) | `docs/milestones/01-foundation.md` | built, not confirmed on devices |
| 2: home, details, series, lists, search, complete player | `docs/milestones/02-home-and-player.md` | built; device test done, fixes waiting for the retest |
| 3: connecting, curation, watching comfort, settings | `docs/milestones/03-comfort-and-curation.md` | built; partly confirmed, open until the owner confirms |
| 4: navigation rail, player extras, family and admin, Live TV, music, photos | `docs/milestones/04-navigation-player-family.md` | built, not confirmed on devices |
| 5: remote control, the TV's search, SyncPlay, Seerr through a plugin (TV only) | `docs/milestones/05-tv-companion-syncplay.md` | built, not confirmed on devices |
| 6: NetBird sign-in, title logos, colour from the film, profile pictures (TV only) | `docs/milestones/06-netbird-and-design.md` | built, not confirmed on devices |
| 7: phone and tablet, Android only, with downloads, Chromecast, "Continue on the TV" (C2), the phone as a remote | none yet; `docs/PARITY.md` and `docs/IDEAS.md` | not started, do not start |
| later: iPhone and iPad | none yet; `docs/IDEAS.md` | not started, do not start |

## Milestone 6

| Phase | Content | State |
|---|---|---|
| Brief | `docs/milestones/06-netbird-and-design.md`, PARITY, IDEAS | written |
| A | NetBird as a third proxy: SSO, password, PIN, header | built, untested on device and with a real NetBird; tried with NetBird's own sign-in page in Chromium; in `0.6.0-alpha.1` |
| B | Title logos instead of text | built, untested on device; in `0.6.0-alpha.2` |
| C | Colour from the film | built, untested on device, speed not measured; in `0.6.0-alpha.3` |
| D | Foyarr's own profile pictures | built, untested on device; storing them tried with a real Jellyfin 12.4; in `0.6.0-alpha.4` |

### Phase A: NetBird (2026-12-30)

- **Recognised** (`core:network` `NetBirdPages`): the redirect to an identity provider whose way back is
  `/api/reverse-proxy/callback`, and pages whose files are under `/__netbird__/`. Plain `401 Unauthorized` and `429`
  are told apart from Jellyfin's own answers by type, `nosniff` and text. A plain `403 Forbidden` counts only when
  the server itself is asked, never for a single path.
- **Sign-in** (`core:auth` `NetBirdLogin`): password, PIN (one field on the phone, six on the page), the way to
  the other methods, SSO pressed by itself when it is the only one. Pages of identity providers go the general way,
  now also with fields inside components (Authentik), waiting pages, and a QR code or a number that has to be
  seen: then the page itself shows on the TV (setting up an authenticator, Microsoft's number).
- **24 hours:** NetBird ends every sign-in after a day and nobody can change that, so "Sign in once more" says so
  and offers "Advanced". The typed address is no longer lost on the way there.
- **Header:** preset "NetBird" with the suggested name `X-Foyarr-Token`. `Authorization` is refused with the
  reason (Jellyfin needs it; NetBird takes away the header it checks). For Seerr's direct connection
  `Authorization` works, `X-Api-Key` is refused for the same reason.
- **NetBird-Only access:** names under `netbird.cloud` and `netbird.selfhosted` and addresses in 100.64.0.0/10 get
  a message of their own when they cannot be reached; the README names NetBird's app for Android TV.
- **Google** refuses sign-ins inside apps, also behind NetBird. If it is the only way, Foyarr says so.
- **Tests:** `NetBirdSignInTest` (23 cases, each without scripts or in Chromium with the app's own login scripts),
  `NetBirdNetworkTest` (8: API, images, video, HLS, SyncPlay, WebSocket; session, header, expiry), and NetBird
  added to the tests of remote control, the plugin, Seerr's direct connection, the phone page and the TV
  screens. The 23 cases also passed once against NetBird's **own** built page (v0.84, not in this repository). The
  checks for Cloudflare Access and Pangolin are unchanged.
- **Untested:** a real NetBird, real identity providers, the WebView of a TV with these pages, NetBird's app for
  Android TV. Known gap, as with the other proxies: if the admin lets `/System/Info/Public` through without a sign-in,
  the first check sees no proxy.
- **Found on the way:** a title put next while a film was still loading could disappear for a moment; fixed.

### Phase B: title logos (2026-12-30)

- **One component** (`common/TitleArt.kt`) for Home, details, pause screen, screensaver, credits card and the card for
  the next film: the logo, or the written title when there is none, it does not load or cannot be read. The title is
  its description for screen readers. A slow server: after 0.7 s the written title stands there until the logo comes.
- **Size:** the transparent edge is cut off, then every logo gets about the same area within a largest width and
  height, so that a long line and a tall emblem look equally large.
- **Readable:** checked once per logo against the dark ground every title stands on (at least 3:1, the rule for large
  letters, for enough of the logo and of its width). Black logos, made for paper, fail and are written instead. A soft
  dark shadow is painted behind each logo for bright places in a picture; the pixels right beside the letters keep
  4.5:1 on white in the middle and 3:1 for 95 in 100. All of it off the main thread, kept in the picture memory.
- **Episodes** show the logo of their series; the pause screen writes the episode below it. The card for the next
  episode keeps the episode's own name.
- **Tests:** `TitleArtTest` (6: which logos are readable, sizes, the shadow's contrast, and the five places with wide,
  tall, unreadable, missing and broken logos). **Untested:** real logos of a real library, and the look on a TV.

### Phase C: colour from the film (2026-12-30)

- **`common/FilmColour.kt`:** one layer over the picture and its dark gradients, behind all content, from 30 % of the
  height down. Because it is laid over them, a place is never brighter than before or than the tint itself. The tint's
  brightest channel is 38 of 255, on which even muted text keeps more than 4.5:1.
- **The colour** is the hue that covers most of the picture (strong colours count more, a small bright dot does not
  win); hardly any colour means black. Worked out off the main thread from a picture of 48 pixels read from the disk
  after the large one has loaded, so it costs no request; kept per picture. The neighbours' colours are ready
  before the focus gets there.
- **Where:** Home, category pages, "My list", Discover, details, titles from Seerr and the A to Z lists. Not in
  settings, search, music, Live TV and the player.
- **Black:** kids' profiles, low-power mode (W22, "Smaller pictures"), the setting switched off. "Reduce motion": the
  colour changes at once. While changing, only this one layer is drawn again.
- **Tests:** `FilmColourTest` (9: contrast of 648 tints with all text and accent colours, main colour, crossfade,
  "Reduce motion", no picture asked for twice, black where it has to be). **Untested:** the look on a real screen
  (steps in the gradient on cheap panels) and the **speed on the STRONG box**, which needs the benchmark; ask first.

### Phase D: profile pictures (2026-12-30)

- **32 drawings** from plain shapes in light, champagne and the ground colour: 16 quiet, 8 with a wink (pig with a cigar,
  cat with sunglasses, sloth with the remote, raccoon with popcorn, owl in a bathrobe, dog in 3D glasses, duck with a
  swim ring, hedgehog with headphones), 8 for kids, some of them funny too. Grounds: black, night blue, forest green,
  plum, earth brown. `tools/avatars/make-avatars.py` draws them and writes `AvatarPaths.kt` and `docs/design/avatars`.
- **Choosing** (`AvatarScreen`): first the picture, then the colour, and only that saves, so one wrong press never
  replaces a photo in Jellyfin. If there is one, the screen says that it will be replaced. Offered right after adding
  a profile that has no picture ("Not now" skips it), later in the profile's options.
- **Stored in Jellyfin** as a PNG of 512 pixels (`POST /UserImage`, as Base64). Not allowed, or no answer: only on this
  TV, with a message. When the profile signs in again and Jellyfin has another picture by then, that one counts.
- **Kids:** their own ones and the quiet ones without the coffee, never one with a wink. A profile that becomes a kids'
  profile with a funny picture gets the bear, in Jellyfin too.
- **Tests:** `AvatarTest` (9, the whole way through the app), `ProfilePictureTest` (3, also behind Cloudflare Access,
  Pangolin and NetBird). Once by hand against a **real Jellyfin 12.4** in a container: stored, delivered to other
  clients, refused with 403 for a user who may not. **Untested:** a TV, and how other Jellyfin apps show them.

- **Found by CI on the way:** "Request" on a series, pressed before Seerr had said what the person may, offered single
  seasons even if only the whole series is allowed. The press now waits for the answer (`RequestsOnTvTest`).

**Milestone 6 is built.** Next: the owner's and the tester's device tests (NB, LO, FC and AV in `docs/TESTING.md`). Do
not start milestone 7.

## Milestone 5

| Phase | Content | State |
|---|---|---|
| Brief | `docs/milestones/05-tv-companion-syncplay.md`, PARITY, IDEAS | written |
| A | Remote control from the dashboard and other Jellyfin apps, "Send message"; the app's first WebSocket | built, untested on device; tried with a real Jellyfin 12.4; in `0.5.0-alpha.1` |
| B | The TV's own search: "Who's watching?" first, then the title | built, untested on device; in `0.5.0-alpha.2` |
| C | SyncPlay for the household | built, untested on device; tried with a real Jellyfin 12.4 and its web client; in `0.5.0-alpha.3` |
| D | Seerr through the plugin "Foyarr Companion", S1 to S6 | built, untested on device and with a real Seerr; in `0.5.0-alpha.4`. The plugin is built by its own session in `BlackRelaxoo/foyarr-companion` and only read from here |

### Phase A: remote control (2026-12-28)

**The brief said "through the existing WebSocket", but Foyarr had none** (`docs/AUDIT.md`), so this phase
built it, on the one HTTP client.

- **Connection** (`core:network` `ServerSocket`, `core:data` `ServerConnection`): token in the header, never in
  the address; the proxy's cookies and service headers as for every other request; a redirect to another host
  gets nothing. Sign of life as often as the server wants. After a break it comes back after 1 s, doubling to
  60 s, at once when the server is back or after "Sign in once more". A proxy that passes no WebSocket on never
  causes a sign-in: an ordinary request decides whether the proxy's session has expired.
- **When:** while the app is on the screen or music plays, for the profile that is in. Not on "Who's watching?".
- **Reported:** only what works. No volume commands on a TV whose volume apps cannot change; no music for a
  kids' profile.
- **Decided on the way:** "next" in a film without anything queued goes to the next chapter, like the button. A
  film does not join music and the other way round; with nothing playing, "play next" starts. "Show a title" is
  ignored during playback. Every command counts as somebody being there ("Still watching?"). A message is only
  shown on the screen, never kept for later, and never written to the log.
- **Tests:** `ServerSocketTest` (8), `RemoteCommandTest` (5), `ServerConnectionTest` (8), `RemoteControlTest` (13,
  the whole app with the real player and a real WebSocket), and additions to `PlaybackExtrasSessionTest` and
  `MusicTest`. Steps for the owner: AE1 to AE12 in `docs/TESTING.md`.
- **Untested:** the dashboard's own page (a real server was tried, see phase D), a real Cloudflare Access and
  Pangolin with a WebSocket, a TV's real volume,
  how long the connection lives when a TV sleeps.

### Phase B: the TV's own search (2026-12-28)

- A title or a search text from the TV's search always leads to "Who's watching?" first, also with one profile,
  with every setting of "When the app starts" and from inside the app. The picker says what waits ("Then:
  Perihel"). The chosen profile gets the title, with its home below it.
- **Decided on the way:** the name on the picker is asked for the profile the TV's search spoke for, so nobody
  else's titles show. A film that plays ends, its place is kept. In a kids' profile the picker comes without a
  PIN, the others stay behind an adult's. Pressing Home or Back on the picker forgets the title. During a sign-in
  it waits until that is done. "Not available" is only said when the server says so; without an answer the page
  offers "Try again" as ever.
- **Tests:** `SystemSearchTest` (11) and `SystemSearchOnTvTest` (7, the whole app). Steps for the owner: AF1 to
  AF6 in `docs/TESTING.md`.
- **Untested:** a TV whose search asks apps. On Google TV and Fire TV there is no such way; AF1 to AF6 use adb.

### Phase C: watching together (2026-12-28)

- **Protocol** (`core:data` `together`): the same requests and WebSocket messages as Jellyfin's own apps, read
  from the server's source (12.4) for its behaviour; no code was taken from it or from its web client (both GPL).
- **The group** (`core:player` `WatchTogether`): membership, queue, commands, the server's clock (the quickest of
  the last eight answers counts). Back into the same group by itself after a break. No Android and no screen in it.
- **In step** (`InStep`): starts at the moment the server names; differences up to a second are made up by playing
  2 to 5 % faster or slower, larger ones with one jump. Where the speed cannot change (sound sent to the soundbar
  unchanged) it jumps instead, at most every 30 s. The others only wait when this TV stands still for 2 s.
- **Decided on the way:**
  - The entry is in the rail: the menu named in the brief does not exist. Nothing of it in a kids' profile.
  - The server says nothing at all when somebody in the group may not see a title. Foyarr waits 2.5 s for its
    answer and then says "Not everyone in the group can watch this title." With a list it first tries the title
    alone.
  - Back asks only when somebody else is there. The server counts people, not devices: the same user on two TVs
    is one name, so Foyarr counts who comes and goes as well.
  - An episode started in a group brings the following ones with it, unless "Next episode" is off.
  - A title this TV cannot play (or music) holds nobody up; it joins in again with the next one.
  - After the proxy's sign-in it returns to what the group watches by then, not to the old film.
- **Found and fixed on the way:** after "Sign in once more" during a film, also alone, the film began where it had
  been opened, not where it was. The player now names its place before its screen is gone (Live TV: the channel).
- **Tests:** `GroupMessageTest` (4), `InStepTest` (12), `WatchTogetherTest` (14: two TVs and a guest that acts like an
  official app, over real requests and WebSockets), `TogetherTest` (15, the whole app with the real player). The
  fake server (`FakeSyncPlay`) follows the rules read from the server; whether they were read correctly only a real
  one shows. Steps for the owner: AG1 to AG15 in `docs/TESTING.md`.
- **Untested:** the official apps for phones and TVs in the group, how well two real TVs stay together, how a real
  decoder takes the small changes of speed, a proxy with a WebSocket. A real server and the official web client were
  tried on the same day, see phase D.

### Phase D: Seerr through the plugin (2026-12-28)

- **One source, two ways** (`core:data` `seerr`): `CompanionSeerr` speaks the plugin's contract
  (`docs/API.md` there, version 1), `DirectSeerr` works the same out of Seerr's own answers. The app looks for the
  plugin once per profile and visit and uses it first; only a clear "not there" from the server leads to the
  direct way, never a missing answer or a proxy in between.
- **S1 to S5** (`app` `requests`): "Your requests", the page of a title that is not here, "Discover", the seasons
  on a series' page, the notice (`SeerrWatch`). C5 (search) and S6 (trends) use the same source.
- **Proxy headers per host** (`core:network`): Seerr's own two headers go to Seerr's host only, the Jellyfin
  server's never there, and nothing of either follows a redirect.
- **What the questions at the start came to:** Seerr's API gives every state, but "Searching", "Preparing" and
  the episodes that are here are worked out (by the plugin, or by `SeerrRules` without it). Posters come through
  the plugin, or from Seerr's own image proxy. Somebody Seerr does not know reads "Seerr does not know you yet".
- **Decided on the way:**
  - A title that is not here opens on a page with "Request" in focus: one press more than "on one press", but
    nobody requests by accident. A held OK requests a film directly.
  - The first check after setting up tells no old news. A declined request is told once, on Home only, with the
    day Foyarr first saw it, because Seerr names none.
  - The row "Your requests" never pushes away the row that has the focus; it then waits for the next visit.
  - Requests are always the normal version; one made elsewhere in 4K says so ("4K · …").
  - Seerr behind a proxy of its own can also be opened with the phone, like Jellyfin (an addition to the brief,
    which named service tokens first).
- **Found and fixed on the way:** checking Seerr's address sent it Jellyfin's `Authorization` header (the name of
  the device, no token). It gets none now. And the TV asked for its way back into a group before the server knew the
  new connection, so the answer could be lost for 12 s; it waits for the server's first word now.
- **Tests:** `CompanionSeerrTest`, `DirectSeerrTest`, `SeerrWatchTest`, `DiscoverFeedTest`, `RequestTextsTest`
  (every wording in both languages), `RequestsOnTvTest` (16, the whole app with a fake plugin that follows the
  contract), `SeerrScreensTest`, `TrendsScreensTest`, and in `SignInEndToEndTest` Seerr behind another proxy.
- **Tried with the real thing (2026-12-28, by hand, not part of CI):** Foyarr's data and group code against a real
  Jellyfin 12.4 in a container.
  - *The plugin* `0.1.0-alpha.1`, installed from its package, with its own fake Seerr behind it: capabilities,
    search, titles, seasons, own requests (also 4K), limits, refusals, rows, trends, pictures, Seerr away. An
    arrival is told exactly once; it can come up to 30 s late, because the plugin keeps requests that long.
  - *Remote control (phase A):* the server lists the TV as controllable with every command, and each one sent
    through its interface arrived. A message without a header comes as "Message from Server".
  - *Watching together (phase C):* two TVs 0 to 9 ms apart, pause, jump, next episode, a title one of them may not
    see, stop for everybody. **And with Jellyfin's own web client in the group:** joining, pausing and jumping in
    both directions, about 80 ms apart all the time.
  - The players there were stand-ins without a picture; the app itself was not on a screen.
- Steps for the owner: AH1 to AH16 in `docs/TESTING.md`.
- **Untested:** the plugin on the owner's server, a real Seerr with real TMDB data and real downloads, a real
  Cloudflare Access or Pangolin in front of Seerr, how the notice looks over a real film.

## Milestone 4

| Phase | Content | State |
|---|---|---|
| A | Navigation rail | built, untested on device |
| B | Player extras (W10, W12, W13, W14, W16 to W21) | built, untested on device |
| C | Family and comfort (C1, C4, C5, N5, N11, W7, W22) | built, untested on device |
| D | For the owner as admin (A1, A2) | built, untested on device; A2 is switched on since `0.4.0-alpha.8` |
| E | Live TV | built, untested on device and without a real tuner |
| F | Music and photos | built, untested on device |
| End | Prepare `0.4.0-alpha.1`, report | released and tested on the STRONG Leap-S3 4K |
| Fixes | Device test of `0.4.0-alpha.1`: scrolling to the top, Back to the entry | released as `0.4.0-alpha.2` |
| Fixes 2 | Device test of `0.4.0-alpha.2`: trickplay, "What did they say?", player controls, after a film | built, untested on device; released in `0.4.0-alpha.3` |
| Hardening, design | `docs/AUDIT.md`; new logo and accent colour | built, untested on device; released in `0.4.0-alpha.3` |
| Fixes 3 | Device test of `0.4.0-alpha.5`: season tabs, trends, closing the app, version, updates | built, untested on device; released in `0.4.0-alpha.6` |
| Fixes 4 | Device test of `0.4.0-alpha.6` on a Fire TV: text fields and the keyboard | built, untested on device; released in `0.4.0-alpha.7` |
| Going public | Fresh public repository, new key, updates inside the app | the repository is public; `0.4.0-alpha.8` is ready for the release button, untested on device |

### Going public (2026-12-27)

1. [x] Everything searched for private data: all files, every picture by eye and by text recognition, all QR
       codes, the hidden data of pictures and clips. No server or email address, token, cookie, key or password
       was found; a few personal details were replaced by neutral ones
2. [x] All links and addresses use `BlackRelaxoo/foyarr`, spelled like that: GitHub Pages distinguishes capital
       letters, so the invitation link has to match the repository's name exactly
3. [x] Updates: the app compares package name and signing keys itself (`SameKey.kt`, `SameKeyTest`;
       `SameKeyOnTvTest` for the emulator, not run)
4. [x] README for testers, `SECURITY.md`, bug form, `NOTICE`. Licences compared with a release build: Java's
       library for older Androids was missing (`docs/LICENSING.md`), now in the app's list too
5. [x] `docs/PUBLISHING.md`. Rehearsed on a computer: the one-commit copy between local repositories, in Bash
       and PowerShell, and the commands for the new key up to a signed APK, with a throwaway key. Not
       rehearsed: anything on GitHub itself, and Windows
6. [ ] TMDB: compared with its FAQ (place, size, wording, proportions; the logo was 1 % too narrow, fixed).
       **Left for the owner:** its page with the official logos lets no programs in, so compare the logo there
       once by eye (`docs/PUBLISHING.md`, "Later")
7. [x] Found by CI on the way: the address for external players could take one more connection in the moment
       it is closed, which also made `LocalStreamServerTest` fail now and then. Such a connection gets nothing
       now, and the test covers it 300 times
8. [x] Updates switched on (A2, step 7 in `docs/PUBLISHING.md`): `REPOSITORY_IS_PUBLIC` is `true`. The list of
       releases answers and is empty, there is no release yet. Debug builds stay off, and the settings give
       that as the reason (`UpdatesOnTvTest`). **Never tried:** a real release on GitHub, and Android's
       installer on a device; AD5 to AD10 in `docs/TESTING.md`

### Device test of 0.4.0-alpha.6 (2026-12-26, Fire TV Stick 4K 1st generation, Fire OS 6)

1. [x] **No text field could be left; only Home led out.** On Fire TV's keyboard Back does not close it
       but means "previous field", and arrives in the app as the keyboard action "Previous" (Amazon's
       article on EditText; the same trap is known from Flutter, issue 52170). Foyarr's text field sent
       **every** action to one function: "Previous" and "Next" did nothing, and "Done" did the field's
       job without closing the keyboard, which covers the screen. Now (`TextField.kt`, `TvKeyboard.kt`):
       - "Previous" closes the keyboard and the focus stays. Back is also taken before any keyboard sees
         it, so it does not depend on what a keyboard makes of it, and never twice in a row, so it can
         not become a trap of its own.
       - "Next", "Done", "Go" and "Search" close the keyboard, do the field's job and go on to the next
         field or button. In the search the focus goes to the first result as soon as it is there.
       - The proxy's sign-in page on the TV is a web page with fields of its own (`RemoteWebView`): Back
         closes the keyboard there, too.
       - `LeaveTextFieldTest` tries every text field with three keyboards (Android TV's, Fire TV's, and
         one that keeps Back to itself) on Android 7.1 and 15; `SearchFieldTest`, `TextFieldsTest`. With
         the old field every Fire TV case fails, and with Android TV's keyboard those of the button. One
         test makes sure that no other kind of text field gets into the app.
       - **Never tried with Amazon's real keyboard:** the tests use an imitation (`TvKeyboard`).
2. [x] **Icon on Fire TV:** nothing changed, noted under "Known quirks of devices" in `docs/TESTING.md`.

Decisions taken on the way:

- "Done" still signs in, saves or connects at once, as before, and the focus is then on the button. So
  nobody has to press OK a second time, and after a mistake the message and the button are in sight.
- Nothing found in the search: the focus stays in the field, with the keyboard closed. Whoever moves on
  while the search still runs is not pulled back to the results.
- Back on the phone (C1) closes the TV's keyboard first, too.

### Device test of 0.4.0-alpha.5 (2026-12-25, STRONG Leap-S3 4K)

1. [x] **The season selector ended at about season 10.** The tabs were a row without scrolling: the
       later ones had no width, the focus frame jumped to the corner, and "Resume" could not be
       reached any more. They scroll now, and Up and Down have fixed goals. `SeasonSelectorTest` (25
       seasons) fails without the fix.
2. [x] **Top 10 from trends (S6).** `TrendsSource` asks Seerr once a day per profile and list and
       matches by TMDB's number (`TrendsTest`, `TrendsScreensTest`, `SeerrTest`). Attribution under
       "About and licences", details in `docs/LICENSING.md`. **Never tried with a real Seerr.**
3. [x] **Back twice closes the app (C8).** `LeaveAppTest`, `KidsProfileTest`. Found on the way: Back
       did not leave the player while a title was still loading; fixed (`PlayerScreenTest`).
4. [x] **Version in the open rail** (`RailTest`).
5. [x] **Updates (A2):** notice, rail entry, settings (`UpdatesOnTvTest` runs the whole app against
       `FakeReleases`, `UpdatesTest`). Switched on with `0.4.0-alpha.8`, see "Going public".
6. [x] **Found on the way:** a Live TV test failed now and then. The cause was in the app: the guide
       showed its parts as they came, and with only the later one there it looked complete. They show in
       their order now (`LiveTvScreensTest`).

Decisions taken on the way:

- Trends are the week's, not the day's: the row changes less, and older Seerr versions that refuse
  the choice are asked without it.
- The stored list shows at once while a new one loads, so the row never makes Home wait; a new day's
  list is there on the next visit.
- Kids' profiles keep the server's Top 10: trends are chosen by the whole world, not for children.
- A child closing the app needs the PIN too, and the app opens in the kids' profile again. Without an
  adult's PIN on the TV there is nothing to ask for, so it closes.
- The notice about an update waits until no key was pressed for a second, so nobody presses "Update
  now" by accident. "Later" rests for a day, and only for that version; the rail's entry stays.
- Whoever runs a test version is offered test versions unless they switch that off; otherwise nobody
  with an alpha would hear of the next one. Before, it was off for everyone.
- "Update available" in the rail replaces the button on Home.

### Logo, accent colour and hardening (owner, 2026-12-24) — untested on device

1. [x] Hardening: review and fixes, see `docs/AUDIT.md` for every finding, commit and number.
2. [x] Logo: `tools/logo/make-logo.py` draws wordmark, adaptive icon, round and square pictures and
       banner; `LogoTest` checks the safe zone, the black background and the start window.
3. [x] Accent colour, start screen and loading line; `AccentTest` checks contrast, the white focus
       frame, "Reduce motion" and a start on a slow server. Rules in `docs/IDEAS.md`, "Design".
4. [x] Released in `0.4.0-alpha.3`; Y1 to Y13 in `docs/TESTING.md`.
5. [x] Numbers before and after (`docs/AUDIT.md`, emulator only). They showed that the new start
   screen delayed the posters by about a second and that M23 did not help; both corrected in
   `0.4.0-alpha.4`.
6. [ ] Measure the start of `0.4.0-alpha.4` and the recorded profile (M24): "Benchmark" by hand,
   only after asking the owner (budget).
7. [x] L17: screen readers can read Home and the category pages. In `0.4.0-alpha.5`. **Never
   tried with a real TalkBack or VoiceView**; Z1 to Z8 in `docs/TESTING.md`.
8. [x] The owner's decisions on L1 to L16 (`docs/AUDIT.md`): six fixed, L11 as the owner wants it,
   the others stay. In `0.4.0-alpha.5`; AA1 to AA6 in `docs/TESTING.md`.

Decisions taken on the way:

- White and gold are gone from "Accent colour" (gold was the amber one, white is the focus now).
- The player's timeline no longer takes its colour from the film's picture (milestone 2 brief): the
  owner's new rule names the timeline.
- The start screen stays only when the app opens straight into a profile and has nothing stored to
  show. "Who's watching?" is there at once. Left and Menu work while it shows.
- The app has no page called "About"; the licences page comes closest, so the wordmark is there.
  (Since 0.4.0-alpha.6 it is called "About and licences".)
- The track of a progress bar is a little darker (66 % instead of 55 % black), so champagne keeps a
  contrast of 3:1 on a white poster too.
- Screen reader (L17): on a TV, TalkBack takes the arrow keys itself and goes to the nearest thing it
  can see. So with a screen reader on, the next row shows a little more of its tiles (rows 185 dp
  apart instead of 200; kids' profiles 253 instead of 268) and there is always a title visible to the
  left and right. Without a screen reader nothing looks different.
- A title is read with what a person sees of it, then the row and its place: "Perihel, 1 hr 3 min left,
  Continue watching, 1 of 9". The large title above the rows is skipped, it would say the same twice.

- After Android closed the app (L11): "always" is taken literally, so the picker also shows with a
  single profile and with "the last profile" set. Where nobody was in, it is the picker alone.
- A child must not get out through that picker: everybody else is still behind an adult's PIN (C4).
- After "Force stop", a restart of the TV or leaving with Back, Android keeps nothing; there "When
  the app starts" decides as before.
- Actions in workflows are named by commit (L13). To update one: take the commit its new version
  stands for (`git ls-remote --tags https://github.com/<owner>/<action>`) and change the version in
  the comment as well.

Seen once: `FocusReturnTest` ("settings - lists inside lists") failed on 2026-12-24 with "performMeasureAndLayout
called during measure layout", an error inside Compose's own layout code. It passed in every other run
of that day, on the code before and after L17. The cause is not known; if CI is red with it, read this
first.

### Device test of 0.4.0-alpha.2 (2026-12-23, STRONG Leap-S3 4K)

1. [x] **Trickplay pictures repeated after about five.** Two causes: the preview kept its first
       sheet when the next one was due, and Jellyfin 12's "Import tiles" writes the number of sheets
       where the number of pictures belongs. `TrickplayRealSetTest` compares 15 positions with
       stills of a real film from the demo server; the grid arithmetic itself was right.
2. [x] **"What did they say?" did not turn off.** Within one playback this could not be reproduced
       with a real ExoPlayer; what could: the temporary track was reported to Jellyfin as the
       person's choice, so it came back at the next start. Now only a real choice is reported and
       remembered, and the track from before returns (also with forced subtitles).
3. [x] **New player controls**, see "Decisions" below. `PlayerControlsTest` covers keys and focus.
4. [x] **Credits card and suggestion.** `AfterFilmOnPlayerTest` plays the end of a film for all
       four cases. Found: skipping credits that run to the end started the suggestion at once, and
       films without cast data had no card. Both fixed.

Decisions taken on the way:

- Previous and next are chapters in films; films without chapters do not have them.
- Subtitle style and timing sit in "Audio & subtitles", the sleep timer in "More": the owner's list
  did not name them, and no function may get lost.
- The playback info left the Up key; it is under "More" and on the Info key.
- The Menu key opens "More". In Live TV it opens the same panel with the way to "Audio & subtitles",
  because Up and Down change the channel there.
- The controls stay 8 s instead of 4 s while an icon has the focus.

### Device test of 0.4.0-alpha.1 (2026-12-22, STRONG Leap-S3 4K)

The owner reports that everything else works. Milestone 4 stays open until the owner confirms it
as a whole.

1. [x] **Pages did not scroll fully back to their top.** Android TV moves the focused item to 30 %
       of the height, which cuts off a tall title above the top buttons. `Modifier.pageTop` now
       scrolls a page to its very top while its top row has the focus. No test had seen this
       because none ran as a TV; `PageTopTest` does, and fails without the fix for every page
       except Live TV, whose buttons are close to the top anyway.
2. [x] **Back landed at the top of the list.** Sub-pages replaced the list, which then started
       anew. `FocusMemory` remembers the focused item, `FocusOverlay` does so under menus, and the
       app keeps scroll position and focus of every screen Back can lead to (`screenKey` in
       `AppViewModel`). A screen opened anew starts at its top. `FocusReturnTest` walks through
       settings, sound check, licences, profile options, servers, library, details, search, Live
       TV and music with the arrows and Back.
3. [x] Books and audiobooks marked in `docs/PARITY.md` as left out.
4. Not changed: cancelling the PIN for "Remove server" still leads to the profile picker, because
   the app is signed out of the profile at that point.

### Phase A: navigation rail — untested on device

Steps NA1 to NA8 in `docs/TESTING.md`.

1. [x] The rail (`app/.../rail/`): collapsed inside the left margin, slides open in 250 ms, short
       fade with "Reduce motion", labels, dimmed page, focus on the current section, white focus
2. [x] Top menu and profile panel removed; the title block, its buttons and the backdrop use the top
3. [x] Focus: `RailTest` runs the whole app against the fake Jellyfin server (rail from the rows,
       season tabs, search field, settings and lists; Back and Right return to the same tile;
       Menu key; hidden in the player; with and without "Reduce motion"); the older focus tests
       are adapted
4. [x] New screenshots of the main screens (70, 71 and the refreshed older ones)

### Phase B: player extras — untested on device

Steps PB1 to PB12 in `docs/TESTING.md`.

1. [x] W10 audio delay (`AudioDelaySink`), per TV and audio output, live in the options
2. [x] W12 "Find subtitles", W13 "What did they say?", W14 chapter keys, W16 clear track names
       (player and details page), W17 season overview, W19 "Stop after this episode"
3. [x] W18 "already seen" question, W20 credits card, W21 suggestion after a film
4. [x] Tests: session, rules and library against the fake server, `PlayerExtrasScreensTest` with
       screenshots 70 to 76; the audio delay with a real clip in `PlaybackOnTvTest` (emulator
       workflow)

### Phase C: family and comfort — untested on device

Steps PC1 to PC14 in `docs/TESTING.md`.

1. [x] C1 phone as remote (`app/.../remote/`): the sign-in's phone page and encryption with arrows,
       playback keys, seek bar and typing; one phone, "Phone connected" on the TV, ends when the app
       leaves the screen (`PhoneRemoteTest`, `PhonePageBrowserTest` in Chromium and WebKit)
2. [x] C4 kids' profile: one gate in `AppViewModel.go` lets through only what is allowed inside, so
       a new screen is closed to children until someone allows it (`KidsProfileTest`)
3. [x] C5 requests through Jellyseerr (`core/data/.../seerr/`), also behind the proxy: `SeerrTest`
       against a fake Jellyseerr behind the fake proxy, `SilentSignInTest`, `SeerrScreensTest`
4. [x] N5 silent trailers (`SilentTrailer.kt`; plays in the emulator workflow), N11 "Coming soon"
       (`ComfortTest`)
5. [x] W7 automatic quality away from home (`QualityGuard`: simulated connections in
       `QualityGuardTest`, the player session in `AdaptAwayTest`; **not** tried on a real slow
       connection), W22 low-power mode

### Phase D: for the owner as admin — untested on device

Steps PD1 and PD2 in `docs/TESTING.md`.

1. [x] A1 who is watching: Settings → Server, for Jellyfin admins, refreshed every 5 s
       (`AdminTest` with sessions as Jellyfin 12 writes them)
2. [x] A2 update notice (`app/.../update/`, `core/data/.../update/`): built and tested in the whole
       app against a fake GitHub (`FakeReleases`), switched on since `0.4.0-alpha.8` (`REPOSITORY_IS_PUBLIC` in
       `AppUpdates.kt`). The hand-over to Android's installer has never run on a device

**The change to the public repository (A2):** the steps are in `docs/PUBLISHING.md`. The releases are signed
with a new key (owner, 2026-12-26), so everyone uninstalls once and installs `0.4.0-alpha.8` by hand; from
then on the app finds the next version itself.

### Phase E: Live TV — untested on device

Steps PE1 to PE12 in `docs/TESTING.md`. The demo server has no channels, so everything ran against
`FakeLiveTv` (`testing/fake-proxy`), which answers as Jellyfin 12's source does. **No real tuner,
broadcast or recording was ever seen.**

1. [x] Data (`core/data/.../livetv/`): channels, guide, on now, coming up, recordings, timers,
       series timers, favourites (`LiveTvTest`, behind the fake proxy, with an expired session)
2. [x] Streams (`PlaybackSession` with `live`): the tuner is given back on every way out, also when
       a channel was still being opened (`LivePlaybackTest`, with a server that has one tuner)
3. [x] Page, guide, recordings, channel player (`app/.../livetv/`), home section "On now", setting
       "Direct stream" (`LiveTvScreensTest`, screenshots 93 to 102)
4. [x] Fixed on the way: during a film the TV's own screensaver could start, because nothing told
       Android to stay awake (`KeepAwakeTest`)

### Phase F: music and photos — untested on device

Steps PF1 to PF16 in `docs/TESTING.md`. Ran against `FakeMusic` and `FakeJellyfin.addPhotos`
(`testing/fake-proxy`), which answer as Jellyfin 12's source does.

1. [x] Data (`core/data/.../music/`): the page's rows, artists, album artists, albums, songs,
       playlists, genres, instant mix, lyrics, search, favourites (`MusicTest`, behind the fake
       proxy, with an expired session)
2. [x] One queue for the whole app (`core/player/.../music/`): shuffle that gives the order back,
       repeat, play next, move, remove, reports per song, a second try over the server for files
       the TV cannot play, broken files skipped, waiting for the proxy sign-in (`MusicPlayerTest`)
3. [x] Media session and foreground service (`MusicService`), for playing on after Home and for
       the TV's own controls; `MusicInBackgroundTest`, passed on the Android TV
       emulator (2026-12-22): on after Home, steered over the session, on again after the sign-in
4. [x] Screens (`app/.../music/`), search rows, rail entries (`MusicScreensTest`, screenshots 103
       to 117)
5. [x] Photos: albums, slideshow with duration, order and favourites (`app/.../photos/`,
       `PhotoScreensTest`, screenshots 118 to 121)
6. [x] Books and audiobooks checked, not built (below)
7. [x] Music against the public demo server, a real Jellyfin (`DemoMusicTest`, only with
       `FOYARR_DEMO=1`): lists, details, lyrics, instant mix, search, the file and the converted
       stream. It has no photos, so those ran only against the fake server

**Background playback, what the platforms say.** Fire OS and Android both let audio go on after
Home when it runs in a foreground service with an active media session and proper audio focus;
Foyarr does that. While it plays, the service stays; paused, the system may end it. Nothing was
found about the STRONG box in particular; only a device can show whether its system ends apps
earlier (PF7, PF8).

**Books and audiobooks in the official Android TV app** (its source, December 2026): book
libraries are on its list of unsupported types and are hidden, and nothing in its navigation,
search or playback handles books or audiobooks. So no function of the official app is missing in
Foyarr. **Decided by the owner (2026-12-22):** both are left out.

### Milestone 4 decisions and deviations

| Decision | Why |
|---|---|
| Work goes to `main`, although the cloud session names another branch | `CLAUDE.md` and the brief ask for `main` |
| The rail does not take the Compose focus: while open it handles the keys itself | The focus stays exactly where it was, so closing cannot lose it |
| Left opens the rail only on a fresh press; holding Left stops at the first item | Otherwise scrolling back through a row always ends in the rail |
| The Menu key opens the rail on Settings everywhere in a profile; a title's menu opens by holding OK | The brief gives the key to the rail; one key, one meaning |
| OK on the current section goes back to its top | Like Google TV; doing nothing would look broken |
| Pages opened from a section (details, people) keep that section marked | It says where Back leads |
| On the home screen Back at the top asks for a second Back, which closes the app; the profile picker is reached by the profile picture | Owner, 2026-12-25; before, Back opened the rail there |
| Diagnostics moved from the profile panel to Settings → App | The panel is gone; the function must stay |
| Arrow keys cannot leave an open menu or dialog | Otherwise Left in a menu would open the rail behind it |
| Audio delay moves the picture, not the sound: the app shifts the clock the picture follows | Media3 cannot delay Dolby or DTS sent unchanged to a soundbar; the clock works for every format |
| Down in the player stays "options", with "Episodes" as its first line for series | The owner confirmed Down as options in the milestone 2 test (R1); the season overview is Down, OK, or its own key |
| "Find subtitles" shows only when the server has a subtitle provider and the user may manage subtitles | Jellyfin refuses it otherwise |
| Chapter keys are the remote's next and previous track keys by default; without chapters they go to the next title and to the start | That is what the keys mean elsewhere |
| "What did they say?" and the season overview have no key by default, both are in the options | Few remotes have a spare key; guessing one would take it from someone |
| After a film the suggestion counts down only in the last 20 s, also with automatic credit skipping | Scenes after the credits must not be cut |
| Only one suggestion starts on its own; the next one needs a key press in between | The brief |
| The credits card follows the credits segment, else the last 30 s | Jellyfin knows no other sign of the credits |
| The question "Already seen" is not asked when the series has nothing new, or when a start position was chosen | There would be nothing to choose |
| The phone remote starts in Settings → App, and the phone may stay idle for 6 hours | The brief names no place; a phone in the pocket during a film must not lose its connection |
| An adult is any profile with a PIN that is not a kids' profile | Jellyfin does not know who is an adult. Without such a PIN a kids' profile cannot be switched on; if the last one disappears later, leaving is free, so nobody is locked in |
| Switching a kids' profile on needs its own PIN or the PIN of a Jellyfin admin's profile; no age limit in Jellyfin is explained and needs a second OK; without an answer from the server it stays off | The brief; Jellyfin's parental rating is what really filters the titles |
| Closing and opening the app returns into the kids' profile | Otherwise a restart would be the way out |
| In a kids' profile also missing: My media, online trailers, external player, "Find subtitles", playlists, requests | They lead out of the calm interface or change something on the server |
| Jellyseerr requests carry the API key plus the person's Jellyseerr user, so quotas and approvals count for them; someone unknown to Jellyseerr is told so | With the key alone every request would come from the Jellyseerr admin and be approved at once |
| Posters of requested titles come only from Jellyseerr's own image proxy, else the title is written on the tile | Loading them from TMDB would tell an outside service what people here search for |
| Jellyseerr behind the same proxy: the app signs it in quietly with the browser session of the TV's sign-in; if the proxy asks for a code, it says so in the settings | It is a second host with its own cookie |
| "It arrived" is checked on every visit of the home screen and shown as a button there | No background service, and nothing pops up during a film |
| Silent trailers use only trailers stored on the server that this TV plays without conversion | Web trailers would need YouTube's player; converting for a background would keep the server busy |
| "Weak" for silent trailers: Android's low-memory flag, "Reduce motion", smaller pictures, or more than 5 % slow frames last time | The brief says never on weak devices, without a measure |
| "Coming soon" is a button on the Series page | It only appears when there is something, so it cannot be a rail entry |
| Automatic quality measures how fast the buffer fills, not Media3's bandwidth estimate | Media3 only updates its estimate when a file ends, and a film is one long file |
| A change of quality loads the stream again and takes a moment; it goes up again once, after two quiet minutes | Jellyfin sends one quality at a time; up and down all the time would be worse than a lower picture |
| Low-power mode replaces the question "Turn on Reduce motion?" from milestone 2; who answered it before is not switched | The brief: by itself, says so once, with a way back |
| "Who is watching" is a line in Settings → Server, not a rail entry | The brief wants crowded places kept small; only admins need it |
| The app asks GitHub once a day at most, without any account, and only release builds do | Nothing about the household leaves the TV except the app's version and the TV model in the request |
| Live TV is not in kids' profiles | Channels and programmes carry no age rating the server could filter by |
| Whether the server has Live TV is asked on visits of the home screen and remembered per profile | The rail must not jump at every start; no answer changes nothing |
| While flipping, the card changes at once and the picture follows 0.6 s after the last press; the old tuner is given back first | Every channel in between would occupy a tuner, and many homes have only one or two |
| Up is the next channel, Down the one before; the options open with OK (twice) or Right | Down is "options" for films, but on a channel Up and Down mean channels on every remote |
| Leaving the app stops the channel | Nobody watches, and someone else may need the tuner |
| No pause position is kept for channels; "Back to live" after a pause | A broadcast has no position to return to |
| A channel that fails is tried again three times by itself, and once converted by the server when the TV cannot decode it | Broadcasts have short breaks |
| The guide starts at the current half hour and does not go back | Jellyfin offers no catch-up; what is over cannot be watched |
| Music and photos are not in kids' profiles | Songs and photos carry no age rating the server could filter by |
| Music and Photos appear in the rail once the server has them; "home videos and photos" counts only with at least one photo in it | Jellyfin has one type for both |
| Files the TV reads are played as they are, whole albums queued without gaps; others are converted to AAC 320 kbit/s only when their turn comes | No conversion for songs nobody reaches |
| The media session names song, artist and cover but not the server's address | Other apps on the TV can read the session |
| Music stops with the profile and pauses for films and channels; it goes on during a slideshow | Two sounds at once help nobody; photos with music do |
| The queue is not kept when the app is closed completely | The brief does not ask; an old queue appearing days later surprises more than it helps |
| The rail stays on "Now playing" | Looking for the next album is what people do while music plays |
| Lyrics show by themselves when the server has them, a button switches to the queue, remembered per profile | The brief: "lyrics if the server has them" |
| "Random" is no order of the complete lists | It would change with every page that loads; "Shuffle all" does it |
| Videos in a photo album are left out of the slideshow | They have their own player; they open from the album as before |
| `REQUEST_INSTALL_PACKAGES` is in the manifest already | The switch then is one line of code; Android still asks the person before anything is installed |

## Milestone 3

### Phase A: releases without a computer, and housekeeping

1. [x] Release by button (`workflow_dispatch`), tag created by the workflow only after a
       successful build; a re-run on the same commit may continue; `docs/SIGNING.md`. The check
       step was run locally with a stand-in for `gh` (new tag, released tag, re-run, tag on another
       commit, API error, wrong branch, hand-pushed tag right and wrong) and `actionlint` passes.
       The button itself can only be tried by the owner
2. [x] PARITY: TV home screen channels struck (owner, 2026-12-20). System-wide search is possible
       for a sideloaded app only on classic Android TV launchers (search provider); Google TV and
       Fire TV search only partner catalogues. Built in phase C

### Phase B: connecting and accounts

All untested on device; steps B1 to B11 in `docs/TESTING.md`.

1. [x] Find servers on the local network (I2): Jellyfin's UDP discovery on port 7359 (checked
       against `AutoDiscoveryHost.cs`), to every interface's broadcast address. Up to two found
       servers above the QR code; the address entry explains Docker's port 7359/udp
       (`ServerDiscoveryTest` with real UDP sockets, `ConnectingScreensTest`)
2. [x] Several servers: add, rename, move, remove in "Servers and profiles" (hold OK on "+");
       profiles grouped under their server's name. Each server keeps its own proxy cookies and
       custom headers; the Jellyfin token only goes to the server in use; old single-server data
       is moved over on the first start (`ServerRepositoryTest`, `SeveralServersTest`,
       `SeveralServersAppTest`)
3. [x] Sort accounts (as added, last used first, A to Z); start with "Who's watching?", always
       ask, or the last profile
4. [x] Skip the profile picker (C3): only with exactly one profile without a PIN; the default
5. [x] Server status (I3): any answer means online, a connection failure or 502/503/504 means
       offline after a 10 s grace; the bar at the bottom names the server and when it was last
       online, retries every 15 s and reloads the screen when the server is back. Wake-on-LAN for
       Jellyfin admins (`isAdministrator` from `GET /Users/Me`): MAC typed once, stored encrypted,
       magic packet to UDP port 9 (`ServerReachabilityTest`, `WakeOnLanTest`)
6. [x] Invitation link (I1): admins get "Invite someone" (QR code and link, valid 7 days by
       default); the page `site/invite/` explains the install; new devices offer "I have an
       invitation" and take the link from the phone page or the remote. The link holds only
       address, server name, proxy type and last day, after `#` so the page's host never sees it
       (`InvitationTest`, `SignInEndToEndTest`: expired, last day, proxy changed since)

### Phase C: curation and browsing

All untested on device; steps C1 to C15 in `docs/TESTING.md`. Endpoints checked against the
Jellyfin source: `/UserItems/{id}/Rating`, `/Shows/NextUp` (`nextUpDateCutoff`,
`enableRewatching`), `/System/ActivityLog/Entries`, `/Playlists` and `/Playlists/{id}/Items`,
`/Playlists/{id}/Users/{userId}`, `DELETE /Items/{id}`, `RemoteTrailers` and `CanDelete`.

1. [x] More curated rows (N1), Top 10 (N2), Surprise me (N3), thumbs (N4) (`CuratedRowsTest`,
       `HomeFeedTest`, `CurationScreensTest`, screenshots 40–44)
2. [x] Episode preview (N6), timeline (N7), automatic collections (N8), person pages (N9), new
       episodes (N10) (screenshots 41, 42, 45, 46)
3. [x] Choose and order home sections, Next up cutoff and rewatching, season premieres
       (screenshots 47)
4. [x] Image type, size and grid direction per library; watched and missing episode options
       (`PhaseCScreensTest`, screenshots 48)
5. [x] Playlists, delete items, online trailers (`PlaylistsAndDeleteTest` against the fake
       server, `PlaylistsAndDeleteScreensTest`, screenshots 49–51)
6. [x] The TV's own search (classic Android TV only) (`SystemSearchTest`; the launcher side can
       only be tried on a TV)

### Phase D: watching comfort

1. [x] Pause screen (W1), screensaver (W2) with age limit (`ComfortScreensTest`, screenshots
       52–53)
2. [x] Preload the next episode (W4), sleep timer (W5), intro skipping without a plugin (W6)
       (`PlayerRulesTest`, `NextPreloadTest`, screenshots 54–55)
3. [x] Cinema mode (`TracksAndExtrasTest` against the fake server, screenshot 56)
4. [x] Advanced playback page (scaling, start delay, buffer, audio output, night mode,
       passthrough, HDR and Dolby Vision overrides, codec levels, software codecs)
       (`AdvancedPlaybackTest`, screenshots 57). FFmpeg audio waits for the owner, see decisions
5. [x] External player through the proxy (`LocalStreamServerTest` through the fake Cloudflare
       proxy; the other app itself could not be tried, no emulator here)

### Phase E: app settings and housekeeping

1. [x] Themes (accent, backdrop dimming), clock, backdrop options, remote button mapping
       (`AppSettingsScreensTest`, `CurationScreensTest`, screenshots 58–60)
2. [x] Crash reports to the own server, report playback capabilities, clear image cache, licences
       (`ReportsTest` through the fake Cloudflare proxy, `PlaybackReportTest`,
       `AppSettingsScreensTest`, screenshots 61–62)
3. [x] Prepare `0.3.0-alpha.1` (released by the owner; device test 2026-12-21 above)

### Device test of 0.3.0-alpha.1 (owner, 2026-12-21, STRONG Leap-S3 4K)

Worked: sign-in, profile pictures, "Last: …, 1 h 0 min left" on the picker, holding OK on a
profile (retest R2). Found and fixed, most serious first — fixed in code and tests, **untested on
device**:

1. [x] **Home screen empty after signing in.** The log shows every library request failing with
       `NetworkOnMainThreadException`. The Jellyfin SDK waits for the answer off the caller's
       thread but then reads the body on it, and the home rows are started from the screen's main
       thread; Android stops that read. On the JVM nothing stops it, so the tests passed. Every
       SDK client now switches to the IO dispatcher itself (`OffMainApiClient`), so no caller can
       get it wrong. `OffMainThreadTest` calls the library from a stand-in main thread whose
       sockets and body reads are refused; it fails without the fix, through the fake Cloudflare
       proxy and against the demo server (`FOYARR_DEMO=1`). Also: a failing row never empties the
       page; when nothing could be loaded the page says so and "Try again" takes the focus
       (`HomeFeedTest`, `HomeScreenTest`, screenshot 63)
2. [x] **A found server could not be added.** Jellyfin's discovery answer names the published
       address as entered, often without a port (checked in Jellyfin's `ApplicationHost`), so
       Foyarr tried port 80 (`connection refused` in the log). Each answer now has candidates:
       its own address, that host on 8096 when it named no port, and the sender's IP on 8096
       (Docker in bridge mode names an internal address). The first where `/System/Info/Public`
       answers with the same server id is offered, shown with its address, and used; a server
       with none is not offered (`ServerDiscoveryTest`, `ConnectingScreensTest`)
3. [x] **First-start screen clearer** (proposal, screenshots `01-setup-*`, `20-setup-found-*`):
       the QR code keeps its place from design 01 whatever else shows; found servers moved from
       above the QR code to the left column under the steps, with their address and the focus on
       the first; the remote, invitation and advanced buttons follow; "Advanced options" became
       "Advanced" so no button is cut off any more
4. [x] **The installer offered only "Done".** The main activity is now a `LAUNCHER` as well as a
       `LEANBACK_LAUNCHER`, in one intent filter, so installers and file managers offer "Open"
       and TV home screens still list the app once (merged manifest checked: only `MainActivity`
       has either category; `LauncherTest`)

Retest of the milestone 2 fixes without a device: R1 (Back in the player and its options), R3
(sign-in with the remote when adding a profile) and R4 (end time) are covered by tests that pass
(`PlayerScreenTest`, `PhaseDScreensTest`, `ProfileSignInTest`, `ProfileScreensTest`); they still
need the TV. R2 is confirmed by the owner. R5 (speed through Cloudflare) can only be measured on
the box, and only now that the home screen loads.

### Sound check and "No sound?" (IDEAS W8, W9, owner, 2026-12-21) — untested on device

- [x] **"No sound?"** at the end of the player's options. `PlaybackSession.setSoundFromServer`
      asks the server again at the current position with `DeviceCapabilities.soundFromServer()`:
      direct play only for stereo AAC or MP3 (an audio channel condition of 2), no bitstream,
      AAC or MP3 when transcoding, so Jellyfin converts the sound and keeps the picture. It
      carries on into the next episode (also the one fetched ahead) and ends when playing ends;
      choosing the line again goes back (`DeviceProfilesTest`, `PhaseDScreensTest`, screenshot
      `20-player-no-sound-de`). Not checked against a real Jellyfin: the fake server does not
      decide audio
- [x] **Sound check** in Advanced playback, offered when the TV reports any bitstream format.
      Our own 6-second test tone (front left, centre, front right, rear right, rear left, then
      the subwoofer) in DD, DD+, DTS and TrueHD, 1.4 MB in all, made by
      `tools/soundcheck/make-sounds.sh` with FFmpeg's encoders (checked here: each file decodes
      and walks the channels in order). `AndroidSoundCheck` plays it with an audio sink that
      takes only that format and no audio decoder, so the TV cannot make it audible itself.
      "Yes" or "No" sets passthrough for the format and moves to the next; a format that cannot
      be sent at all is switched to decoding without asking (`SoundCheckScreensTest`,
      screenshots 64). **No Atmos tone:** there is no free Atmos encoder; the screen explains
      that Atmos travels inside DD+ or TrueHD. Nothing has been played on a receiver yet

### Fixes from the device test of 0.3.0-alpha.2 (owner, 2026-12-21) — untested on device

- [x] **"No" means "Server converts"** (`fd3eeb7`). Cause of the silent DTS film: Media3 1.11's
      `DefaultAudioSink.Builder(context)` ignores `setAudioCapabilities`, so passthrough off,
      stereo and night mode never restricted the bitstream. `BitstreamFilterSink` now reports
      blocked encoded formats as unsupported, so the renderer decodes or the server converts.
      `AdvancedPlayback.serverConverts` leaves a format out of the device profile; Jellyfin then
      converts only the sound (Dolby Digital if the receiver takes it, else stereo AAC) and
      copies the picture. "TV decodes" only with a MediaCodecList decoder. The fake Jellyfin now
      decides audio like Jellyfin (`PlaybackTest`, `AdvancedPlaybackTest`, `SoundCheckScreensTest`)
- [x] **Settings gear** left of the profile picture; the Menu key opens Settings on the home
      screen, the title menu stays on holding OK (`e4d8c15`, `HomeScreenTest`, screenshot 65)
- [x] **Remove server** in the profile menu, Settings → Server (every profile) and Diagnostics
      (it was only in "Servers and profiles"), with a confirmation and the PIN of each locked
      profile; also clears the sign-in page's cookies (never cleared before), all cached images
      and preloaded episodes. **Reset app** in Diagnostics: sign-outs (6 s at most), then
      `ActivityManager.clearApplicationUserData()`, which closes the app
      (`SeveralServersAppTest`, `ProfileScreensTest`, `RemoveServerTest`, screenshots 66 to 68)
- [x] `0.3.0-alpha.3` prepared: changelog, `docs/releases/v0.3.0-alpha.3.md`, U1 to U8 in
      `docs/TESTING.md`

### Milestone 3 decisions and deviations

| Decision | Why |
|---|---|
| The release button creates the tag only after the signed APK passed every check | A failed job leaves no tag, so the button can simply be pressed again |
| System-wide search through Android's search provider, without an allowlist | Works on classic Android TV launchers; Google TV and Fire TV only search partner catalogues, nothing a sideloaded app can join |
| Invitations are not single use (accepted by the owner, 2026-12-21) | Single use needs a place that remembers which invitation was used. Jellyfin offers none that fits: display preferences need a signed-in user, branding is public and meant for something else. Built: expiry inside the link (1, 7, 30 days or none), which is a convenience, not a lock, because the link holds nothing secret anyway |
| Top 10 is server-wide only for admins | Only admins may read Jellyfin's activity log (`/System/ActivityLog/Entries`); other profiles get "Top 10 on this TV" from the profiles on this TV |
| "Popular with you all" and "Top 10 on this TV" leave out profiles with a PIN | A PIN says "private"; what they watch and like must not show on other profiles' home screens |
| Moods come only from genres and tags that exist (rows from 6 titles accepted by the owner, 2026-12-21) | Rows without enough titles (fewer than 6) are left out, as the brief asks. Award winners need tags like "Oscar"; classics are old films that are still well rated, or tagged so; original language has no field in Jellyfin's lists, so production countries stand in ("Made in South Korea") |
| Thumbs use Jellyfin's like rating (`/UserItems/{id}/Rating`) | Stored on the server, so every device knows it; "Not for me" also takes the title out of the curated rows |
| Surprise me opens the title's details page instead of playing | One more OK to start, but a wrong pick costs nothing; the details page shows what it is |
| Home sections apply to the home screen only; the curated rows are one section | The brief asks for that; Films and Series pages keep their own order. Sections after the curated rows show once those have loaded |
| FFmpeg audio is left out for good (owner, 2026-12-21) | The only ready-made decoder for Media3, Jellyfin's `media3-ffmpeg-decoder`, is GPL-3.0 and would make the whole app GPL; everything must be 100 % legal. The server converts audio the device cannot play. A sound check and "No sound?" in the player (IDEAS W8, W9) cover a soundbar that cannot play what the device reports |
| Cinema mode is on by default | Same as the official app; without an intro plugin on the server nothing changes. A resumed film never shows intros |
| Learned intros are only offered, never skipped by themselves | A guess from one skip can be wrong; "Skip intro" costs one OK. A server plugin always wins |
| Preloading keeps the first 32 MB of the next episode, direct files only | Enough for a quick start without filling a small box's storage (96 MB cache, one episode). Transcodes are only prepared, never started early, so the server does no work for an episode you may not watch |
| Night mode is Foyarr's own compressor | Android's own dynamics processing needs API 28; ours works from Android 7.1, needs PCM and therefore turns passthrough off |
| The external player gets a local address that only lives while it plays | Another app has no proxy session; the address forwards only the stream folder of that one playback and only to the device itself. If Android closes Foyarr while the other app plays, the stream stops |
| Instead of the official themes: accent colour and darkening (accepted by the owner, 2026-12-21) | The official app offers Dark, Emerald and Muted purple, which recolour whole screens. Foyarr's design is black with a white frame; recolouring the surfaces would break it. Offered instead: the accent (focus frame, progress bars, the player's bar) in white, gold, green, purple or blue, and the background picture sharp, soft or off with three levels of darkening. White stays the default |
| The clock is off by default (accepted by the owner, 2026-12-21) | The official app shows it always; Foyarr's screens were designed without it, and the player already says when the film ends. One line in the settings turns it on |
| A soft background is a small picture scaled up, blurred on Android 12 and later | Real blur needs Android 12. Below that the 160-pixel picture is only softened, which also saves loading the large one |
| Remote buttons open the audio or subtitle choice | As in the official app: the media audio track and captions keys by default, any other free key can be assigned. Arrows, OK, Back, Home, Menu, Info, play, pause and the volume keys cannot be taken |
| Documents go to `/ClientLog/Document` | Present in every Jellyfin since 10.8 and in the newest source (marked as replaced by `POST /System/Logs` there, which older servers lack). The SDK's `logFile` would send the text as JSON; Foyarr sends plain text through the one client. 403 means the server does not take client logs |
| Crash reports are sent at the next start, never while crashing | A crashing app cannot rely on the network. The report is redacted when written (log redaction plus all web and IP addresses); switched off, waiting reports are deleted unread; at most five are kept |
| Licences are read from the libraries' POMs at build time | A hand-written list would go stale. The build fails if a library names no licence, so a new dependency is noticed. Texts are bundled for every licence that occurs (Apache 2.0, LGPL 3.0 with the GPL 3.0 it builds on, MIT and the Bouncy Castle licence with their copyright lines, OFL for the font, the Unlicense for TweetNaCl.js) |
| Next up keeps series for 365 days by default | Same as Jellyfin web; "no limit" is one press away |
| Only playlists the profile may change are offered | Jellyfin answers 403 when adding to someone else's playlist; Foyarr asks `/Playlists/{id}/Users/{self}` first (404 means not shared) |
| Delete only on the details page | Holding OK on a tile is quick and easy to hit by mistake; deleting removes files for everybody |
| The TV's own search speaks for the last profile used, never one with a PIN, and can be switched off | The launcher asks without a profile; a PIN profile's titles must not show up there. Only the launcher and the system's search may ask (GLOBAL_SEARCH permission). Pictures pass through Foyarr, so the proxy sign-in covers them |
| The setup code is the server address itself | Any shorter code would need a lookup service. The TV and the phone page take the whole link, the part after `#`, or the plain address |
| The invitation page is a static page in the repository (`site/invite/`), published by a Pages workflow | GitHub Pages for a private repository needs a paid plan, so the workflow is skipped while the repository is private. In the public repository: step 6 in `docs/PUBLISHING.md`. Until then the QR code leads to a page that does not load, but the TV accepts the link anyway |
| No Downloader code yet | Codes are made on aftv.news by a person; when the owner has one, it goes into `DOWNLOADER_CODE` in `site/invite/index.html`. Until then the page tells the guest to type the releases address in Downloader. The page asks GitHub's public API for the newest release (pre-releases included) to link the APK |
| Hold OK on "+" opens "Servers and profiles" | One place for servers, profile order, start behaviour and Diagnostics; Diagnostics also stays in each profile's menu |
| Servers on the same host with different paths share cookies and custom headers | Cookies belong to a host, not a path; separating them would break proxies that set cookies for the host |
| The server status bar sits at the bottom of the screen, above everything but the player | It never covers the title or the focused row, and the player has its own error screen |
| Invitations warn when the address only works at home or the TV sends extra headers | A guest outside the home cannot use a private address, and service tokens never leave this TV |
| Licence: Apache-2.0 (confirmed by the owner, 2026-12-21) | Every library in the APK is compatible: Apache-2.0 (48 groups), the Jellyfin SDK under LGPL-3.0 (allowed as a library; the source of Foyarr must be public so people can rebuild with a changed SDK), MIT, the Bouncy Castle licence, the OFL for the font, the Unlicense, and OpenJDK's library for older Androids under the GPL-2.0 with the Classpath Exception (found missing in the list on 2026-12-27). No GPL code without such an exception. `LICENSE`, README, licences screen (Foyarr first, the SDK's source link) and the R8 mapping with every release; details in `docs/LICENSING.md` |
| **APKs go to people outside the household only once the source is public (owner, 2026-12-21)** | The LGPL asks that people can rebuild Foyarr with a changed Jellyfin SDK, which needs the public source. Foyarr is published as a **fresh repository without the old history** (`docs/PUBLISHING.md`); the licences screen's source link (`Licences.FOYARR_SOURCE`) then points there |
| Every Jellyfin SDK request runs on the IO dispatcher, whoever calls it | The SDK reads the answer's body on the caller's thread; a ViewModel calls from the main thread, which Android forbids. One wrapper at the client factory instead of a rule every caller must remember |
| A found server is offered only at an address that answered | Jellyfin's discovery answer can name an address without a port, or Docker's internal one. Candidates are tried in order (the answer, that host on 8096, the sender on 8096) with short timeouts; the server id must match |
| "Advanced options" is "Advanced" on the first screen | Three buttons did not fit next to the QR code in German; the label was cut off |

## Milestone 2

### Device test of 0.2.0-alpha.1 (owner, 2026-12-20, Android TV 4K box)

Worked: sign-in with the phone through Cloudflare Access, the QR code, Dolby Vision playback.
Found and fixed, most serious first — fixed in code and tests, **untested on device**:

1. [x] **Back did not leave the player**, it only showed the timeline and hid it again. Every key
       showed the controls, Back included, and the Back handler then hid them. The player now
       reacts only to its own keys. Also: Compose used an unused Back to move the focus out of a
       focused group (the player's options menu), so Back seemed to do nothing; Back now always
       goes to the screen's Back handling (`FoyarrTheme`). Tests send the real key now
       (`pressBack()`); with the old code they fail (`PlayerScreenTest`, `PhaseDScreensTest`)
2. [x] **"Enter with the remote" did nothing when adding a profile**: only the proxy step had a
       remote path. With the proxy passed (or no proxy), the button now opens "Sign in to
       Jellyfin" on the TV: user name, password, Quick Connect with the code on the TV; after the
       proxy page with the remote it opens by itself (`ProfileSignInTest`, `ProfileScreensTest`,
       screenshots `09b`, `09c`)
3. [x] **Holding OK on a profile went straight to "Set PIN"**: the key-up of the held OK reached
       the menu's first button. Buttons now only react to a press that started on them
       (`remoteClickable`; `ProfileScreensTest` with real key repeats, fails with the old code).
       The same fix covers every menu opened by holding OK
4. [x] **Home screen a bit laggy**: no redraw loop found (an idle home screen writes no state).
       Found instead: every stored value (proxy cookies, settings, kept positions) went through
       the Android Keystore on every read, which is slow on TV boxes; the cookies are read for
       every request, every poster included, one at a time. Values are now decrypted once and
       kept in memory, the key is looked up once, unchanged values are not written again, and the
       speed values are stored off the main thread (`SecretStoreTest`). Not measured on a device:
       retest R5 asks for the Diagnostics speed values
5. [x] **End time in the player**: the official app shows "Ends at 21:43" in the player, so this
       was a missing function (`docs/PARITY.md`), not a new one. Shown next to the length,
       following the speed and the seek target (`PlayerScreenTest`, screenshot `13b`)


### Phase A: clean up milestone 1 — untested on device

1. [x] Sign out needs the PIN; "Forgot PIN" with the Jellyfin password (`PinGateTest`,
       `PhaseAScreensTest`)
2. [x] Never lose a position: a progress or stop report that does not arrive is kept on the
       device (encrypted, per profile) and sent with `POST /UserItems/{id}/UserData` and its
       original time when the profile is chosen, after "Sign in once more", when the network comes
       back and when the home screen loads. If the server's `LastPlayedDate` is newer (another
       device), the kept position is dropped. Shown on the TV at once (`KeptPositionsTest`)
3. [x] Start over: holding OK on a started title offers "Start over" (the grid now; the home
       screen, details and series pages of phases B and C use the same menu)

### Phase B: home screen — untested on device

1. [x] Library model and queries for rows, checked against the demo server (`HomeDemoServerTest`,
       run by hand with `FOYARR_DEMO=1`: every query answered by Jellyfin 12.4.0)
2. [x] Row engine: fixed rows, daily mix per profile, rules (6 titles, at most 2 mixed rows per
       title, no two rows of a kind in a row, favourite genres first) (`HomeFeedTest`)
3. [x] Home cache: last home screen at once, quiet refresh; rows on screen keep their titles and
       order, new content shows on the next visit (`HomeFeedTest`)
4. [x] Home scene: title block, rows, single gliding frame, menu, Back, OK, hold OK
       (`HomeScreenTest`, screenshots `B1`–`B7`). The menu's Films, Series, My list, Search and
       "My media" open their pages in phase C
5. [x] Reduce motion (Settings, suggested once after three missed targets), speed values in
       Diagnostics, macrobenchmarks for cold start and home scrolling (`:benchmark`, needs a
       device: not run yet), a hand-written baseline profile until one is recorded on a device
6. [x] Tests: 0/5/200/2,000 titles, slow and vanishing server, profile change, daily mix
       (`HomeFeedTest`, `HomeScreenTest`, `ProfileSwitchTest`)

### Phase C: details, series, lists and search — untested on device

1. [x] Queries: curated Films, Series and genre pages, details, seasons, people, A to Z grid,
       libraries, favourites, search; checked with the fake server (`DetailsTest`, `HomeFeedTest`)
2. [x] Film details (design 09): title grows to 116 %, Resume/Play, Start over, Trailer, My list,
       Version, More; time left and end time, audio and subtitle choice; chapters, cast and crew,
       extras, similar titles; media badges and ratings (`PhaseCScreensTest`, `C1`, `C2`)
3. [x] Series details (design 10): "Resume: Season 2, Episode 4", season tabs without reloading,
       the season and episode to continue preselected, Hide spoilers, collections play on
       (`C3`)
4. [x] Person page: age, birthplace, biography, filmography from the library (`C4`)
5. [x] Films and Series pages (design 12) on the home scene with All genres, A to Z and the
       library choice; genre picker and genre pages; A to Z grid with every sort, filters and
       letter jump, kept per profile (`C5`–`C7`)
6. [x] My list (favourites in a row per kind), My media (every library and folder)
7. [x] Search: results while typing, voice where the TV can, typing with the phone (`C8`)
8. [x] Navigation: Back returns to the screen before (history of 30 screens); the menu's
       sections start a new history with home at the bottom

### Milestone 2 decisions and deviations

| Decision | Why |
|---|---|
| "My media" sits in the profile panel (avatar), not as a sixth menu entry | The design's menu has five entries; the panel also holds Switch profile, Settings and Diagnostics |
| Home tiles show only 4K or HD; HDR and Dolby Vision appear on the details page | Rows load without media streams to stay fast; the details page reads them |
| Continue watching and "Started and forgotten" may share titles | Both are Jellyfin's resume list; the second only shows titles untouched for 30 days |
| Away-from-home quality limit defaults to 10 Mbit/s, home unlimited | A safe upload rate for most home connections; changeable in Settings (phase D) |
| Baseline profile written by hand; macrobenchmarks not run | No device or KVM here; the benchmark module records one on a device |
| Films page: Continue watching and "New for you" first; Series page: Next up, "New seasons and episodes", "Started series" | The brief's lists, with the fixed rows on top like home |
| Genre pages show combinations with their genre, not the genre itself as a row | A row "Dramas" on the Drama page repeats the page |
| A page ends when only rows of the last row's kind are left | Two rows of one kind must never stand together |
| Home, Films and Series are cached; genre pages and pages of one library load when opened | The encrypted store cannot list keys, so only known pages can be removed with a profile |
| HDR filter in the A to Z grid reads the picture format of every matching film once | Jellyfin has no HDR filter; the list is kept while the filter stays the same |
| Details: "Version" and "More" sit in the button row next to the design's four buttons | Crowded screens move options into menus: More holds watched, shuffle, play from the start, go to series and Hide spoilers |
| Details: German "Auf die Liste" as in design 09; English "My list" | The design's wording |
| Search has no menu bar; Back leads home | The search field and the result rows need the space; Search is one Back away from every section |
| Every screen keeps its place while the app runs (one ViewModel per opened page, kept until the app closes) | "Remembers everything"; each holds only what it shows, a few hundred titles at most |
| My list is ordered by name | Jellyfin does not store when a favourite was added |
| Seeking jumps after 2 s without a key press; OK jumps at once, Back returns | The brief says OK confirms; waiting forever for OK would surprise people used to the official app |
| OK while "Skip intro" shows skips; the play/pause key still pauses | The button is the only thing on screen asking for OK |
| Zoom is remembered per profile, speed per series, subtitle delay only for the current playback | A delay belongs to one file; zoom is a taste of the person |
| Without a credits segment the next-episode card appears 30 s before the end (episodes of 3 min or more) | Many libraries have no segments yet |
| "Still watching?" counts episodes that started on their own without any key press; it asks before the fourth | "After three episodes without key press" |
| At home means: the server's address resolves only to private addresses | No way to ask the router; an address through Cloudflare or Pangolin therefore always counts as away |
| Up or Info shows the playback info; Down or Menu opens the options | Left and Right seek, OK pauses; the remaining keys |
| Episodes started from the next-episode card start at 0:00 | Even if partly watched elsewhere, the countdown promised "the next episode" |
| PGS and ASS direct play can be switched off in Settings; the server then burns them in | Some TVs draw them badly; this is the official app's option |
| Back always goes to the screen's Back handling, never to moving focus out of a group | Compose's default made the first Back in a menu over the player do nothing visible |
| Buttons react only to an OK press that started on them | The release of a held OK landed on the next screen's first button |
| Stored values are kept decrypted in memory while the app runs | Keystore calls are slow on TV boxes and cookies are read for every request; on the disk everything stays encrypted (`docs/SECURITY.md`) |
| The Jellyfin sign-in with the remote reuses the phone page's wording | Same words on both screens |

### Phase D: player — untested on device

1. [x] Audio and subtitle choice in the player (options menu, Down or Menu); remembered per series,
       otherwise Jellyfin's language settings of the user; switched inside ExoPlayer for direct
       play and external subtitles, by reopening the stream at the same spot when transcoding
       (`TracksAndExtrasTest`, `PhaseDScreensTest`)
2. [x] Subtitles drawn by the app: size, colour, edge, weight, background, position, delay, live
       preview in the player and in Settings; PGS and ASS played directly (switch each off to
       let the server burn them in; the info overlay names burned-in subtitles); external
       subtitles load through the single client (`PhaseDScreensTest`, `TracksAndExtrasTest`)
3. [x] Media segments (intro, recap, preview, credits, commercial): ask, skip or nothing per type;
       the button only while the segment lasts (`PlayerRulesTest`, `PlayerScreenTest`)
4. [x] Next episode card during the credits with a cancellable countdown (with picture, small or
       off; 5 to 30 s), queue from series and collections, "Still watching?" after three
       episodes without a key press (`PlayerRulesTest`, `PlayerScreenTest`)
5. [x] Trickplay seeking with growing steps, OK confirms, Back returns; chapters on the bar and in
       the menu; speed per series; zoom per profile; quality changeable while watching; skip
       length and going back on resume in Settings (`PlayerScreenTest`, `PhaseDScreensTest`)
6. [x] Refresh-rate matching (off by default), quality limit at home and away, controls hide after
       4 s, first Back hides, second leaves; progress bar colour from the artwork with at least
       3:1 contrast, else white (`PhaseDScreensTest`)
7. [x] Proxy: segments, chapters, trickplay pictures, external subtitles and the next episode go
       through the fake Cloudflare proxy in `TracksAndExtrasTest`; tokens never appear in URLs

# Milestone 1 (built, not confirmed on devices)

## Phase 0: project and releases

- [x] Gradle project: `app`, `core:network`, `core:auth`, `core:data`, `core:player`,
      `core:designsystem`, `build-logic`, and `testing:fake-proxy` (tests only)
- [x] Version catalog with current stable versions, minSdk of every library checked
- [x] `version.properties` as the single version source, calculated versionCode with unit tests
- [x] Manifest: `LEANBACK_LAUNCHER`, touchscreen not required, banner, `allowBackup="false"`
- [x] Design system: colours, Albert Sans (static weights, OFL licence bundled), sizes, motion,
      one gliding focus frame, buttons, text field
- [x] CI on every push: lint, unit tests, debug build; phone page and sign-in in Chromium and
      WebKit. Reports only on failure, uploads can never fail a job. No APK on every push.
- [x] "Debug APK" workflow, started by hand, kept 3 days
- [x] "Android TV emulator" workflow, started by hand only (since 2026-12-24, budget)
- [x] Release workflow: tag check, secret check with a readable message, signed APK, signature
      check, GitHub release. Never a debug key.
- [ ] Signing secrets added by the owner
- [ ] `v0.1.0-alpha.1` published
- [ ] Owner confirms it installs and opens on a TV — **untested on device**

## Phase 1: server address and proxy sign-in — untested on device

1. [x] `core:network`: one OkHttp client, host-bound HTTPS-only cookie jar, Jellyfin header and
       custom headers only on the server host, `ServerProbe`, proxy challenge check on every
       response (API, images, video).
2. [x] `core:auth`: `SecretStore` (Android Keystore AES-GCM), encrypted cookie storage, redacting
       `AppLog`.
3. [x] Pairing code (6 characters without 0/O/1/I/L), 10 minutes, one phone, 5 wrong tries.
4. [x] Phone encryption: X25519 + XSalsa20-Poly1305, code mixed into the key, tweetnacl-js 1.0.3
       bundled, checked against tweetnacl test vectors.
5. [x] Small HTTP server on the TV, port 8099 or the next free one, Host header check, size limit.
6. [x] Phone page (en/de): server address, proxy forms, remote keyboard, Jellyfin sign-in, Quick
       Connect, log download.
7. [x] `ProxyLogin` with Cloudflare Access and generic (Pangolin-like) implementations, isolated
       in `core/auth/.../proxylogin/`; login scripts shared by the WebView and the test browsers.
8. [x] Hand-off: browser cookies imported into the jar, confirmed through OkHttp.
9. [x] Advanced options: custom headers per server with Pangolin and Cloudflare presets.
10. [x] App: `WebViewLoginBrowser`, setup screen with QR code, full-screen WebView, "Enter with
        the remote", "Sign in once more" (with the film and time during playback), LAN address
        detection.
11. [x] `docs/SECURITY.md`
12. [x] End-to-end tests against the fake proxy, also in Chromium, WebKit and the real WebView.
13. [x] D-pad focus tests and screenshots of every TV screen; Android TV emulator workflow;
        `docs/TESTING.md`.

## Phase 2: profiles — untested on device

- [x] Profiles are Jellyfin users, each with its own token; added from the phone by password or
      Quick Connect, without signing in to the proxy again.
- [x] "Who's watching?" with the last used profile focused; the background shows what the focused
      person watched last (after 130 ms rest), and stays when the next screen opens.
- [x] Optional 4-digit PIN, salted PBKDF2 hash, 5 free tries, then 30 s doubling up to 30 min,
      kept across restarts. Locked profiles show no artwork or titles.
- [x] Profile options (hold OK or the menu key): set, change, remove PIN; remove profile (ends its
      server session); Diagnostics.
- [x] Diagnostics: app version, device, Android, server version, proxy type, playback
      capabilities, last 5 errors (already redacted), sign out of the server.

## Phase 3: play a film — untested on device

- [x] Temporary poster grid with resume progress; after playback the film is focused and its new
      position shown.
- [x] Device profile from `MediaCodecList` (codecs, sizes, 10-bit), the display's HDR types and
      the audio output (AC-3, E-AC-3, DTS, TrueHD passthrough, channels).
- [x] PlaybackInfo, then direct play, direct stream, HLS transcode. Tokens never in stream URLs.
- [x] Reports: start, progress every 10 s, pause and unpause at once, after seeks, stop (sent even
      when the screen closes).
- [x] Controls: OK play/pause, Left/Right 10 s, Back; media keys. Home stops cleanly.
- [x] Expired proxy during playback: pause, "Sign in once more" with title and time, continue at
      the same position.
- [x] Info overlay (Up, Down, Info or Menu): direct play or transcoding, codecs, size, HDR,
      bitrate, transcode reason, time to the first picture. The time is also logged.
- [ ] **Done when** one H.264 and one HEVC film play, resume and stop correctly on the TVs:
      only on the emulator so far (below). The 2-second target can only be measured on a TV.
      On the emulator (software decoding, 320×180 clips, server in the same process) the first
      picture came after 0.9 to 1.4 s for direct play and 2.4 s over HLS.

## Tests that replace device tests

| What | How | Where |
|---|---|---|
| Sign-in end to end | Real pairing server and phone client, fake Cloudflare Access, fake Pangolin and fake Jellyfin over HTTPS: wrong code, code again, expired session, unreachable server, old Jellyfin, Google only, passkey only, basic auth, remote keyboard (15 cases) | `SignInEndToEndTest`, CI on every push |
| Login scripts in real engines | The same scenarios in Chromium and WebKit through Playwright | CI job "Phone page and sign-in in Chromium and WebKit" |
| WebView sign-in on Android TV | Real WebView on an Android TV emulator (API 34) against the fake proxy: wrong then right code, expired session, Pangolin-like login, unreachable server. **4 of 4 passed** on GitHub Actions | `WebViewSignInTest`, workflow "Android TV emulator" |
| Playback on Android TV | Real ExoPlayer decoding on the emulator through the single client and the fake proxy: H.264 and HEVC direct play with start, progress and stop reports, resume at the saved position, playing to the end, an expired proxy session keeping the position, and a transcoded film over HLS. **6 of 6 passed** | `PlaybackOnTvTest`, same workflow |
| Device capabilities | Read from the emulator's real `MediaCodecList`, display and audio output: "h264 3840x2160 8-bit, hevc 3840x2160 8-bit, av1 1920x1080 10-bit, vp9 3840x2160 10-bit, …; HDR: none; audio: aac,flac,mp3,opus,vorbis; 2 ch" | `PlaybackOnTvTest` log |
| Phone page | Real page at Pixel 7 (Chromium) and iPhone 13 (WebKit) size, English and German, screenshots, no sideways scrolling, touch targets ≥ 44 px, log has no email or codes | `PhonePageBrowserTest` |
| TV screens | Robolectric at 960×540 dp: D-pad focus, OK, holding OK, Back, number keys; screenshots in `docs/screenshots/tv`, compared with `docs/design` | `TvScreensTest` (13), `ProfileScreensTest` (12), `PlayerScreenTest` (7) |
| Profiles and PINs | Separate tokens and progress per profile, Quick Connect, PIN hash (RFC 7914 vectors), lockout schedule, clock going back | `core:data` tests |
| Device profile and streams | Profile from capabilities; direct play vs. HLS transcode with reason; `api_key` stripped; reports and resume | `core:player` tests against the fake Jellyfin |
| Real Jellyfin | The device profile against the public demo server (Jellyfin 12): direct play offered, forced transcode returns a token-free HLS URL with the reason | `DemoServerTest`, run by hand with `FOYARR_DEMO=1` |

Run the browser tests locally with `./gradlew :core:auth:testDebugUnitTest -Pfoyarr.browsers=chromium`
(needs Node with the `playwright` package and its browsers).

## Decisions

| Decision | Why |
|---|---|
| Start report as soon as the stream is chosen | The first picture often comes before ExoPlayer is "ready"; a Back press in between lost the position (found on the emulator) |
| AGP 9.5.3, Gradle 9.9.4, Kotlin 2.5.0 | Latest stable on 2026-12-16; Jellyfin SDK 1.9.4 is built with Kotlin 2.4.20 |
| compileSdk 37.2, targetSdk 37, minSdk 25 | Compose 1.13 requires compileSdk 37.1 or newer. minSdk 25 as decided |
| Highest library minSdk is 24 | Compose, Coil and friends need 24, Media3 1.11 needs 23, the Jellyfin SDK 21. Nothing above 25 |
| Core library desugaring | The Jellyfin SDK's models use `java.time` (API 26); desugaring keeps minSdk at 25 |
| SDK logging discarded (`slf4j-nop`) | The SDK logs every request URL with the server host; Foyarr's logs must never contain it. Errors still reach the redacted `AppLog` |
| Jellyfin SDK through `OkHttpFactory` on the app's client | The SDK's Android setup needs a Context and builds its own client; this keeps one client |
| PIN hash: PBKDF2-HMAC-SHA256 by hand over `Mac` | `SecretKeyFactory` with PBKDF2-SHA256 needs API 26; checked against RFC 7914 vectors |
| Info overlay bitrate from the decoder when transcoding | Jellyfin's `VideoBitrate` is only the limit (120 Mbit/s on the demo server), not the real rate |
| Transcode target lists only codecs the device decodes, H.264 first | Every server can encode H.264; HEVC is then only copied, never newly encoded |
| Albert Sans as four static weights | Variable fonts need API 26 |
| `build-logic` with convention plugins, manual wiring, no Hilt | Few objects; no annotation processing |
| Probe follows only same-host redirects; every cross-host redirect is a proxy challenge | Jellyfin itself never redirects off its host; keeps cookies and tokens on the host |
| Headers added and stripped in network interceptors | Application interceptors run once, so OkHttp would copy custom headers onto redirect hops |
| WebView cookies stored as host-only, secure session cookies | `CookieManager` only reports `name=value`; expiry is detected by the proxy challenge check |
| Plain state instead of a navigation library | Few screens; the player owns its session through the screen's lifetime |

## Deviations from the brief

- The profile picker shows a muted hint "Hold OK for options" at the bottom; not in the design.
- Diagnostics can also be opened by holding OK on the "+" tile, so it is reachable without a
  profile. "Sign out of this server" there needs no PIN.
- Playing a film always resumes at the saved position; there is no "start from the beginning"
  choice yet (Left goes back 10 s at a time).
- During an expired proxy session no stop report is sent (the server cannot be reached); the
  position is kept on the TV and playback continues there after signing in again.

## Open items for the owner

- Go through `docs/PUBLISHING.md`, step by step.
- Do the device test in `docs/TESTING.md` and send the results.
- Cloud sessions are started on a branch of their own (`claude/…`); work is committed to `main` as
  `CLAUDE.md` requires.

## Not tested

- Nothing has run on a real TV, a Fire TV, an iPhone or an Android phone. Everything was built,
  linted and tested in a Linux container, on GitHub Actions and on an Android TV emulator.
- The phone page ran in Chromium and WebKit at phone sizes, not in Safari on an iPhone or Chrome
  on an Android phone.
- The fake proxy imitates Cloudflare Access by its redirect and cookie, and Pangolin by a generic
  login page. The real services may differ (status codes for non-browser requests, page markup).
- The emulator decodes in software and has no HDR display or audio passthrough, so HDR, Dolby
  Vision, passthrough, 4K and the 2-second target are untested.
- A transcoded stream from a real Jellyfin was never played; the emulator played HLS segments
  served by the fake server, and the demo server's transcoding URL was only checked, not played.
- The Android Keystore part of the encrypted storage only runs on a device or the emulator.
