# Foyarr: rules for working in this repository

Foyarr is a native Jellyfin client for Android TV and Fire TV. The current brief is
`docs/milestones/06-netbird-and-design.md`; it is the source of truth for scope, design and
wording. `docs/PARITY.md` is the binding list of functions of the official app, and
`docs/IDEAS.md` the binding list of functions agreed beyond it; update both with every feature.
Milestones 1 (`docs/milestones/01-foundation.md`), 2 (`docs/milestones/02-home-and-player.md`),
3 (`docs/milestones/03-comfort-and-curation.md`), 4 (`docs/milestones/04-navigation-player-family.md`) and
5 (`docs/milestones/05-tv-companion-syncplay.md`) are built but not yet confirmed on devices; their rules
still apply.

## Owner's priorities (every milestone)

1. No function of the official Jellyfin app may get lost. `docs/PARITY.md` is binding; never drop
   a line without asking the owner. The same holds for `docs/IDEAS.md`.
2. Proxy sign-in (Cloudflare Access, Pangolin, NetBird) must keep working for every feature, including
   images, video and subtitles.
3. The app must feel great: instant, smooth, remembers everything, rarely asks questions. Crowded
   screens move options into menus instead of dropping them.
4. Category pages are curated rows like Netflix, never only an A to Z list.
5. Lists of milestones, phases and decisions live in `docs/PROGRESS.md`, not only in chat.

## Start of every session, and after every interruption

1. Read this file, the current milestone brief, `docs/PROGRESS.md` and `docs/IDEAS.md`.
2. Check `git status` and the latest CI run for `main`.
3. Continue with the next step in `docs/PROGRESS.md` without asking. Stop where `docs/PROGRESS.md`
   says to wait for the owner.

## Git

- Commit directly to `main` and push. No feature branches, no pull requests. If the environment
  forces another branch, tell the owner at once.
- Small commits, one topic each, Conventional Commits: `feat:`, `fix:`, `refactor:`, `test:`,
  `docs:`, `ci:`, `chore:`, `build:`.
- `main` must always build. Before every push run:

```bash
./gradlew lintDebug unitTests assembleDebug
```

- If CI is red, fixing it comes first.
- Keep GitHub Actions runs few (owner, 2026-12-24): run the full check above locally first, collect
  small commits and push them together in one push. Never start "Benchmark" without asking the owner,
  and no other workflow by hand unless the owner asks for it.
- Never force-push, never rewrite history, never move or reuse a published tag.
- Keep `docs/PROGRESS.md` current and push it with the work it describes, after every finished step.

## Versions and releases

- The version lives only in `version.properties`. The versionCode is calculated
  (`build-logic/.../AppVersion.kt`), never set by hand.
- Every release: `CHANGELOG.md` entry (Keep a Changelog), `docs/releases/v<version>.md` with what
  is new, what to test and what is known to be broken, then tag `v<version>`. See `docs/SIGNING.md`.
- `0.1.0-alpha.n` builds during milestone 1. `0.1.0` only after the owner confirms on real devices.
- `0.2.0-alpha.n` builds during milestone 2, `0.2.0` only after the owner confirms on real devices.
- `0.3.0-alpha.n` builds during milestone 3, `0.3.0` only after the owner confirms on real devices.
- `0.4.0-alpha.n` builds during milestone 4, `0.4.0` only after the owner confirms on real devices.
- `0.5.0-alpha.n` builds during milestone 5, `0.5.0` only after the owner confirms on real devices.
- `0.6.0-alpha.n` builds during milestone 6, `0.6.0` only after the owner confirms on real devices.
- **From `0.4.0-alpha.8` on Foyarr lives in a fresh public repository** (owner, 2026-12-26), signed with
  a new key; `docs/PUBLISHING.md` has the steps. Older versions were released in the private
  `foyarr-archive`: never push there, and never bring anything of its history here.
- Releases are started by the owner with the release workflow's button (`workflow_dispatch`). When
  the owner asks for a release, prepare version, changelog and notes, push them, and tell the owner
  to press the button. Never start the workflow yourself.
- No `v*` tag and no release until the owner has confirmed that the signing secrets of this repository
  are set (with the new key; confirmed by the owner on 2026-12-27).
  `1.0.0` only when the owner decides.

## Safety and privacy

- The repository is written for the public, and so is its history from the first public commit on. Never
  commit server addresses, email addresses, tokens, cookies, keys or passwords. Use `example.com` in
  tests and docs.
- Never ask the owner for passwords, cookies or tokens. Plain Jellyfin work uses the public demo
  server `https://demo.jellyfin.org/stable` (user `demo`, empty password). Proxy work uses a fake
  proxy built with MockWebServer.
- Logs never contain cookies, tokens, email addresses, codes or the server host.
- The owner's first name (or any other real name of the owner) never appears anywhere in the
  repository: code, tests, fake data, docs, screenshots, commit messages. Use neutral names such as
  Sam, Alex or Demo, and do not write the name here either.
- Do not copy code from other Jellyfin clients (most are GPL). Foyarr is Apache-2.0 (`LICENSE`,
  owner, 2026-12-21): a new dependency must be compatible (no GPL, unless it has an exception for
  linking); `docs/LICENSING.md` lists every licence in the app and what each asks for.
- Say plainly what could not be tested. Something that only compiled is not "working on a TV".
- If a decision in the brief turns out wrong or impossible, say so before building around it.
- If a library would force minSdk above 25, stop and tell the owner instead of raising it.

## Architecture

- Kotlin, Jetpack Compose, Compose for TV, Media3, OkHttp, Coil, coroutines, Jellyfin SDK 1.9.x.
- Unidirectional state, one ViewModel per screen, repositories behind interfaces.
- One `OkHttpClient` configuration for everything (SDK, images, video, subtitles, WebSocket).
  A second, unconfigured client is a bug.
- `core:*` modules other than `core:designsystem` contain no UI, so phone layouts can reuse them.
- Versions are pinned in `gradle/libs.versions.toml`. Check current stable versions before adding
  a dependency, and check its AAR's minSdk.
- Repository language is English. App strings: English in `values/`, German (informal "du") in
  `values-de/`.

## Environment notes for cloud sessions

- Android SDK: `/opt/android-sdk` if installed, see `local.properties` (not committed; if it is missing:
  `echo sdk.dir=/opt/android-sdk > local.properties`). Needs `platforms;android-37.2`; AGP installs
  build-tools itself.
- Hosts needed beyond package registries: `dl.google.com` (SDK), `downloads.gradle.org` (Gradle
  distribution), `demo.jellyfin.org` (tests).
- Maven Central sends some files (Robolectric's native runtime) to `gcp.mirrors.maven.org`, which
  the session proxy refuses. A local Gradle init script in `~/.gradle/init.d/` that points
  `repo.maven.apache.org` at `https://maven-central.storage-download.googleapis.com/maven2/`
  works; do not commit it. Point the plugins there too
  (`beforeSettings`, `pluginManagement.repositories`), or Kotlin's files end in a 404.
- Most of the GitHub Actions API is blocked through the session proxy (secrets, run lists), but
  CI can be checked: `gh api repos/BlackRelaxoo/foyarr/commits/<sha>/check-runs` gives status and
  the check-run id, and `gh api repos/BlackRelaxoo/foyarr/actions/jobs/<check-run-id>/logs` gives
  the full job log. Read the log; annotations alone can hide a failing test.
