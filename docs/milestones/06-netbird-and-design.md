# Foyarr, milestone 6: NetBird as a third proxy, then design polish on the TV

Owner decisions of 2026-12-29 and 2026-12-30. **TV only.** Versions `0.6.0-alpha.n`.

Milestones 1 to 5 are built but not confirmed on devices; their rules still apply.

## How to work

1. Read `CLAUDE.md`, `docs/PROGRESS.md`, `docs/PARITY.md` and `docs/IDEAS.md`.
2. Build the phases in order, without asking. One push per finished phase, after the full local check.
3. After each phase: PARITY, IDEAS, `docs/TESTING.md` and `docs/PROGRESS.md` are current, a new
   `0.6.0-alpha.n` is prepared (version, changelog, release notes), and the owner is told when to
   press the release button. Never start the release workflow.
4. Device test results from the owner come first at any time.
5. **Do not start milestone 7** (phone and tablet).

## Phase A: NetBird, next to Cloudflare Access and Pangolin

Owner priority 2: it must work for every feature, including images, video, subtitles, WebSocket, SyncPlay,
remote control, the invitation link and Seerr's direct connection.

**Main case (owner, 2026-12-30).** A tester, the owner's colleague, runs Jellyfin behind the **NetBird Reverse
Proxy** with a sign-in in front, used the way the owner uses Pangolin, and will test it on their own server.
That case is built and tested first and most thoroughly.

### Sign-in methods

- **SSO** through the configured identity provider. Tested at least with NetBird's own built-in one, and with
  typical external OIDC providers: Authentik, Keycloak, Zitadel, Google and Microsoft.
- **Password.**
- **PIN.**
- **Header authentication:** the alternative with a token per device. The admin enters the header's name and
  value once; they are stored encrypted and sent with every request through the one network layer.

Signing in works with the phone (QR code, as for the other proxies) and directly on the TV. Cookies are read
and kept like the others'. When the session ends there is a clear message and a new sign-in. Nothing of it is
ever logged.

### What NetBird does

Read in NetBird's public documentation and source on 2026-12-30 (the proxy is AGPL-3.0: read, never copied).

- Without a session, a service with SSO only answers `302` to the identity provider. With a password, a PIN or
  several methods it answers `401` with its own sign-in page, **on the service's own address**, drawn by
  JavaScript with its files under `/__netbird__/`.
- A successful sign-in sets the cookie `nb_session` for that one service. It always ends after **24 hours**;
  an admin cannot make it longer. For a TV the header is therefore the comfortable way, and the app says so.
- Five wrong passwords or PINs block the sender for some minutes (`429` with `Retry-After`).
- The header is checked with every request and gives no cookie. A wrong one is answered with a plain `401`,
  which must not be taken for Jellyfin's own "signed out".
- **`Authorization` cannot be used as the header's name.** NetBird offers it as "Basic Auth" and "Bearer", but
  then takes the header away before Jellyfin sees it, and Jellyfin needs it for its own sign-in. Foyarr
  refuses the name with an explanation; the admin chooses "Custom Header" with a name of their own.
- After SSO, NetBird can still refuse a person (not in the group, waiting for approval, blocked): its page
  "Access Denied" becomes a clear message.

### NetBird-Only access

The TV itself would run the NetBird client. Only documented, in the README and in the sign-in help: whether
NetBird has a client for Android TV and Fire TV. An address that can only be reached inside NetBird gets a
clear message instead of "not found".

### Tests

A fake NetBird proxy modelled on the documented behaviour and the source, for each method, for expiry and for
every kind of request. The checks for the other two proxies are never weakened. `docs/TESTING.md` gets steps
for the colleague, short and in plain words, so the owner can send them on.

## Phase B: title logos instead of text

Where Jellyfin has a Logo image for a film or a series (or for the series an episode belongs to), it is shown
instead of the written title: on the large picture at the top of Home, on the details page, on the pause
screen, the screensaver and the credits card.

- The written title stays for screen readers.
- The written title comes back when there is no logo, when it does not load, or when it cannot be read on the
  background: check the contrast, and add a soft shadow or fall back.
- Size limits so that wide and tall logos both look right.

## Phase C: colour from the film

When the focus rests (the existing 130 ms rule), the background takes on a soft tint of the main colour of the
focused title's picture: a large, very dark gradient behind the content, crossfaded smoothly.

- It never changes the accent: focus stays white, active and progress stay champagne. It never lowers the
  contrast of text below the rules in `docs/IDEAS.md`, and stays near black.
- The colour is computed off the main thread and kept per picture.
- "Reduce motion": it changes without a crossfade. Low-power mode (W22) and kids' profiles: plain black.
- A setting "Colour from the film", on by default.
- The speed on the STRONG box is not measured unless the owner asks for the benchmark; say so.

## Phase D: Foyarr's own profile pictures

- About 24 original avatars in Foyarr's style: black background, light `#F4ECDF` and champagne `#D6B98A`,
  simple shapes, for example a film reel, a popcorn box, a moon, a fox, a mountain, a wave. Drawn from scratch
  as vectors by a script in `tools/`: no stock art, no characters from films or games, nothing copyrighted.
  Plus a few calm colour variants.
- About a third are funny, with a wink, in the same simple style (owner, 2026-12-30): for example a pig with
  a cigar, a cat with sunglasses, a sloth holding a remote, a raccoon with popcorn, an owl in a bathrobe, a
  dog in 3D glasses.
- Kids' profiles get a few friendlier ones of their own, some of them funny. They never get the ones with
  cigars or anything similar.
- Chosen when adding or editing a profile. Saved as the person's Jellyfin user image, so other clients show it
  too; if the server does not allow it, only on this device.
- Existing Jellyfin pictures stay until someone picks a new one.
- The pictures are in `docs/design`.

## Recorded for later, not built

- **Milestone 7, phone and tablet, Android only:** the same look as on the TV (black, champagne, Netflix-like
  rows), a bar at the bottom instead of the rail; downloads for watching offline, also through Cloudflare
  Access, Pangolin and NetBird; Chromecast (open question: a Chromecast cannot sign in to a proxy itself);
  "Continue on the TV" (C2); the phone as a remote inside the app, in addition to the web page of C1.
- **iPhone and iPad:** a later milestone of its own.

Both are in `docs/IDEAS.md` and `docs/PARITY.md`.

## What cannot be tested without the owner

- A real NetBird, a real identity provider behind it, and everything on a real TV.
- How the tint and the logos look on a real screen, and how fast they are on the STRONG box.
- Saving a profile picture on the owner's server, and seeing it in another client.

## At the end

Report what works and how it was tested, what only the owner or the colleague can test, the decisions taken on
the way, and the state of PARITY and IDEAS. Do not start milestone 7.
