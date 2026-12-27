# Foyarr, milestone 1: sign-in, profiles, first playback

Build **Foyarr**, a native Jellyfin client for Android TV and Fire TV (Fire OS, not Vega OS). Phone and tablet layouts come later; structure the code so they can share everything except UI.

What makes this app different: it can sign in to a Jellyfin server that sits behind an **authenticating reverse proxy** (Cloudflare Access today, Pangolin soon). Ordinary Jellyfin apps fail there because they receive the proxy's login page instead of a Jellyfin response.

**Goal of this milestone:** an APK that starts on a real TV, gets a person through proxy sign-in using their phone, shows the profile picker and plays one film. Nothing else. The risky parts come first on purpose.

Design references are in `docs/design/*.png`. Names, films and addresses in them are placeholders; the German text is final. Put this file in the repo as `docs/milestones/01-foundation.md`.

## Fixed decisions

| Topic | Decision |
|---|---|
| App name | Foyarr |
| Application ID | `io.github.blackrelaxoo.foyarr` (permanent, never change after the first install) |
| Repo | `BlackRelaxoo/foyarr`, private now, public later |
| Repo language | English: code, comments, commits, docs, issues, release notes |
| App languages | English (default, `values/`) and German (`values-de/`). Follows the system language |
| Stack | Kotlin, Jetpack Compose, Compose for TV, Media3 ExoPlayer, OkHttp, Coil, coroutines |
| Jellyfin SDK | `org.jellyfin.sdk`, 1.9.4 or newer 1.9.x |
| Server | Jellyfin 12.0 or newer, owner runs 12.4. Show a clear message for older servers |
| Minimum Android | 7.1 (API 25), so older Fire TVs work |
| Architecture | Unidirectional state, one ViewModel per screen, repositories behind interfaces |

Check current stable versions of all other dependencies yourself before pinning them in a version catalog. SDK 1.9.x needs a recent Kotlin, AGP and compileSdk. If any library forces a minimum above API 25, stop and tell me which one instead of silently raising it.

Do not copy code from other Jellyfin clients. Most are GPL and we have not chosen a licence yet.

## Working rules

1. Work in the phases below, in order. Follow "Git" and "Versions" below.
2. Publish a pre-release at the end of phases 0 to 3, so I can install it on real devices. After phases 1 and 2, stop and wait for my test result before continuing.
3. You have no access to my server. Never ask for my passwords, cookies or tokens. For plain Jellyfin work use the public demo server (`https://demo.jellyfin.org/stable`, user `demo`, empty password); check that its version is 12.x. For proxy work, write a fake proxy with MockWebServer.
4. Never commit server addresses, email addresses, tokens or keys. The repo becomes public, including its history. Use `example.com` in tests and docs.
5. Tell me plainly what you could not test. Do not describe something as working on a TV if it only compiled.
6. If a decision here turns out to be wrong or impossible, say so before building around it.

## Git

- **Always commit directly to `main` and push.** No feature branches, no pull requests. If your environment forces you onto another branch, tell me at once instead of leaving work there.
- Small commits, one topic each, in Conventional Commits style: `feat:`, `fix:`, `refactor:`, `test:`, `docs:`, `ci:`, `chore:`.
- `main` must always build. Run lint and unit tests before every push. If CI turns red, fixing it comes before anything else.
- Never force-push, never rewrite history, never move or reuse a published tag.

## Versions

Semantic Versioning, tags start with `v`.

| Version | Meaning |
|---|---|
| `0.1.0-alpha.1`, `-alpha.2`, … | Test builds while milestone 1 is in progress, one per release I should install |
| `0.1.0` | Milestone 1 finished and confirmed by me on real devices |
| `0.1.1` | Only fixes for 0.1.0 |
| `0.2.0` | Milestone 2, and so on |
| `1.0.0` | Ready for family and friends. Only I decide this |

- Keep the version in **one** place, `version.properties`. Gradle, the diagnostics screen and CI read it from there. The release job fails if the tag does not match it.
- Calculate `versionCode`, never set it by hand, because Android refuses updates with a lower number:
  `major × 1,000,000 + minor × 10,000 + patch × 100 + stage`
  where stage is `n` for `alpha.n` (1 to 29), `30 + n` for `beta.n` (1 to 29), `60 + n` for `rc.n` (1 to 29) and `99` for a final release. Minor and patch stay below 100. Cover this with unit tests, including that `0.1.0-alpha.2 < 0.1.0 < 0.1.1-alpha.1`.
- Debug builds use the application ID suffix `.debug` and show the short commit hash, so they can be installed next to a release.
- Every release gets an entry in `CHANGELOG.md` (Keep a Changelog) and release notes that say what is new, what I should test and what is known to be broken. Alpha, beta and rc are marked as pre-release on GitHub.
- Name the file `foyarr-<version>.apk`.

## Progress file, so work can continue at any time

A usage limit or a new session can interrupt you at any point. Keep `docs/PROGRESS.md` current and push it with the work it describes:

- current phase and the next concrete step
- what is finished, what is half done and where
- decisions made and why
- what I still have to test or answer

