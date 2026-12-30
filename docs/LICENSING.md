# Licences

**State:** Apache-2.0 confirmed by the owner (2026-12-21); `LICENSE` holds the text. The owner's
rule: everything must be 100 % legal.

## Foyarr's own code: Apache License 2.0

Why Apache-2.0:

- Almost every library Foyarr uses is Apache-2.0 already (AndroidX, Compose, Media3, OkHttp, Coil,
  kotlinx, Guava, ZXing); the app then has one licence with its libraries.
- It is permissive, so anyone may build on Foyarr, and it contains an explicit patent grant that
  MIT and BSD lack.
- It can be combined with the one LGPL library (the Jellyfin SDK), see below. Apache-2.0 code may
  also be used in GPL-3.0 projects, so nothing Foyarr does closes that door.

## Every library in the APK

From the build's own licence list (`licences.json`, read from the libraries' POM files at build
time; the build fails if a library names no licence), plus the files bundled by hand. Compared again
with a release build on 2026-12-27:

| Licence | What | Compatible with Apache-2.0 for Foyarr | What Foyarr must do |
|---|---|---|---|
| Apache-2.0 | 48 groups: AndroidX (incl. Compose, Compose for TV, Media3), Kotlin and kotlinx, OkHttp, Okio, Coil, Guava, ZXing, Accompanist, kotlin-logging, JSpecify | yes, the same licence | ship the licence text (done, Settings → Licences); keep any NOTICE files (none of the libraries ships one; checked in the APK) |
| LGPL-3.0 | Jellyfin SDK (`org.jellyfin.sdk`, 1.9.4) | yes, as a library Foyarr uses, under the conditions in the next section | see next section |
| MIT | SLF4J API (`org.slf4j`, logging facade the SDK uses) | yes | keep its copyright line and text (done) |
| Bouncy Castle Licence (MIT style) | `org.bouncycastle` | yes | keep its copyright line and text (done) |
| GPL-2.0 **with the Classpath Exception** | `com.android.tools:desugar_jdk_libs` 2.1.5: OpenJDK's `java.time` and the like for Android 7.1, put into the APK by Google's build tools | yes, because of the exception: see "Java's library for older Androids" | ship the licence text and link the source (done since 0.4.0-alpha.8) |
| SIL Open Font License 1.1 | Albert Sans, the app's font, and the logo: its letters are drawn from Albert Sans SemiBold as vector paths (`tools/logo/make-logo.py`) | yes; the OFL does not restrict pictures made with a font, and the OFL allows bundling the font with any software | keep the OFL text with the font (done); the font may not be sold on its own |
| The Unlicense (public domain) | TweetNaCl.js, on the phone page | yes | nothing; the text is shipped anyway |
| Foyarr's own (Apache-2.0) | The sound check's test sounds (`assets/soundcheck/*.mka`): a tone made by `tools/soundcheck/make-sounds.sh` and encoded with FFmpeg's own encoders | yes | nothing: FFmpeg's licence covers FFmpeg, not what it makes; no FFmpeg code is in the app. The files are data, no encoder or decoder ships with them |
| Foyarr's own (Apache-2.0) | The profile pictures (`AvatarPaths.kt`, `docs/design/avatars`), drawn from plain shapes by `tools/avatars/make-avatars.py`; no stock art and nobody's characters | yes | nothing |
| TMDB's logo (a trademark of TMDB, no licence) | `drawable/tmdb.xml`, unchanged, only in About | not part of Foyarr's Apache-2.0 code | see "TMDB" below |
| GPL without an exception | **none.** The text of the GPL-3.0 is bundled only because the LGPL-3.0 is written as additions to it | — | — |

FFmpeg audio (Jellyfin's `media3-ffmpeg-decoder`, GPL-3.0) is left out for good (owner,
2026-12-21): it has no exception that would allow it. The server converts audio the device cannot play.

