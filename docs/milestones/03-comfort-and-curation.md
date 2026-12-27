# Foyarr, milestone 3: connecting, curation, watching comfort and the remaining settings

Milestones 1 and 2 sign in through the proxy, show curated pages and play films with a complete
player. The first device test on 2026-12-20 went well: Cloudflare sign-in by phone and Dolby Vision
playback worked, and the five problems found are fixed. Milestone 3 closes all PARITY lines marked
for milestone 3 and builds the ideas the owner agreed on in `docs/IDEAS.md`.

## What matters most

The owner's priorities in `CLAUDE.md` apply. In addition:

- `docs/IDEAS.md` is binding like `docs/PARITY.md`: nothing in it is dropped or changed in meaning
  without asking the owner. Update its status column with every feature, as for PARITY.
- Most new functions are **options**. Good defaults first; options go into settings or the menu on
  long OK, never onto the main screens. Someone who never opens the settings must still get the
  best experience.
- Everything new is tested behind the fake proxy, like before.

## Before you start

1. Read `CLAUDE.md`, `docs/PROGRESS.md`, `docs/PARITY.md` and `docs/IDEAS.md`.
2. The retest of the milestone 2 fixes (R1 to R5 in `docs/TESTING.md`) is still open. Whenever I
   send device test results, fixing them comes before any feature here, most serious first.
3. Check every Jellyfin endpoint and library version against the real source, not memory. If
   something named here does not exist or behaves differently, tell me and propose the closest
   alternative.
4. Work through phases A to E in order, without waiting for me between phases. After each phase:
   all checks green, `docs/TESTING.md` has the new device steps, PARITY and IDEAS are updated.
5. Versions: `0.3.0-alpha.n` during this milestone, `0.3.0` only after I confirm it on devices.
   Milestone 2 stays open until my retest.
6. Decisions and deviations go into `docs/PROGRESS.md`, as before.

## Phase A: releases without a computer, and housekeeping

1. **Release by button.** This session may not push tags. Add `workflow_dispatch` to the release
   workflow so I can start it from the GitHub app on my phone. It reads the version from
   `version.properties` on `main`, refuses to run if the tag already exists, creates the tag on the
   commit it built from and publishes the release. Keep every existing check (version, changelog,
   release notes, secrets, signature, never a debug key). Pushing a tag by hand must keep working.
   Update `docs/SIGNING.md`.
2. From then on, when I ask for a release, prepare version, changelog and notes, push them, and
   tell me to press the button. Never start the workflow yourself.
3. **PARITY change decided by the owner (2026-12-20):** Foyarr does not publish rows to the TV's own
   home screen (Android TV channels, Play Next, Google TV, Fire TV). In the line "Android TV home
   screen channels and system-wide search", strike the channels part and note the decision with the
   date. **System-wide search stays planned** for this milestone if the platform allows it for a
   sideloaded app; if not, tell me.

## Phase B: connecting and accounts

PARITY lines for milestone 3 in "Sign-in and accounts", plus IDEAS I1 to I3 and C3.

- **Find servers on the local network (I2):** Jellyfin's UDP discovery on port 7359. The first
  screen shows "Found on your Wi-Fi: {server name}" above the QR code; one press fills in the
  address. If nothing is found within 3 s, the screen stays as it is. Help text: Docker in bridge
  mode needs `7359/udp` mapped.
- **Several servers:** add, rename, sort and remove servers. Each server keeps its own proxy session
  and profiles. The profile picker groups profiles by server only when there is more than one.
- **Sort accounts, start with the last account or always ask** (PARITY).
- **Skip the profile picker (C3):** only with exactly one profile without a PIN on this device.
  Setting, on by default.
- **Server status (I3):** when the server cannot be reached, show "{server} is not reachable, last
  online {time}" with "Try again", never a raw error. Wake-on-LAN for Jellyfin admins in settings:
  the MAC address is entered once by hand and stored like other secrets.
- **Invitation link (I1):** for Jellyfin admins, "Invite someone" shows a QR code and a link to share.
  - The link opens a small page, hosted with the GitHub release or as a static page in the repo,
    that explains the install in two steps (Downloader app code or APK link) and shows a setup code.
  - On first start, the new device offers "I have an invitation" and takes the code by phone or
    remote. Server address and proxy type are filled in; signing in is still done by the guest.
  - The link and code contain **no tokens, cookies or passwords**, only what the guest would type
    anyway. Optional expiry (7 days default) and single use. If this needs a server-side store,
    use what Jellyfin already offers; if nothing fits, tell me before building one.
  - The repo is private now; the invitation page must also work once it is public. Note what
    changes then.