Update it after every finished step, not only at the end. At the start of every session, and after every interruption, read `CLAUDE.md`, this file and `docs/PROGRESS.md`, check `git status` and the latest CI run, then continue with the next step without asking. The stops for my device tests still apply.

## Phase 0: project and releases

- Gradle project with modules `app`, `core:network`, `core:auth`, `core:data`, `core:player`, `core:designsystem`. Merge modules if one would be nearly empty.
- Manifest: `LEANBACK_LAUNCHER`, touchscreen not required, TV banner, `allowBackup="false"`.
- GitHub Actions:
  - On every push: lint, unit tests, debug APK as artifact.
  - On tag `v*`: signed release APK attached to a GitHub release with notes.
  - Signing key comes from secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`). If one is missing, the release job fails with a readable message. Never fall back to a debug key for releases.
- `docs/SIGNING.md`: exact commands to create the keystore, add the secrets and back the key up outside GitHub. Losing it means everyone must reinstall.
- `README.md`, `CLAUDE.md` with these rules, `CHANGELOG.md`, `docs/PROGRESS.md`, `version.properties`.

**Done when** `v0.1.0-alpha.1` installs and opens on a TV.

## Phase 1: server address and proxy sign-in

### One network layer

All traffic goes through **one** `OkHttpClient` configuration: SDK calls, images, video, subtitles, WebSocket. Give ExoPlayer an `OkHttpDataSource` and Coil the same client. A second, unconfigured client anywhere is a bug, because its requests would hit the proxy without a session.

- Proxy cookies go only to the exact server host they were issued for, over HTTPS only. Never send cookies or tokens along when a redirect leaves that host.
- Jellyfin 12 disables its deprecated authorization methods by default. Send the Jellyfin token in the `Authorization: MediaBrowser …` header everywhere, **including video and subtitle requests**. Do not put tokens in URLs.
- Because Jellyfin needs the `Authorization` header, the app cannot also use HTTP basic auth against the proxy.

### Recognise what is in front of the server

Request `/System/Info/Public` without following redirects:

| Response | Meaning |
|---|---|
| Valid Jellyfin JSON | No proxy challenge, continue |
| Redirect to `*.cloudflareaccess.com` | Cloudflare Access |
| Redirect to another host, or an HTML login page | Pangolin or another proxy |
| Timeout, DNS or TLS error | Server unreachable, say which |

Model this as a sealed type. Every later response runs through the same check, so an expired proxy session is never reported as "server not found" or as a wrong Jellyfin password.

### Signing in with a phone, without an app on the phone

The TV performs the login itself in an Android `WebView`. The phone is only the keyboard. This must work with iPhones.

1. The TV starts a small HTTP server on its LAN address, port 8099 or the next free one. It runs only while a sign-in screen is open.
2. The TV shows a QR code with `http://<lan-ip>:<port>/#<code>`, plus address and code as text. The code has 6 characters without look-alikes (no 0/O, 1/I/L).
3. The phone page first asks for the Jellyfin server address if it is not known yet.
4. The TV opens the proxy login in its WebView, reads the visible form (inputs, labels, buttons) and sends a description to the phone. The phone renders it as a simple native-looking form.
5. The phone sends the values back. The TV fills the fields with proper input events and submits. Repeat for the next step, for example email first, then the emailed code.
6. When the WebView reaches the server, read all cookies for that host from `CookieManager`, then confirm with a real request to `/System/Info/Public` through OkHttp. Only then is sign-in complete.

Implement `ProxyLogin` as an interface with a Cloudflare Access implementation (email plus one-time code, the first one I will test) and a generic one that also covers Pangolin. If a form cannot be read, show the WebView full screen on the TV and turn the phone page into a plain remote keyboard with "Type", "Next field" and "Submit". "Enter with the remote" does the same with the on-screen keyboard.

Google sign-in refuses WebViews and passkeys are unreliable there. Detect both and say so instead of failing silently.

### Security of the phone page

- Code valid for 10 minutes, one phone at a time, 5 wrong attempts then a new code.
- The page is plain HTTP, so encrypt form values: ephemeral X25519 key agreement plus an authenticated cipher, with the code mixed into the key. `crypto.subtle` is **not available** on plain HTTP pages, so bundle a small audited JS library in the APK. No files from a CDN.
- Document the limit honestly in `docs/SECURITY.md`: this protects against listening on the Wi-Fi, not against someone who can actively modify traffic on the same network.
- Store cookies and tokens encrypted with an Android Keystore key (AES-GCM). Do not use the deprecated `EncryptedSharedPreferences`.
- Logs never contain cookies, tokens, email addresses, codes or the server host.

### Also support a device token

In the advanced options, allow custom headers per server, with presets for Pangolin (`P-Access-Token-Id`, `P-Access-Token`) and Cloudflare (`CF-Access-Client-Id`, `CF-Access-Client-Secret`). State in the UI that this replaces the second factor.

**Done when** the fake-proxy tests pass for: no proxy, email plus code, wrong code, expired session, unreachable server. Then I test against my real Cloudflare Access.

## Phase 2: profiles

