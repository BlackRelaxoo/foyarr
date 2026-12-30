# Foyarr

A native [Jellyfin](https://jellyfin.org) client for Android TV and Fire TV that can also sign in to a
server behind an authenticating reverse proxy, such as **Cloudflare Access**, **Pangolin** or **NetBird**. The TV
opens the proxy's sign-in page itself, your phone is only the keyboard: scan a code, type, done. The
phone needs no app, and an iPhone works too.

![Signing in with the phone](docs/screenshots/tv/01-setup-en.png)

> **This is a test version (alpha).** Most of it was tested by programs on a computer, and only partly
> on real TVs. Expect faults, keep another Jellyfin app installed, and please
> [report what goes wrong](#reporting-bugs).

Besides films and series with profiles, curated pages, search and a full player, Foyarr has kids'
profiles, music, photos, Live TV and requests through Seerr. It speaks English and German and
follows the language of the TV. [docs/PARITY.md](docs/PARITY.md) compares it with the official app, line
by line.

Foyarr is an independent project and not part of Jellyfin.

## What you need

| | |
|---|---|
| **TV** | Android TV or Google TV with Android 7.1 or newer, or a Fire TV with Fire OS 6 or newer. **Not** the Fire TVs with Vega OS (for example the Fire TV Stick 4K Select): they run no Android apps. |
| **Server** | Jellyfin **12.0 or newer**, and a user on it. |
| **For signing in** | A phone in the same network as the TV is the easy way; the remote works too. |

Tried on real devices so far: the TV box STRONG Leap-S3 4K and a Fire TV Stick 4K, 1st generation.

## Installing

> **Did you install Foyarr before it was public (up to 0.4.0-alpha.7)?** Those copies were signed with
> another key, and Android refuses to install this one over them ("App not installed"). Uninstall the old
> Foyarr once, then install the new one and sign in again. What you watched stays on the server. From
> then on every new version installs over the old one.

Foyarr is not in any app store. You install the file `foyarr-<version>.apk` from the
[releases page](https://github.com/BlackRelaxoo/foyarr/releases). The app "Downloader" by AFTVnews, free
in both TV app stores, can do that on the TV itself. **Only install Foyarr from this page.**

### Android TV and Google TV

1. Install **Downloader** from the Play Store.
2. Allow it to install apps: Settings → Apps → Security & restrictions → **Unknown sources** → Downloader
   on. The names differ a little from brand to brand. If you skip this, the TV asks for it in step 4.
3. In Downloader, enter `github.com/BlackRelaxoo/foyarr/releases` and choose the newest file that ends in
   `.apk`.
4. Choose **Install**. If Play Protect warns that it does not know the app, that is because it does not
   come from the Play Store.

### Fire TV

1. Install **Downloader** from the Amazon Appstore.
2. Settings → **My Fire TV** → About: press OK on the name of your Fire TV seven times, until it says that
   you are a developer.
3. Back to My Fire TV → **Developer options** → **Install unknown apps** → Downloader on. (Some TVs call
   the menu "Device & Software" instead of "My Fire TV". If the list is empty, switch "ADB debugging" in
   the same menu on, look again, and switch it off afterwards.)
4. In Downloader, enter `github.com/BlackRelaxoo/foyarr/releases`, choose the newest file that ends in
   `.apk`, then **Install**.

### From a computer

With [adb](https://developer.android.com/tools/adb) and debugging over the network switched on in the TV's
developer options:

```bash
adb connect <address-of-the-tv>
```

```bash
adb install -r foyarr-<version>.apk
```

### Updates

Foyarr looks for a new version on GitHub once a day and shows what is new: "Update now" installs it,
"Later" leaves "Update available" in the menu on the left. Settings → "Check for updates" looks at once. The
first time, the TV has to allow Foyarr to install apps; Foyarr opens the right setting. If that does not
work, install the new version the same way as the first time.

A new version installs over the old one, and everybody stays signed in. Android only accepts an update that
is signed with the same key as the installed Foyarr, and Foyarr checks that itself before it hands the file
over. With a test version installed, Foyarr offers test versions too; "Test versions too" in the settings
turns that off.

## Signing in

Open Foyarr, scan the code on the TV with your phone and follow the page that opens. The phone must be in
the same network as the TV. What you type goes to the TV encrypted; passwords are not stored.

**At home, without a proxy.** Choose the server that the TV found, or type its address. Then your
Jellyfin user name and password, or Quick Connect.

**Behind Cloudflare Access.** Type the address you use in the browser. The phone asks for your email
address, then for the code that Cloudflare sends you, and after that for your Jellyfin sign-in.

**Behind Pangolin.** The same: the phone shows the fields of Pangolin's sign-in page (user and password,
PIN, or an emailed code, whatever your server asks for), then your Jellyfin sign-in.

**Behind the NetBird Reverse Proxy.** Type the address you use in the browser. The phone then asks for whatever
the server wants: its password, its PIN, or your account (SSO). A code from an authenticator app works too. NetBird
ends every sign-in after 24 hours, so a header is more comfortable for a TV, see below.

**When the proxy's session ends,** Foyarr says "Sign in once more". Afterwards it continues where you
were.

If that does not work:

- **No phone at hand:** choose "Enter with the remote". The sign-in page of the proxy then opens on the TV.
- **Google sign-in, passkeys and security keys** do not work in TV apps. Ask the owner of the server for
  sign-in with an emailed code, or for a service token.
- **Service token instead of a sign-in page:** "Advanced" has presets for Cloudflare (a service token) and
  Pangolin (an access token). Whoever has the token gets past the proxy, so give each TV its own.
- **NetBird without signing in every day:** in NetBird's dashboard open the service → Authentication → Header, choose
  "Custom Header", name it for example `X-Foyarr-Token` and enter a long random value. On the TV: "Advanced" →
  "NetBird", the same name and value. "Basic Auth" and "Bearer" do not work here, because both use the header
  `Authorization`, which Jellyfin needs for its own sign-in.
- **An address that only works inside NetBird** ("NetBird-Only access"): the TV itself then has to be in your NetBird
  network. NetBird has an app for Android TV (Android 8 or newer, in the Play Store and as an APK on
  [GitHub](https://github.com/netbirdio/android-client/releases)); its makers call it a beta. Connect it, then use
  Foyarr as at home. On Fire TV it is not confirmed; a Fire TV with Android 7 (such as the Fire TV Stick 4K of the
  1st generation) is too old for it.
- **Invitation:** someone who already uses Foyarr can make an invitation (Settings → "Invite someone").
  It fills in the server's address. You still sign in yourself.

How the sign-in is protected, and where the limits are: [docs/SECURITY.md](docs/SECURITY.md).

## Reporting bugs

[Open a new issue](https://github.com/BlackRelaxoo/foyarr/issues/new/choose) and choose "Bug report". The
form asks for what helps most:

- **What you did**, step by step, what happened, and what you expected.
- **Version, device and Android version:** in "Who's watching?", hold OK on a profile → "Diagnostics".
- **When a film does not play:** in the player, "More" → "Playback info", and the format of the file.
- **The log,** if you can: open a sign-in screen on the TV ("Who's watching?" → "+"), scan the code, and
  choose "Download log for support" at the bottom of the page on the phone. Do it soon after the fault:
  the log is only kept while Foyarr runs.

**Issues are public.** Do not post your server's address, email addresses, passwords, codes, tokens or
invitation links, and look at photos of the TV before you add them. Foyarr removes such things from its
log, but please read through it as well.

A security hole does not belong in an issue: [SECURITY.md](SECURITY.md) says how to report it privately.

## Building it yourself

JDK 21 and the Android SDK are needed. The Gradle wrapper downloads everything else.

```bash
./gradlew lintDebug unitTests assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/`. Debug builds have the ID
`io.github.blackrelaxoo.foyarr.debug`, so they can be installed next to a release.

| Module | Purpose |
|---|---|
| `app` | TV UI: screens, navigation, one ViewModel per screen |
| `core:network` | The single OkHttp client, proxy detection, cookie and header handling |
| `core:auth` | Proxy sign-in (WebView automation, phone page server, encryption), credential storage |
| `core:data` | Jellyfin repositories: server, profiles, library, progress |
| `core:player` | Media3 ExoPlayer setup, device profile, playback reporting |
| `core:designsystem` | Colours, Albert Sans, sizes, motion, shared TV components |
| `testing:fake-proxy` | A made-up Jellyfin server and sign-in proxy for the tests |
| `benchmark` | Measurements of start and scrolling |
| `build-logic` | Gradle convention plugins and the version code rules |

Everything except `app` and `core:designsystem` is free of UI, so phone and tablet layouts can reuse it
later.

More to read: [Changelog](CHANGELOG.md) · [Progress and decisions](docs/PROGRESS.md) ·
[Ideas](docs/IDEAS.md) · [Test steps on devices](docs/TESTING.md) · [Release signing](docs/SIGNING.md) ·
[Licences](docs/LICENSING.md)

## Licence

Foyarr is licensed under the [Apache License 2.0](LICENSE), see also [NOTICE](NOTICE).

It uses libraries under other licences, all of them compatible; the app lists each one with its
full text under Settings → "About and licences", and [docs/LICENSING.md](docs/LICENSING.md) explains them:

- The [Jellyfin SDK](https://github.com/jellyfin/jellyfin-sdk-kotlin) is licensed under the
  GNU LGPL 3.0. You may build Foyarr with a changed version of it: change the version in
  `gradle/libs.versions.toml` (or include your own build) and build as described above.
- SLF4J (MIT) and Bouncy Castle (MIT-style licence).
- The Albert Sans font, under the SIL Open Font License 1.1
  (`core/designsystem/src/main/assets/licenses/AlbertSans-OFL.txt`).
- TweetNaCl.js on the phone page, public domain (The Unlicense).
- Parts of OpenJDK's class library for older Android versions
  ([desugar_jdk_libs](https://github.com/google/desugar_jdk_libs)), under the GNU GPL 2.0 with the Classpath
  Exception, which lets programs under any licence use it.

Foyarr contains no GPL code beyond that.

This application uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise approved by
TMDB. Jellyfin, Android TV, Google TV, Fire TV, Cloudflare, Pangolin and NetBird are names of their owners.