## Phase C: curation and browsing

PARITY lines for milestone 3 in "Browsing" and "Details", plus IDEAS N1 to N4 and N6 to N10.

- **More curated rows (N1):** all rows listed in `docs/IDEAS.md`, for the home screen and the Films
  and Series pages. The milestone 2 rules stay: daily mix per profile, at least 6 titles, at most
  2 mixed rows per title, never two rows of the same kind in a row, no filler. Moods and time of day
  come from genres and tags that exist in the library; if a mood would need data Jellyfin does not
  have, leave it out and list it in the report.
- **Top 10 (N2)**, **Surprise me (N3)**, **thumbs up and down (N4)** stored in Jellyfin (use the
  user's like or rating data; check what 12.x offers), **episode preview (N6)**, **recently added as
  a timeline (N7)**, **automatic collections (N8)**, **person pages with biography (N9)**, **new
  episodes hint and row (N10)**.
- **Choose and order home sections**, **Next up cutoff**, **season premieres row** (PARITY). The
  curated rows are one section that can be moved or switched off as a whole.
- **Image type, size and grid direction per library**, **options for watched indicators and missing
  episodes**, **playlists** (show, play, add to), **delete items** for users who may, with
  confirmation, **online trailers** opened in another app (PARITY).

## Phase D: watching comfort

PARITY lines for milestone 3 in "Video playback", plus IDEAS W1, W2, W4 to W6.

- **Pause screen (W1)** and **screensaver (W2)** exactly as described in `docs/IDEAS.md`, including
  the PARITY screensaver age limit. Both follow "Reduce motion". The screensaver never shows titles
  the profile may not see.
- **Preload the next episode (W4)**: start buffering during the credits or the next-episode card.
  Cancel cleanly when the person leaves.
- **Sleep timer (W5)**, **intro skipping without a server plugin (W6)**.
- **Cinema mode**: local intros and trailers before a film, as in the official app.
- **Scaling, start delay, buffer size, audio output (direct or stereo), night mode, passthrough per
  format, HDR and Dolby Vision overrides, codec levels, software codecs, FFmpeg audio** (PARITY).
  All under an "Advanced playback" page; defaults stay automatic.
- **External player through the proxy** (PARITY note): a local address on `127.0.0.1` with a random
  port and path, only while playing, that adds the session. Never hand cookies or tokens to another
  app. Test it with a real external player on the emulator if possible.

## Phase E: app settings and housekeeping

Remaining PARITY lines for milestone 3 in "App".

- **Themes:** Foyarr stays dark. Offer what makes sense without breaking the design (for example
  accent colour and backdrop dimming); if the official app's themes do not fit, tell me what you
  propose instead of copying them.
- **Clock display**, **backdrop options**, **remote button mapping**.
- **Crash reports to the own server only, off by default**, **report playback capabilities**,
  **clear image cache**, **licences** (including Albert Sans and every bundled library).

## Testing without a TV

As before: fake proxy, demo server, emulator, screenshots of every new screen compared with the
existing design language, focus tests for every path. Also:

- discovery with zero, one and two servers answering, and a server that answers twice
- an invitation that expired, was used, or points to a proxy that changed
- two servers with different proxies on one device, switching between them
- the screensaver for a kids' profile and with an empty library
- preloading the next episode when the person leaves during the credits
- the external player link refuses requests from anything but the device itself

There are no designs for the new screens. Follow the existing screens closely (scene, rows, focus
frame, buttons, sizes). Put screenshots of every new screen into `docs/screenshots/` so the owner
can review them.

## Not in this milestone

Milestone 4: Live TV with recordings, music, photos, books, silent trailers (N5), automatic quality
away from home (W7), phone as remote (C1), kids' profile (C4), Jellyseerr requests (C5), "who is
watching" for admins (A1). Milestone 5: phone and tablet, downloads, Chromecast, SyncPlay, continue
on the TV from the phone (C2). Design work the owner still wants to discuss: app icon, start
animation, profile avatars.

## At the end

Report what works, how it was tested, what only I can test, deviations and why, the PARITY and IDEAS
status, and the three biggest risks for milestone 4. Prepare `0.3.0-alpha.1` (version, changelog,
notes) and tell me to press the release button.
