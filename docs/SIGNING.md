# Release signing

Release APKs are signed by the release workflow with a key stored in GitHub secrets. Android only
installs an update if it is signed with **the same key** as the installed app. If the key is lost,
every device must uninstall Foyarr (losing its sign-in and settings) and install it again.
Back it up before the first release.

**The public repository has its own, new key** (owner, 2026-12-26). The one that signed the versions up to
0.4.0-alpha.7 in the private repository is not used any more, so those copies have to be uninstalled once.
The new key has another file name on purpose, so the two are never mixed up. The whole move, step by step:
[PUBLISHING.md](PUBLISHING.md).

Releases are never signed with a debug key. If a secret is missing, the release job stops with a
message that names it.

## 1. Create the keystore (once)

Run this on your own computer, not in CI. `keytool` comes with any JDK. The commands of this step are the
same on Windows (PowerShell), Linux and macOS, except the last one.

```bash
keytool -genkeypair -v -keystore foyarr-public.jks -storetype PKCS12 -alias foyarr -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Foyarr"
```

It asks for a keystore password. With PKCS12 the key password is the same as the keystore
password. Use a long random password from your password manager.

Write down the certificate fingerprint, so you can check later that a backup is the right key:

```bash
keytool -list -v -keystore foyarr-public.jks -alias foyarr | grep SHA256:
```

On Windows:

```powershell
keytool -list -v -keystore foyarr-public.jks -alias foyarr | Select-String SHA256:
```

## 2. Add the secrets to GitHub

**On Windows,** put the key as Base64 onto the clipboard, from the folder that holds the keystore:

```powershell
Set-Clipboard -Value ([Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\foyarr-public.jks")))
```

Then GitHub → repository → Settings → Secrets and variables → Actions → New repository secret, once for
each of these:

| Name | Value |
|---|---|
| `KEYSTORE_BASE64` | the clipboard |
| `KEYSTORE_PASSWORD` | the password of the keystore |
| `KEY_PASSWORD` | the same password |
| `KEY_ALIAS` | `foyarr` |

**With the [GitHub CLI](https://cli.github.com/),** from the folder that holds the keystore.

Linux:

```bash
base64 -w 0 foyarr-public.jks | gh secret set KEYSTORE_BASE64 --repo BlackRelaxoo/foyarr
```

macOS:

```bash
base64 -i foyarr-public.jks | gh secret set KEYSTORE_BASE64 --repo BlackRelaxoo/foyarr
```

Then the passwords and alias. `gh` asks for the values, so they do not end up in your shell
history. Enter the keystore password for both password secrets:

```bash
gh secret set KEYSTORE_PASSWORD --repo BlackRelaxoo/foyarr
```

```bash
gh secret set KEY_PASSWORD --repo BlackRelaxoo/foyarr
```

```bash
gh secret set KEY_ALIAS --repo BlackRelaxoo/foyarr --body foyarr
```

Check that all four exist:

```bash
gh secret list --repo BlackRelaxoo/foyarr
```

The release job says in its first steps when a secret is missing or `KEYSTORE_BASE64` is no keystore, and
"Verify signature" shows the fingerprint ("certificate SHA-256 digest", without colons).

## 3. Back the key up outside GitHub

GitHub secrets cannot be read back, so GitHub is not a backup.

1. Store `foyarr-public.jks`, the password, the alias `foyarr` and the SHA-256 fingerprint as one
   entry in your password manager (as a file attachment).
2. Keep a second copy offline, for example on a USB stick kept at home.
3. Check the backup: copy it to a new folder and run the `keytool -list` command above on the
   copy. The fingerprint must match.
4. Delete any other copies, and never commit the keystore. `.gitignore` excludes `*.jks`,
   `*.keystore`, `*.p12` and `*.b64` as a safety net.

## Publishing a release

1. Set the version in `version.properties`, add the `CHANGELOG.md` entry and
   `docs/releases/v<version>.md`, commit and push to `main`. (When you ask Claude for a release, it
   does this step and then asks you to press the button.)
2. Start the release, either way:
   - **With the button**, also from the GitHub app on a phone: repository → Actions → "Release" →
     "Run workflow", branch `main` → "Run workflow". The job builds `main` at the version in
     `version.properties`. If the tag `v<version>` exists already, it stops and says so. When the
     APK is built and its signature checked, it creates the tag on the commit it built and
     publishes the release. A failed job leaves no tag, so it can simply be started again.
   - **With a tag pushed by hand**, from a computer. The job then checks that the tag matches
     `version.properties`:

```bash
git tag v0.4.0-alpha.8
```

```bash
git push origin v0.4.0-alpha.8
```

Both ways run the same checks: version, changelog entry and release notes present, signing
secrets present, lint and unit tests, a signed release APK, and a signature that is not a debug
key. The job publishes `foyarr-<version>.apk` with its SHA-256 and the notes. Versions with
`-alpha`, `-beta` or `-rc` are marked as pre-release. If the job fails because of missing secrets,
add them and run it again; never move or reuse a published tag.