Debug builds also contain LeakCanary (`com.squareup.leakcanary`, Apache-2.0), which looks for
screens that stay in memory. It is not in any release, so the app's licence screen does not list it.

## Java's library for older Androids (GPL-2.0 with the Classpath Exception)

Found on 2026-12-27, while preparing the public repository: it has been in the APK since milestone 1, but
was missing on this page and in the app's licence list, because the build tools add it by themselves and it
is no dependency of the usual kind.

- **What it is:** Android 7.1 lacks parts of Java's standard library that the Jellyfin SDK needs
  (`java.time`). Google's build tools copy the used parts of `desugar_jdk_libs`, a piece of OpenJDK, into
  the APK. Every app that supports Android 7 and uses these classes contains it.
- **Why it is allowed:** its Classpath Exception says that a program may use the library and be given to
  others "under terms of your choice". So it does not reach Foyarr's own code, and the rule "no GPL code"
  keeps its purpose: nothing in the app forces another licence on Foyarr.
- **What Foyarr does:** Settings → "About and licences" lists it with the full text and the link to its
  source (`github.com/google/desugar_jdk_libs`). Foyarr does not change the library.
- **Doing without it** would mean Android 8 as the oldest version, and the Fire TV Stick 4K of the 1st
  generation would be out.

## The Jellyfin SDK and the LGPL-3.0

The LGPL lets a program under any licence use the library, if the person who gets the app can
change the library and use the app with their changed version. For an Android app, which puts
the library's classes into the APK, that means:

1. **Say that the library is used and under which licence, and ship the LGPL and GPL texts.**
   Done: Settings → Licences lists the SDK with both texts.
2. **Make the library's source available.** The SDK's source is public
   (`github.com/jellyfin/jellyfin-sdk-kotlin`, tag `v1.9.4`). Done: the licences screen names
   the exact version and links to that tag; the README links the SDK.
3. **Let people relink with a changed library.** Foyarr's own source, with the build files, will be
   public under Apache-2.0, so anyone can build the APK with a changed SDK. This meets the LGPL's
   "Corresponding Application Code" without a separate offer. While the repository is private,
   APKs given to others would not meet it. **Owner's decision (2026-12-21):** APKs go to people
   outside the household only once the source is public; it is published as a fresh repository
   without the old history (`docs/PUBLISHING.md`). The licences screen's link to Foyarr's source
   (`Licences.FOYARR_SOURCE`) points at that repository.
4. **Do not forbid reverse engineering for debugging such changes.** Apache-2.0 forbids nothing of
   the kind; Foyarr adds no other terms.
5. **R8 shrinking** renames and removes classes, also the SDK's. The LGPL allows this, because the
   relinking route is the build from source (point 3), not swapping a file in the APK. Release
   builds keep the R8 mapping file with each release (`foyarr-<version>-mapping.txt.gz`, attached
   by the release workflow), so a crash in SDK code can still be read.

Nothing in the SDK's licence touches Foyarr's own code: it stays Apache-2.0.

## TMDB (since 0.4.0-alpha.6)

The Top 10 from the trends, the search for new titles and "Discover" use data and posters of TMDB, always
through Seerr (since 0.5.0-alpha.4 also through the plugin): the app holds no TMDB key and never talks to TMDB. TMDB's terms (`themoviedb.org/api-terms-of-use`,
`developer.themoviedb.org/docs/faq`) ask everyone who uses its data to show its logo, less prominent
than the app's own, and a notice in their words. Both are in Settings → About and licences:

> This application uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise approved
> by TMDB.

- The notice stays in English in every language: it is TMDB's wording.
- **JustWatch** (since 0.5.0-alpha.4): the rows "Popular on …" use TMDB's list of streaming services, which comes
  from JustWatch. TMDB asks to name JustWatch as the source; it stands next to the notice, under "About and
  licences". The names of the services are shown as plain text, never their logos.
