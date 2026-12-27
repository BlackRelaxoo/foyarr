# Publishing Foyarr as a fresh public repository

For the owner. The steps are in order, and each one ends with a check. **Stop when a check fails** and
ask; nothing here is urgent. About an hour, without waiting for the builds.

**The plan (owner, 2026-12-26):** this repository is renamed to `foyarr-archive` and stays private. A new,
empty, public repository `BlackRelaxoo/foyarr` gets the current files as one single commit, without the
old history. The releases there are signed with a new key, so the installed copies have to be uninstalled
once.

**Two things can go wrong for good,** so the steps below take care of them:

- **The old history becomes public.** Everything that still points to `BlackRelaxoo/foyarr` today, a copy
  on the PC or an old Claude session, points to the *public* repository after step 2. One push from there
  would publish the old commits. That is why step 1 ends with them.
- **The new key gets lost.** Then every device has to uninstall Foyarr again. That is why step 4 ends with
  a backup.

## Before you start

1. Look at your public GitHub profile (<https://github.com/BlackRelaxoo>) in a private browser window: does
   it show your real name, a photo or an address that you do not want next to Foyarr?
2. <https://github.com/settings/emails>: switch on **Keep my email addresses private** and **Block command
   line pushes that expose my email**.
3. This repository: the newest commit on `main` has a green check mark, and no pull request or branch
   holds work that you still need. Only the files on `main` move.

## 1. Rename this repository

1. GitHub → this repository → **Settings** → General → **Repository name**: `foyarr-archive` → **Rename**.
2. Archive every old Claude Code session that worked on Foyarr, also the one that wrote this file, and
   switch off scheduled tasks for Foyarr, if there are any. Do not write to those sessions again.
3. If there are copies of the repository on your PC, tell each one the new address:

```powershell
git remote set-url origin https://github.com/BlackRelaxoo/foyarr-archive.git
```

From now on: no release, no workflow and no commit in `foyarr-archive`.

**Check:** <https://github.com/BlackRelaxoo/foyarr-archive> opens and says **Private** next to the name. In a
private browser window it says 404. On the PC, `git remote -v` shows `foyarr-archive`.

## 2. Create the new, empty repository

1. <https://github.com/new>: owner `BlackRelaxoo`, name `foyarr` (all lower case).
2. Description, for example: `Jellyfin client for Android TV and Fire TV that can sign in through
   Cloudflare Access and Pangolin`.
3. **Public.** No template, **no README, no .gitignore, no licence.** → **Create repository**.
4. Let Claude reach it: <https://github.com/settings/installations> → Claude → **Configure** → Repository
   access. With "Only select repositories", add `foyarr` and keep `foyarr-archive`.

**Check:** <https://github.com/BlackRelaxoo/foyarr> says **Public** and shows "Quick setup", with no file in
it. From now on the old address no longer leads to the archive.

## 3. Copy the files as one commit

Start a **new** Claude Code session at <https://claude.ai/code>: repository `BlackRelaxoo/foyarr`,
environment "foyarr". Paste this:

```text
I publish Foyarr as a fresh public repository. Your only task: put the current files of my private
repository BlackRelaxoo/foyarr-archive into this repository, BlackRelaxoo/foyarr, as one single commit
without any history. This repository is empty and public. What is pushed once counts as published.

Rules
- BlackRelaxoo/foyarr-archive is read-only for you. Attach it with read access only (add_repo), read only
  its branch main, never push to it and change nothing there.
- Nothing of its history may get into this repository: no old commit, no other branch, no tag.
- You have my permission to push directly to main here, although your environment may name another
  branch. Push exactly one commit, exactly once. No branch, no pull request, no tag, no force.
- Change no file, not even a small mistake. If a check fails or anything looks different from what is
  described here, stop before the push and tell me.
- Start no workflow and no release, and change no settings.

Steps
1. Look at this repository's address: git remote get-url origin. Then git ls-remote origin has to print
   nothing. If it prints anything, stop.
2. Get the archive into a folder of its own, outside this checkout:
   git clone --bare --single-branch --branch main --no-tags https://github.com/BlackRelaxoo/foyarr-archive.git ../archive.git
   Go there. Tell me the hash and the subject of the newest commit. version.properties has to say
   0.4.0-alpha.8 or newer, and docs/PUBLISHING.md has to exist.
3. Look for private data once more, in all files of main: email addresses, tokens, private keys,
   keystores (*.jks, *.keystore, *.p12, *.b64), server addresses. Made up and fine are: @example.com and
   noreply addresses, example.com and example.org, demo.jellyfin.org (Jellyfin's public demo server),
   team. and example.cloudflareaccess.com in tests, and addresses such as 192.168.178.20, 192.168.1.5,
   10.x, 172.x, 192.0.2.x, 198.51.100.x and 203.0.113.x. Report anything else by file name, never repeat a
   value, and stop if there is one.
4. Make the commit from the finished tree, so that every file and every file mode stays the same:
   COMMIT=$(git commit-tree "main^{tree}" -m "chore: initial public release")
   The message is exactly this one line, without anything added. Author and committer must show a
   noreply address and no real name: git show -s --format="%an <%ae> / %cn <%ce>" $COMMIT
5. Check before the push:
   - git rev-list --count $COMMIT says 1
   - git rev-parse "$COMMIT^{tree}" and git rev-parse "main^{tree}" say the same
   - git ls-tree $COMMIT gradlew starts with 100755
6. Push from there with the address from step 1:
   git push <address from step 1> "$COMMIT:refs/heads/main"
7. Check after the push:
   - git ls-remote <address from step 1> shows only HEAD and refs/heads/main, both with $COMMIT
   - a fresh clone of BlackRelaxoo/foyarr has 1 commit, no tag, and the same tree as in step 5
   - gh api repos/BlackRelaxoo/foyarr/commits/$COMMIT/check-runs: wait until CI is green. If it is red,
     read the log and tell me what it says, but push nothing.
8. Tell me the result of every check, and stop. The next step in docs/PUBLISHING.md is mine.
```

**Check:** <https://github.com/BlackRelaxoo/foyarr> shows the README, **1 commit**, 1 branch, 0 tags, and after
some minutes a green check mark. The commit names nobody but Claude or BlackRelaxoo. "Invitation page" in
the Actions tab is skipped; that is right until step 6.

If a session cannot start in an empty repository, do it on the PC. Git for Windows asks for your GitHub
sign-in in the browser. In PowerShell, one after the other:

```powershell
git clone --bare --single-branch --branch main --no-tags https://github.com/BlackRelaxoo/foyarr-archive.git "$HOME\foyarr-archive.git"
```

```powershell
Set-Location "$HOME\foyarr-archive.git"
```

```powershell
git config user.name "BlackRelaxoo"
```

```powershell
git config user.email "BlackRelaxoo@users.noreply.github.com"
```

```powershell
$commit = git commit-tree "main^{tree}" -m "chore: initial public release"
```

This has to say `1`. If it says anything else, stop:

```powershell
git rev-list --count $commit
```

```powershell
git push https://github.com/BlackRelaxoo/foyarr.git "${commit}:refs/heads/main"
```

Do not copy the files by hand or through "Upload files": Windows loses the mark that `gradlew` is a program,
and every build would fail.

## 4. New signing key and the four secrets

The commands are for PowerShell on the PC. `keytool` belongs to Java; if it is not found, install Java and
open a new PowerShell window:

```powershell
winget install EclipseAdoptium.Temurin.21.JDK
```

A folder of its own, so the new key is never mixed up with the old one:

```powershell
New-Item -ItemType Directory -Force "$HOME\foyarr-public-key"
```

```powershell
Set-Location "$HOME\foyarr-public-key"
```

Make the key. It asks for a password: take a long, new one from your password manager (letters and digits
only, at least 20).

```powershell
keytool -genkeypair -v -keystore foyarr-public.jks -storetype PKCS12 -alias foyarr -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Foyarr"
```

Note the fingerprint. It says later whether a release or a backup has the right key. (The password can be
readable on the screen while you type it here.)

```powershell
keytool -list -v -keystore foyarr-public.jks -alias foyarr | Select-String SHA256:
```

Put the key as Base64 onto the clipboard. Nothing is shown:

```powershell
Set-Clipboard -Value ([Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\foyarr-public.jks")))
```

Now GitHub → `foyarr` → **Settings** → Secrets and variables → **Actions** → **New repository secret**, four
times:

| Name | Value |
|---|---|
| `KEYSTORE_BASE64` | paste (Ctrl+V), a very long line without spaces |
| `KEYSTORE_PASSWORD` | the password |
| `KEY_PASSWORD` | the same password (this kind of keystore has only one) |
| `KEY_ALIAS` | `foyarr` |

Empty the clipboard:

```powershell
Set-Clipboard -Value " "
```

**Backup, before anything else:** `foyarr-public.jks`, the password, the alias `foyarr` and the fingerprint as
one entry in the password manager, and a second copy that is not on this PC, for example on a USB stick at
home. GitHub never shows a secret again, so it is no backup. Never put the file into a repository or a chat.
Do not delete the old key before step 9 is done.

**Check:** the page lists the four names. Copy the backup into another folder and run the fingerprint command
there: it says the same. Whether GitHub has the right values shows in step 8.

## 5. Let people report security holes privately

GitHub → `foyarr` → **Settings** → **Advanced Security** (in the left column, under "Security") → **Private
vulnerability reporting** → **Enable**. `SECURITY.md` sends people there.

**Check:** the button next to it says **Disable** now. (To other people signed in to GitHub, the
[Security tab](https://github.com/BlackRelaxoo/foyarr/security) shows **Report a vulnerability**.)

## 6. Invitation page (GitHub Pages)

The QR code of "Invite someone" leads to a page on GitHub Pages, so it needs this step.

1. GitHub → `foyarr` → **Settings** → **Pages** → Build and deployment → Source: **GitHub Actions**.
2. **Actions** → "Invitation page" → **Run workflow** → branch `main` → **Run workflow**.

**Check:** <https://blackrelaxoo.github.io/foyarr/invite/> opens in a private browser window. Without an
invitation behind the address it says that the link is not complete; that is right.

## 7. Switch on updates inside the app

Start a new Claude Code session in `BlackRelaxoo/foyarr` (now it finds `CLAUDE.md` by itself) and paste this:

```text
The repository is public now. Read CLAUDE.md, docs/PROGRESS.md and docs/PUBLISHING.md. Steps 1 to 6 of
docs/PUBLISHING.md are done; this is step 7: switch on updates inside the app (IDEAS A2).

1. Check without signing in that https://api.github.com/repos/BlackRelaxoo/foyarr/releases answers. An
   empty list is right, there is no release yet.
2. Set REPOSITORY_IS_PUBLIC in AppUpdates.kt to true, adapt the test in UpdatesOnTvTest that expects
   false, and regenerate the screenshots that change.
3. Bring the docs up to date: A2 in docs/IDEAS.md, docs/PROGRESS.md, "Updates" in README.md, and in
   CHANGELOG.md and docs/releases/v0.4.0-alpha.8.md the lines that say updates are still switched off. The
   version stays 0.4.0-alpha.8, it is not released yet.
4. The signing secrets of this repository are set, with the new key. Note it where CLAUDE.md asks for it.
5. Full local check, one push to main, wait for green CI, then tell me to press the release button.
   Nothing else, no other features.
```

**Check:** the session reports green CI, and `REPOSITORY_IS_PUBLIC = true` is in
`app/src/main/kotlin/io/github/blackrelaxoo/foyarr/update/AppUpdates.kt` on `main`.

## 8. The first public release

GitHub → `foyarr` → **Actions** → "Release" → **Run workflow** → branch `main` → **Run workflow**. It takes
10 to 20 minutes. If it stops, the last lines say why; a failed run leaves nothing behind and can simply be
started again.

**Check:**

1. <https://github.com/BlackRelaxoo/foyarr/releases> shows "Foyarr 0.4.0-alpha.8" in a private browser window,
   marked **Pre-release**, with `foyarr-0.4.0-alpha.8.apk`, its `.sha256` and `…-mapping.txt.gz`.
2. **It has the new key:** Actions → the run → "Verify signature" → the line "certificate SHA-256 digest".
   It is the fingerprint from step 4, only in small letters and without colons. If it is a different one, the
   secrets hold the wrong key: do not install it, ask.
3. The invitation page's download button leads to that APK.

## 9. Change over your own devices

On every device that has Foyarr, one after the other. First a device that matters least.

**What you lose:** the server, profiles, PINs and all settings of Foyarr on that device. **What stays:** what
was watched, positions, favourites and playlists, because the server keeps them.

1. Note what you would have to look up: the server's address, a service token, settings you changed.
2. In Foyarr: "Who's watching?" → hold OK on a profile → "Remove server". This also ends the old sign-ins on
   the server. (Skipping it does no harm; then remove the device in Jellyfin's dashboard under "Devices".)
3. Uninstall. Android TV: Settings → Apps → Foyarr → **Uninstall**. Fire TV: Settings → Applications → Manage
   Installed Applications → Foyarr → **Uninstall**.
4. Install the new version as the README describes.
5. Sign in, add the profiles, set the PINs again.

"App not installed" means that the old copy is still there.

**Check:** the version at the bottom of the open menu is 0.4.0-alpha.8, a film plays, and Settings → "Check for
updates" says "You have the newest version."

## 10. Later

- **The first real update,** with the version after this one: steps AD6 to AD10 in `docs/TESTING.md`. Never
  tried on a device before: "Install unknown apps" for Foyarr, Android's installer, and whether Foyarr
  recognises its own key on each device.
- **Close the archive:** when everything works, `foyarr-archive` → Settings → Danger Zone → **Archive this
  repository**. It stays private and readable, but nothing can be pushed to it any more. **Never** make it
  public.
- **Developer registration at Google.** Google began in September 2026, in a few countries first, to let
  certified Android devices install only apps of registered developers; worldwide it is announced for 2027.
  Others can then only be installed with adb or through a longer way in the settings. Nothing says clearly
  how this applies to Android TV, and Fire TV is Amazon's own. If it does, the developer registers the
  package name `io.github.blackrelaxoo.foyarr` and the **new** key, with their real name. Decide it when it
  is certain.
- **TMDB's logo:** open <https://www.themoviedb.org/about/logos-attribution> and compare it with Foyarr's
  Settings → "About and licences": is the logo (green to blue, in three rows) one of those shown there?
  Everything else TMDB asks for is checked (`docs/LICENSING.md`), but this page lets no programs in.
- **A Downloader code** makes installing easier (`DOWNLOADER_CODE` in `site/invite/index.html`): made on
  aftv.news by hand, from the address of the releases page.
