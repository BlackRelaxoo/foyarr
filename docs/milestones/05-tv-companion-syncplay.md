# Foyarr, milestone 5: remote control, the TV's search, SyncPlay, and Seerr through a plugin

Owner decisions of 2026-12-28. This milestone is **TV only**. Phone and tablet layouts, downloads,
Chromecast and "Continue on the TV" (C2) move to a later milestone; they are marked so in
`docs/PARITY.md` and `docs/IDEAS.md`, and nothing is dropped. Do not start them.

Milestone 4 is built but not confirmed on devices; its rules still apply.

## How to work

1. Read `CLAUDE.md`, `docs/PROGRESS.md`, `docs/PARITY.md` and `docs/IDEAS.md`.
2. Build the phases in order, without asking. One push per finished phase, after the full local check.
3. After each phase: PARITY, IDEAS, `docs/TESTING.md` and `docs/PROGRESS.md` are current, a new
   `0.5.0-alpha.n` is prepared (version, changelog, release notes), and the owner is told when to
   press the release button. Never start the release workflow.
4. Stop only where a phase needs a step from the owner. Known today: phase D needs a new repository.
5. Device test results from the owner come first at any time.
6. Check every endpoint against the real source (Jellyfin 12.x, Seerr). If something does not exist
   or behaves differently, take the closest alternative and write it down.
7. Reading GPL projects to understand a protocol is fine; copying their code is not.

## What matters most

- The proxy sign-in (Cloudflare Access, Pangolin) works for every new connection, the WebSocket too.
- Everything new is quiet: no new questions on the way to a film, nothing that takes the focus while
  somebody watches.
- A kids' profile can do nothing through a remote command, a group or a request that it could not do
  with the remote control in the hand.
- Logs never contain message texts, group names, titles, tokens, cookies or the server's host.

## The connection all phases share

The app has **no WebSocket yet** (`docs/AUDIT.md`), so phase A builds it, and phase C uses it too.