- One Jellyfin user is one profile. The proxy session belongs to the device and server and is shared by all profiles; each profile has its own Jellyfin token.
- The app always opens on the profile picker, with the last used profile focused.
- Add a profile through the same phone page: Jellyfin user and password, or Quick Connect. Never store the password.
- Optional 4-digit PIN per profile. Store only a salted slow hash. After 5 wrong tries wait 30 seconds, then longer.
- A PIN-protected profile shows no name of a film and no artwork before it is unlocked.
- Remove a profile: deletes its token here and signs it out on the server.
- Use the Jellyfin profile image when there is one, otherwise the coloured tile with the initial.

**Done when** two profiles on one TV keep separate progress.

## Phase 3: play a film

- Temporary screen after the profile picker: a plain poster grid of films with resume position. It will be replaced in milestone 2, so spend no design effort on it.
- Build the device profile from what the device really reports (`MediaCodecList`, display HDR types, audio output). Ask the server through PlaybackInfo. Order: direct play, direct stream, transcode over HLS.
- Report start, progress every 10 seconds, pause and stop, so resume works on every device.
- Player controls for now: play and pause, seek 10 seconds, back. Clean stop when the app goes to the background.
- If the proxy session expires during playback, pause, show the "Sign in once more" screen and continue at the same position afterwards.
- Info overlay: direct play or transcoding, codec, resolution, bitrate, and the reason for transcoding.

**Done when** one H.264 and one HEVC film play, resume and stop correctly. Aim for a picture within 2 seconds on direct play at home; log the measured time.

## Help me test

Add "Diagnostics" to the profile picker's menu: app version, device, Android version, server version, proxy type, last errors. Offer the redacted log as a download on the phone page, so I can send it to you from a TV.

## Design

Dark, calm, easy to use from the sofa. Follow the PNGs. All values below are pixels on a 1920×1080 canvas. **An Android TV at 1080p is 960×540 dp, so divide by 2** for dp and sp.

| Item | Value |
|---|---|
| Background | `#000000` |
| Text | `#FFFFFF`, secondary `#E2E2E2`, muted `#B4B4B4` |
| Primary button | `#FFFFFF` with `#000000` text |
| Secondary button, PIN keys | `#3A3A3A`, PIN keys `#2A2A2A` |
| Profile colours | `#3F6FB5` `#B5532B` `#3F7A5F` `#2F7480` `#8A6420` |
| Font | Albert Sans, bundled in the APK (OFL licence, include the licence text) |
| Sizes | Profile name 112, screen title 92, steps 34, row title 30 semibold, body 26, smallest 22 |
| Side margin | 96 |
| Row title top, tiles top | 610, 672 |
| Profile tile | 220×220, gap 28, radius 8 |
| Focus frame | 5 px white, 10 px outside the tile, radius 16 |
| Buttons | Height 76, radius 8 |

**Focus and motion**

- There is **one** white focus frame that glides between items and changes size. Items do not scale or glow.
- Standard easing `cubic-bezier(0.2, 0.8, 0.2, 1)`. Focus frame 280 ms, sliding content 360 ms, fades 300 ms, background crossfade 450 ms.
- The background follows the focus only after it has rested for 130 ms, so fast scrolling does not flicker.
- Profile picker: the background shows what that person watched last. After choosing, it stays and the next screen builds on top of it.
- Animate with `graphicsLayer` (position, scale, opacity). The frame may animate its size. No blur, no endless animations. Respect the system setting that turns animations off.
- Loading uses dark placeholders in the final size, no spinners, nothing jumps.

**Remote control**

- Every screen works with D-pad, OK and Back alone. Focus is never lost, also not after a dialog closes.
- Focus moves at once when a key is pressed or held; animations never block input.

**Wording.** Short and friendly, say what to do next. German, informal "du":

| Screen | English | German |
|---|---|---|
| Setup title | Sign in with your phone | Mit dem Handy anmelden |
| Step 1 | Scan the code with your phone camera | Code mit der Handykamera scannen |
| Step 2 | Enter your email address and the code from the email | E-Mail-Adresse und den Code aus der Mail eintippen |
| Step 3 | Done, the TV does the rest | Fertig, der Fernseher macht den Rest |
| Fallback | Enter with the remote | Mit der Fernbedienung eingeben |
| Expired | Sign in once more | Einmal neu anmelden |
| Expired text | Your sign-in has expired. Scan the code, then "{title}" continues at {time}. | Deine Anmeldung ist abgelaufen. Scanne den Code, danach läuft „{title}“ bei {time} weiter. |
| Profiles | Who's watching? | Wer schaut? |
| Locked profile | Protected with a PIN | Mit PIN geschützt |

The phone page uses the phone's language. If the proxy asks for something other than an emailed code, adapt step 2 to it.

## Not in this milestone

Home screen with rows, search, series pages, track selection, skip intro, downloads, phone layout, Live TV, Seerr, update check. Do not prepare for them beyond clean structure.

## At the end

Report what works, what you tested and how, what only I can test on a real TV, and open questions. Then list the three riskiest things you see for milestone 2.