- The terms allow non-commercial use for free; **selling Foyarr would need an agreement with TMDB**.
- **Checked on 2026-12-27** against TMDB's FAQ (`developer.themoviedb.org/docs/faq`), read from the source.
  What it asks for, and how Foyarr does it:

  | TMDB's FAQ | Foyarr |
  |---|---|
  | A TMDB logo and a notice in the "About" or "Credits" section | Settings → "About and licences" |
  | The logo less prominent than the app's own | 32 dp high, under Foyarr's larger wordmark |
  | Not modified in colour or proportions, not flipped or rotated | drawn as it is; until 0.4.0-alpha.7 it was 1 % too narrow, corrected |
  | "This product uses the TMDB API but is not endorsed or certified by TMDB." | the longer sentence above, which says the same and more. It follows the template in the API terms, known from a web search only |

- **Still open, one minute in a browser:** the terms and the page with the official logos
  (`themoviedb.org/about/logos-attribution`) let no programs in. Compare the logo there once by eye with the
  one in the app, a gradient from green to blue in three rows.

## The Jellyfin plugin "Foyarr Companion": GPL-3.0

Checked on 2026-12-24 for milestone 5 (`docs/IDEAS.md`, "C5 extended"). The plugin is built in its own
repository, `BlackRelaxoo/foyarr-companion` (GPL-3.0-only); Foyarr's side was written from its description of the
endpoints (`docs/API.md` there), and no code was taken from it. This is a reading of the licences, not legal
advice.

- **What a plugin builds on:** the packages `Jellyfin.Controller` and `Jellyfin.Model`. Their NuGet
  metadata names `GPL-3.0-only` (version 12.4.0, read from `api.nuget.org`).
- **Result:** the plugin links these libraries and runs inside the Jellyfin server, so the built
  plugin can only be given to others under GPL-3.0, with its source. Its source files could carry a
  compatible permissive licence, but the DLL would be GPL-3.0 all the same. **Simplest and clearest:
  the plugin's repository gets GPL-3.0 as a whole.**
- **Foyarr stays Apache-2.0.** The app and the plugin are separate programs that talk over HTTP. The
  app contains no plugin code and no Jellyfin server library.
- **Rules that keep it so:** the plugin lives in its own repository; no code moves from the plugin
  into Foyarr, not even small data classes (both sides write their own from the described
  endpoints); the plugin's DLL is never put into the APK. The other direction is allowed:
  Apache-2.0 code may be used in a GPL-3.0 project.
- **Other plugins:** no code from existing ones such as Jellyfin Enhanced, whatever their licence.
- **To check when building:** the licences of any other library the plugin uses must be compatible
  with GPL-3.0.

## Files that are only in the repository, not in the app

| What | Where it comes from | Licence |
|---|---|---|
| Gradle Wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/`) | Gradle | Apache-2.0 |
| Trickplay pictures (`app/src/test/resources/trickplay/`) | "Night of the Living Dead" (1968), read from Jellyfin's public demo server | public domain: the film was published without a copyright notice |
| Test clips (`app/src/androidTest/assets/media/`, `testing/fake-proxy/.../media/talk.mkv`) | Made with FFmpeg: its test pictures and tones, silence, and made-up subtitles | Foyarr's own |
| Encryption test values (`tweetnacl-vectors.json`) | calculated with TweetNaCl.js | Foyarr's own |
| Design pictures and screenshots (`docs/`) | Foyarr itself; every title, name and address in them is made up | Foyarr's own |

`NOTICE` names what is in the repository by others. `LICENSE` is the unchanged text of the Apache License
2.0 (compared by checksum with the published one, 2026-12-27).

## Done on confirmation (2026-12-21)

1. `LICENSE` with the Apache-2.0 text; no headers in source files (not required).
2. Foyarr itself first on the licences screen (Apache-2.0, source link); the SDK's version and
   source link next to its entry.
3. The R8 mapping file goes with every release.
4. README and CLAUDE.md name the licence.