- One connection to the server in use, for the profile that is in, over the one `OkHttpClient`.
- OkHttp runs no network interceptors for a WebSocket. There Foyarr adds the proxy's headers and
  Jellyfin's sign-in and notices an expired proxy session, so the connection has to do all three
  itself, follow no redirect (it would hand the proxy's headers to another host), and send its headers
  only to the server's own host.
- The Jellyfin SDK's own socket is not used: it keeps only the latest message, so two that arrive
  together can lose one or change places.
- Messages arrive complete and in order. Keep-alive as the server asks for it. After a break it
  connects again, first quickly, then less often; at once when the server answers again.
- An expired proxy session leads to "Sign in once more" like every other request, and afterwards the
  connection is back.
- Open while a profile is in and the app is on the screen, or while music plays on in the background.
  Closed on "Who's watching?", so nobody can control a TV nobody is signed in on.

## Phase A: remote control from the Jellyfin dashboard

Parity: the official app can be controlled from the dashboard and from other Jellyfin apps.

**Report.** After every connect Foyarr reports `SupportsMediaControl` and the commands it really
handles, no others: `Play`, `PlayState`, `PlayNext`, `DisplayMessage`, `DisplayContent`,
`SetAudioStreamIndex`, `SetSubtitleStreamIndex`, `SendString`, and the volume commands on a TV whose
volume apps may change. Media types: video, and audio where the profile may use music.

| Command | What happens |
|---|---|
| Play, pause, play/pause | The film, the channel or the music. "Still watching?" on the screen counts play as "Keep watching" |
| Stop | The player closes, as with Back; the position is kept |
| Seek, back, forward | To the position; back and forward by the length set in the settings |
| Next, previous | Episode, chapter of a film, intro, channel, song: the same as the buttons in the player |
| Audio track, subtitles, subtitles off | As chosen in the player, remembered for the series too |
| Play now, shuffled, next, last | Films, episodes, series, music, a channel. "Next" and "last" join what plays; with nothing playing they start |
| Show a title | Opens its page; ignored while something fills the screen |
| Type text | Into the field with the focus, otherwise a search |
| Louder, quieter, mute | The TV's own volume |
| Send message | A quiet notice at the top |

**The notice.** At the top centre, over everything, also over a film: the header small and grey, the
text below in white, on dark, without a picture or a button. It never takes the focus and no key
closes it, so nothing a person presses is lost. It stays as long as the sender says (at least 2
seconds, at most 5 minutes); without a time long enough to read, 6 to 20 seconds. Several come one
after the other. A screen reader reads it. The server's own header "Message from Server" is shown in
the app's language: "Message from the server" / "Nachricht vom Server".

**Kids' profiles:** no music, no channels, no photos through "Play"; no command ever brings up the
question for an adult's PIN.

**Tests:** every command against the fake server through a real WebSocket, during a film, during music
and with nothing playing; the message during a film; behind Cloudflare Access and Pangolin with
cookies and with service headers; an expired proxy session; a redirect gets no headers; a server that
goes away and comes back; a profile change; two messages at the same moment; a kids' profile.

## Phase B: the TV's own search

A title opened from the TV's search shows **"Who's watching?" first**, with the PIN where the profile
has one, and then the title in the chosen profile, also when that is another profile than last time.

- Always, also with one profile and with every setting of "When the app starts".
- The hint on the picker names what waits: "Then: <title>" / "Danach: <Titel>" when the name is known.
- The title opens on its page. Back leads to that profile's home.
- Back on the picker, or no choice, forgets the title. It is not opened later by surprise.
- A profile on another server than the title's, or one that may not see it: the home screen with
  "This title is not available for <name>." / "Dieser Titel ist für <Name> nicht verfügbar."
- A search text handed over by the TV follows the same way into the app's search.
- In a kids' profile the others stay behind an adult's PIN, as on the picker of C7.
- An expired proxy session in between: sign in once more, then on with the title.

**Google TV and Fire TV** search only the catalogues of their partners and never ask Foyarr. There the
way into the app does not exist, whatever Foyarr does; the code is the same and can be tried with adb.

**Tests:** picker, PIN, another profile, another server, a hidden title, Back, a kids' profile, an
expired proxy session, the app closed, open and in the middle of a film.

## Phase C: SyncPlay, for the household

Several TVs (or a phone with an official app) play the same thing at the same moment. Name in the app:
**"Watch together" / "Gemeinsam schauen"**.

- **Household only.** Watching across homes stays decided against (`docs/IDEAS.md`): no invitations,
  no chat, no tuning for slow lines. Jellyfin itself does not tell homes apart, and behind a proxy
  Foyarr cannot either, so nothing is locked; it is simply not offered, described or tested.
- **Where:** an entry of its own at the bottom of the rail, above Settings, and "More" in the player.
  Only when Jellyfin allows this user to use SyncPlay; "New group" only when it allows creating one.
  (Planned was "the profile's menu in the rail", but the rail has no such menu.)
- **Not in a kids' profile:** the others in the group would choose what plays there.
- **Without a group:** the groups that exist, each with its name and who is in it, and "New group". A
  new group is called "<name>'s group" / "Gruppe von <Name>"; nobody has to type.
- **In a group:** who is in it, what plays, "Leave group".
- **Playing:** whoever starts, pauses or seeks does it for everybody. Whoever joins starts where the
  others are. When one device has to load, the others wait: "Waiting for the others …".
- **In step:** the server's clock is measured, commands are carried out at the moment they name, small
  differences are made up without anybody noticing, larger ones with one jump.
- **In the player:** a small calm mark at the top, "Together · 3" / "Gemeinsam · 3". Short notices
  when somebody joins or leaves. No countdowns, no blinking.
- **Leaving:** Back out of the film asks once: "Leave the group" or "Stop for everybody". Leaving the
  profile or the app leaves the group.
- **What does not go together:** the sleep timer, "What did they say?" and the external player act on
  one device only; the brief's rule is that nothing one person sets for themselves stops the others.
  In a group there is one speed, no intros before a film, no automatic skipping (skipping skips for
  everybody, so it takes a key press), no "Still watching?" and no suggestion after a film. The next
  episode comes from the group's queue.
- **Compatible:** the same endpoints, messages and clock as the official clients, so a group may be mixed.

**Tests:** a fake server that keeps groups like Jellyfin 12's own code; two apps in one group; create,
join in the middle, leave, pause, seek, next episode, one device that loads, a broken connection, an
expired proxy session, no permission, a kids' profile, a title one member may not see.

## Phase D: Seerr through a server plugin

S1 to S6 in `docs/IDEAS.md`, which also holds the wording.

**The plugin** "Foyarr Companion" lives in its own public repository, `BlackRelaxoo/foyarr-companion`,
GPL-3.0, written from scratch for Jellyfin 12.x (no code from Jellyfin Enhanced or other plugins). A
session of its own builds it at the same time as this milestone (owner, 2026-12-28).

- **The contract between app and plugin is `docs/API.md` in that repository.** It is read from here,
  never changed from here, and nothing else there is either.
- **This phase starts only when that file exists.** If it does not when the other phases are done:
  finish them, tell the owner, and stop.

What the plugin does, for orientation (the contract decides):

- Seerr's address and API key are entered only on the plugin's settings page and stay on the server.
- Endpoints for exactly what S1 to S6 and C5 need, under Jellyfin's own sign-in; the Jellyfin user is
  passed on to Seerr, so approvals and quotas count per person. Posters come through the plugin too.
- A plugin repository manifest on GitHub Pages, so the owner adds it in Jellyfin's dashboard and gets
  updates there.

**In this repository**, afterwards:

1. Detect the plugin through its capabilities endpoint and use it first. Without it the direct
   connection of C5 stays as fallback, with its own proxy settings as described in `docs/IDEAS.md`.
2. Build S1 to S5 on top, S6 through the plugin, and move C5 to the same source.
3. A kids' profile sees nothing of it.

As built (2026-12-28), beyond the wording in `docs/IDEAS.md`:

- **A title that is not here** opens on a page of its own (picture, facts, state, seasons) with "Request" in
  focus. Films can also be requested in the menu of a held OK, everywhere they show. A series asks which
  seasons, except where Seerr only takes whole series.
- **"Discover"** is a page behind a button on Home: "Trending but not here yet", "Coming soon" for films and
  series, "Popular on <service>" for the three largest services of the region.
- **"Your requests"** stands after "Next up" on Home while there are any, and can be hidden and moved. It asks
  again every minute only while something moves and the row is on the screen.
- **The notice** ("“Dune” is here now") comes at the top on every screen, also during a film, and takes no focus.
  Home offers the same as a button that plays it. A declined request is only told on Home.
- **Without the plugin** the direct connection does the same from Seerr's own answers; the screen for it takes
  two proxy headers of Seerr's own, or a sign-in with the phone.

**Tests:** a fake plugin that follows `docs/API.md` exactly, and a fake Seerr that answers like the
real one for the fallback; every status of S1; the
fallback; Seerr behind another proxy than Jellyfin; a person Seerr does not know.

## What cannot be tested without the owner

- Anything on a real TV: focus, notices over a real film, the TV's volume, how long the connection
  lives when the TV sleeps.
- A real Cloudflare Access and a real Pangolin with a WebSocket. The tests use the fake proxy.
- The TV's own search on a device; on Google TV and Fire TV there is none for Foyarr.
- SyncPlay with an official client in the group, and how well two real TVs stay together.
- The plugin on a real server, and a real Seerr with Radarr and Sonarr.
- The screen readers.

## At the end

Report what works and how it was tested, what only the owner can test, every decision taken on the
way, the PARITY and IDEAS status, and the three biggest risks for the next milestone. Do not start the
phone and tablet milestone.
