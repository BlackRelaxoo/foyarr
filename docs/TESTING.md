# Device test for milestone 1

One pass through everything milestone 1 does, on the real devices: the TCL TV, the Fire TV, an
iPhone and an Android phone. About 20 minutes once the APK is installed. Do the steps in order;
each one builds on the one before.

Everything here is **untested on device** until you have done this pass. What was tested without
devices, and how, is in `docs/PROGRESS.md` under "Tests that replace device tests".

## Before you start (not counted)

- **APK:** GitHub → Actions → "Debug APK" → "Run workflow" on `main`. The APK is kept for 3 days.
  Install it on both TVs, for example with `adb install foyarr-debug-….apk` (developer options and
  network debugging on). It installs as "Foyarr" with the ID `io.github.blackrelaxoo.foyarr.debug`.
- **Server:** two Jellyfin users that may sign in; one of them with Quick Connect allowed. One
  H.264 film and one HEVC film (ideally a 4K HDR one), neither watched yet by either user.
- **Proxy:** your Cloudflare Access application in front of Jellyfin. For step 17, set its
  session duration short (for example 15 minutes) or be ready to revoke your session in the
  Cloudflare Zero Trust dashboard.
- Write down the results of steps 9, 12 and 15; they help most for milestone 2.

## Checklist

| # | Device | Do this | Expected |
|---|---|---|---|
| 1 | TCL | Open Foyarr from the home screen. | Black screen "Mit dem Handy anmelden" (or English, following the TV language), three steps, QR code on a white card. The focus frame sits on "Mit der Fernbedienung eingeben". Nothing jumps while it appears. |
| 2 | iPhone | Scan the QR code with the camera and open the link. | The phone page opens in Safari in German, fits the width (no sideways scrolling). The TV says the phone is connected. |
| 3 | iPhone | Type the server address and continue. | The TV checks the server. With Cloudflare Access the phone asks for your email address. A wrong address gives a clear message on the phone, not a hang. |
| 4 | iPhone | Enter your email. Then type a **wrong** code from the email, then the right one. | Wrong code: the phone says so and lets you try again, the TV keeps waiting. Right code: the TV shows "Fertig", then the phone asks for the Jellyfin sign-in. |
| 5 | iPhone | Enter user 1 with a **wrong** password, then the right one. | Wrong password: message on the phone. Right one: the TV shows the profile was added, then "Wer schaut?" with that profile focused. |
| 6 | TCL + Android phone | Choose the "+" tile. Scan the new QR code with the Android phone (Chrome). Choose Quick Connect and approve the code in another Jellyfin app as user 2. | The phone page works the same in Chrome. No proxy sign-in is asked again. After approval the second profile appears on "Wer schaut?" and is focused. |
| 7 | TCL | Hold OK on profile 2 (or press the menu key) → "PIN festlegen", enter 1234 twice. | Back on "Wer schaut?", profile 2 shows a lock and "Mit PIN geschützt". |
| 8 | TCL | Choose profile 2 and type a wrong PIN 5 times, then wait and type 1234. | After 5 wrong tries the screen says how long to wait (30 s) and counts down. Then 1234 opens the film grid. |
| 9 | TCL | Choose the H.264 film. Once the picture is there: Down, "Mehr" → "Wiedergabe-Info" (or the Info key). | Picture within about 2 seconds. Info panel: "Direkt", H.264 with the size, bitrate, "Erstes Bild" with a time. **Write down that time.** |
| 10 | TCL | OK, OK, Right three times, Left once, then Back. | OK pauses and plays (bar stays while paused), each Right/Left jumps 10 s. Back closes the info first if it is open, then returns to the grid with this film focused and a progress bar under it. |
| 11 | TCL | Choose the same film again. | It continues where you stopped (within a few seconds). |
| 12 | TCL | Back, choose the HEVC film, "Mehr" → "Wiedergabe-Info". | Plays. Info says "Direkt" (HEVC decoded by the TV) or "Wird umgewandelt" with a reason. **Write down which, and the reason.** For a 4K HDR file check that colours look right, not washed out. |
| 13 | TCL | While it plays, press Home. Open Foyarr again. | The film stops (no sound in the background). Foyarr opens on the grid, not in the player; the film shows its new position. In Jellyfin web, "Weiterschauen" shows the film at that time for user 2 only. |
| 14 | TCL | Back to "Wer schaut?" and move between the profiles. | The background shows what profile 1 watched last; for locked profile 2 there is no artwork and no title. |
| 15 | TCL | Hold OK on profile 1 → "Diagnose". | App version, device, Android version, server version, proxy "Cloudflare Access", a "Wiedergabe" line (codecs, HDR, audio), last errors without addresses or emails. **Take a photo of this screen.** |
| 16 | TCL + iPhone | Choose "+", scan the code, tap "Protokoll für den Support herunterladen" on the phone, then cancel on the TV. | A text file downloads. It contains no email address, no server address, no codes, no cookies or tokens. |
| 17 | TCL | Play a film. Let the Cloudflare session expire (or revoke it in the dashboard) and wait for the next request (at most 10 seconds). | Playback pauses and "Einmal neu anmelden" shows the film's title and the time. After signing in again with the phone, the film continues at that time. |
| 18 | Fire TV + Android phone | Install, open Foyarr and do steps 1 to 5 quickly with the Android phone (user 1). | Same as on the TCL. The Fire TV remote's Back, OK and menu key work everywhere; focus is never lost. |
| 19 | Fire TV | Play the H.264 and the HEVC film, open "Mehr" → "Wiedergabe-Info" in each, then Back. | Both play; note "Direkt" or the transcode reason and the "Erstes Bild" time for each. |
| 20 | Fire TV | Hold OK on the profile → "Profil entfernen" → confirm. Then hold OK on "+" → "Diagnose" → "Von diesem Server abmelden". | The profile disappears. Signing out returns to "Mit dem Handy anmelden"; opening the app again starts there too. |

## What to send back

- The three things written down (steps 9, 12, 19) and the photo from step 15.
- For anything that did not match: the step number, what you saw, and the log from step 16 taken
  right after it happened.

# Retest after the device test of 0.2.0-alpha.1

Fixes for what the owner found on an Android TV 4K box. Everything here is **untested on device**.

| # | Device | Do this | Expected |
|---|---|---|---|
| R1 | TV box | Play anything. Press Back once with the controls hidden, then once more. Also: open "Audio & Untertitel", then "Untertitel-Stil", press Back twice. | First Back while the controls show hides them; with the controls hidden, Back leaves the player at once. In the options, each Back goes one step back (Untertitel → Optionen → player). |
| R2 | TV box | "Wer schaut?": hold OK on a profile until the options open, then let go. | The options stay open with the focus on "PIN festlegen"; nothing is chosen by letting go. Right reaches "Profil entfernen" and "Diagnose". **Confirmed by the owner on 0.3.0-alpha.1 (2026-12-21).** |
| R3 | TV box | With a profile already there, choose "+", then "Mit der Fernbedienung eingeben". | "Bei Jellyfin anmelden" with user name and password; sign in with the on-screen keyboard. A wrong password says so. "Lieber Quick Connect nutzen" shows the code on the TV. Back returns to the QR code. |
| R4 | TV box | Play a film, press OK to pause or Right to seek. | Bottom right: "Endet um 21:43" next to the length; it moves while paused and follows the seek target and the speed. |
| R5 | TV box (Cloudflare) | Home screen: move through the rows for a minute, hold Right and Down. Then Diagnostics (hold OK on a profile). | Smoother than 0.2.0-alpha.1, pictures appear sooner. **Write down the "Tempo" lines from Diagnostics ("Startseite nach der Profilwahl", "Langsame Bilder beim Halten einer Richtungstaste")**, and the box's model and Android version. |

# Retest after the device test of 0.3.0-alpha.1

Fixes for what the owner found on the STRONG Leap-S3 4K (2026-12-21). Everything here is
**untested on device**. Do these first, then R1, R3, R4 and R5 above.

| # | Device | Do this | Expected |
|---|---|---|---|
| T1 | TV box (Cloudflare) | Sign in with a new profile (or choose an existing one) and wait for the home screen. | The rows appear (Continue watching, Recently added, the curated rows), as fast as the picker's picture. Diagnostics → "Startseite nach der Profilwahl" is a few seconds, not 50. The log has no `NetworkOnMainThreadException`. |
| T2 | TV box | Turn the Jellyfin server off (or pull its network cable), open Foyarr and choose a profile that was never opened on this box. | "Diese Seite konnte nicht geladen werden …" with "Erneut versuchen" focused under the menu. Turn the server on, press OK: the rows load. With some rows loaded before, they stay. |
| T3 | TV box, first start | Clear Foyarr's data in the Android settings (or hold OK on "+" and choose "Server hinzufügen"), then wait on the QR code screen. | "In deinem WLAN gefunden:" on the left under the steps, your server's name with the address Foyarr will use (for example `192.168.1.5:8096`). OK fills it in and goes on like a typed address; no "Verbindung abgelehnt". The QR code stays where it was. |
| T4 | TV box, first start | Look at the screen without a server found (another network, or before the answer arrives). | Title, steps, then "Mit der Fernbedienung eingeben", "Ich habe eine Einladung", "Erweitert", all readable, none cut off; the QR code and its hint on the right. |
| T5 | TV box | Install the APK from a file manager or Downloader. | The installer offers "Öffnen" and it starts Foyarr. The TV home screen and the app list show Foyarr once, not twice. |

# Sound check and "No sound?" (0.3.0-alpha.2)

New in `0.3.0-alpha.2`; do these after T1 to T5. Everything here is **untested on device**: the test
sounds were only checked on a computer (each format decodes and walks the speakers in order), and
nothing has been sent to a receiver or soundbar yet.

| # | Device | Do this | Expected |
|---|---|---|---|
| S1 | TV box + soundbar | Einstellungen → Erweiterte Wiedergabe → "Tontest". | One line per format the box reports (yours: Dolby Digital, Dolby Digital Plus, DTS, Dolby TrueHD), each "An den Receiver" or "Fernseher entschlüsselt", then a note on Atmos. |
| S2 | TV box + soundbar | OK on Dolby Digital. Listen, answer "Ja" or "Nein". Do the same for each format; use "Nochmal abspielen" if needed. | A tone walks front left, centre, front right, rear right, rear left, then a low tone on the subwoofer (6 seconds). The soundbar shows the format (or "unsupported" for DTS). "Nein" turns that format to "Fernseher entschlüsselt", and the focus moves to the next format. **Write down what the soundbar showed for each format and your answers.** |
| S3 | TV box + soundbar | After answering "Nein" for DTS, play a film with DTS sound. | Sound plays (the box decodes DTS itself). |
| S4 | TV box | Play a film whose sound you cannot hear (or any film), "Mehr" → "Kein Ton?". | Within a few seconds the film continues at the same place with sound; playback info says "Wird umgewandelt". The options now show "✓ Ton vom Server umgewandelt"; choosing it again goes back. The next episode keeps the converted sound; after leaving the player it is off again. |

# Retest after the device test of 0.3.0-alpha.2

Fixes for what the owner found on the STRONG Leap-S3 4K (2026-12-21). Everything here is
**untested on device**. Do these first; S1 to S4 above now expect what is written here.

| # | Device | Do this | Expected |
|---|---|---|---|
| U1 | TV box + soundbar | Einstellungen → Erweiterte Wiedergabe → "Tontest". Answer "Nein" for DTS (and for every format the soundbar shows as "unsupported"). | The DTS line now reads "Server wandelt um". Formats answered "Ja" read "An den Receiver". |
| U2 | TV box + soundbar | Play a film with DTS sound. After a few seconds open "Mehr" → "Wiedergabe-Info". | Sound plays, the soundbar shows Dolby Digital (or PCM if Dolby Digital was answered "Nein" too), never "unsupported". Playback info: "Wird umgewandelt", Ton "DTS 5.1 → Dolby Digital" (or "→ AAC" in stereo), Video without an arrow (the picture is not converted), Grund "Audiocodec nicht unterstützt". **Photo of the playback info please.** |
| U3 | TV box + soundbar | Erweiterte Wiedergabe: press OK on the DTS line several times. | It steps "An den Receiver" → "Fernseher entschlüsselt" → "Server wandelt um". "Fernseher entschlüsselt" only appears if the box has its own DTS decoder; Diagnostics → Wiedergabe lists the decoders. With "Fernseher entschlüsselt" a DTS film plays with sound and the soundbar shows PCM. |
| U4 | TV box + soundbar | Retest D9: "Tonausgabe: Stereo", play a film with Dolby sound; then "Nachtmodus". | The soundbar shows PCM (two channels for stereo) instead of Dolby. Both were sent as a bitstream in 0.3.0-alpha.2. |
| U5 | TV box | Home screen: look at the top menu. Press the Menu key (☰) on a row. Then hold OK on a title. | A gear sits left of the profile picture; OK on it opens Einstellungen. The Menu key opens Einstellungen from anywhere on the home screen. Holding OK still opens the title's menu. |
| U6 | TV box (Cloudflare) | "Wer schaut?" → hold OK on a profile → "Server entfernen". Read the text, then "Server entfernen". | The text names how many profiles are signed out and what is deleted. With only this server, the first-start screen follows. Add the server again with its Cloudflare link: Cloudflare asks you to sign in again (nothing was kept). In Jellyfin web → Dashboard → Devices the box's old sessions are gone. |
| U7 | TV box, two servers or a test server | Einstellungen → "Server" (now for every profile, not only admins) → "Diesen Server entfernen", OK, then OK again. | The line turns into "Zum Entfernen noch mal OK drücken"; the second OK removes the server and its profiles. Profiles of the other server stay. A locked profile asks its PIN first. |
| U8 | TV box | Diagnose → "App zurücksetzen", OK, read the text, OK again. Open Foyarr again. | The button turns into "Noch mal OK drücken, um alles zu löschen"; the second OK shows "Melde ab und lösche …", then Foyarr closes. Opened again it starts like a fresh install: first-start screen, default settings, no profiles. Locked profiles asked their PIN before. |

# Known quirks of devices

Not faults of Foyarr, nothing to report.

- **STRONG Leap-S3 4K, "done / open" screen after installing or updating:** the box's installer
  shows the generic Android icon and `io.github.blackrelaxoo.foyarr.FoyarrApplication` instead of
  the icon and "Foyarr". Before installing and on the home screen both are right. Checked in the
  release APK with `aapt dump badging` (2026-12-24): label "Foyarr" in every language, icons for
  160, 240, 320, 480 and 640 dpi and a banner. So the APK is right and nothing was changed.
  Checked again with the new adaptive icon of 0.4.0-alpha.3: still right.
- **Fire TV, Foyarr's tile on the home screen** (Fire TV Stick 4K 1st generation, Fire OS 6, owner,
  2026-12-26): the logo does not fill the tile, there is empty space left and right. Cosmetic, nothing
  was changed:
  - Which image: for an app that does not come from Amazon's Appstore, the one in the APK (answer of
    an Amazon employee in Amazon's developer forum, question 54987). For Appstore apps Amazon shows a
    wide picture of 1280 × 720 pixels that is uploaded with the app and is not in the APK. Several
    developers report that Fire OS 6 takes the **square** launcher icon (`android:icon`), ignores the
    banner, and puts the icon in the middle of a wide tile. That fits the empty space left and right:
    a wide banner in a square tile would leave it at the top and bottom.
  - Not certain: Amazon's documentation could only be read in excerpts through a search, and names no
    attribute for Fire OS 6.
  - Why it stays: only a wide picture as `android:icon` would fill the tile, and the TV boxes' round
    and square icons come from the same entry. Android has no way to give Fire TV an icon of its own
    in one APK; a picture only for Android 7.1 would change it on other TVs with Android 7.1 too.
  - It goes away by itself if Foyarr is ever in Amazon's Appstore.

# Hardening, new logo and accent colour (0.4.0-alpha.3 and alpha.4)

Everything here is **untested on device**. Install it **over** the version you have, do not
uninstall first: that is part of the test. X1 to X13 below are still open as well.

0.4.0-alpha.4 changes the start and the scrolling of the home screen: do Y4, Y5 and Y13 with that
version, also if you did them with alpha.3.

| # | Device | Do this | Expected |
|---|---|---|---|
| Y1 | TV box | Install over the old version and open Foyarr. | Everybody is still signed in, on every server, with the same settings and PINs. (How sign-ins are stored was changed.) |
| Y2 | TV box | Look at Foyarr on the TV's home screen and in the app list. | A **round** icon, black to the edge with "fr" in the middle: no gaps at the top, bottom, left or right, no white ring. Where the TV shows wide tiles: "foyarr" on black. |
| Y3 | Fire TV | Look at Foyarr on the home screen and under "Meine Apps". | The logo on black, sharp, nothing cut off. Empty space left and right of it is known, see "Known quirks of devices". |
| Y4 | TV box, Fire TV | Close Foyarr completely (Android settings → Apps → stop), then open it. | From the key press black with "foyarr" in the middle (from Android 12: "fr"), no white flash, no jump. It is gone as soon as there is something to see. **Write down whether it feels faster or slower than before.** |
| Y5 | TV box | Needs a start with nothing known yet: Diagnose → "App zurücksetzen", sign in again, and at "Wer schaut?" stop Foyarr in Android's settings. Turn the server off, open Foyarr. | "foyarr"; after a second the "rr" slowly fades and brightens. Links still opens the menu on the left. With "Bewegung reduzieren" the "rr" stays lit. |
| Y6 | TV box | Move through the home screen, a series, the menu on the left, a film with its controls, "Audio & Untertitel", the end of an episode. | The frame of the focus is always **white**. Champagne: progress bars, the number of new episodes, a small bar beside the active entry of the menu, the timeline, the check mark of the chosen track, the ring that runs down with "Nächste Folge". No yellow or orange anywhere. |
| Y7 | TV box | Open a film page or "Filme" on a slow connection. | A thin champagne line runs along the top edge until everything is there. The grey tiles stay grey. |
| Y8 | TV box | Einstellungen: look at lines that are on. Enter a PIN. Then "Akzentfarbe". | "An" and the filled dots are champagne. "Akzentfarbe" offers Champagner, Grün, Lila and Blau. |
| Y9 | TV box + phone | "+" → sign in with the phone, once through Cloudflare or Pangolin and once on the home network. | Works as before. "foyarr" stands above the code, and a champagne check mark follows when it is done, on the TV and on the phone. |
| Y10 | TV box + phone | On the phone, type a wrong code from the TV several times. | After 5 wrong tries the TV shows a new code. After the next 5 there is another one, and the phone has to wait a moment before it can go on; the wait grows with every round. |
| Y11 | TV box (Cloudflare or Pangolin) | Restart Jellyfin and use Foyarr meanwhile. | "… ist nicht erreichbar", and it comes back by itself. **No** "Einmal neu anmelden" while the server restarts. |
| Y12 | TV box | Play a large 4K film to the end, also with "Erweiterte Wiedergabe" → "Vorausladen: Viel mehr". | No closing, no stutter that was not there before. |
| Y13 | TV box | Open and close the menu on the left, then hold Down through the home screen. | Smoother than in 0.4.0-alpha.2. Diagnose → write down the "Tempo" lines. |

# Jellyfin behind NetBird (from 0.6.0-alpha.1)

For a tester whose Jellyfin is behind the **NetBird Reverse Proxy** with a sign-in in front. Foyarr was only tried
with a copy of NetBird's answers and with NetBird's own sign-in page on a computer, **never with a real NetBird and
never on a TV**. What you see on your server therefore counts more than anything written here.

You need: a TV box or stick with Foyarr 0.6.0-alpha.1 or newer, a phone in the same network, and the address you
type in the browser for Jellyfin. Buttons are written in English and (in brackets) in German.

| # | Do this | You should see |
|---|---|---|
| NB1 | Open Foyarr. Scan the code on the TV with your phone. Type Jellyfin's address. | The phone asks for what NetBird asks for in the browser: password, PIN, or your account. |
| NB2 | Type something **wrong** once, then the right thing. | The phone says it was wrong and asks again. Then it asks for your Jellyfin name and password, and "Who's watching?" ("Wer schaut?") appears on the TV. |
| NB3 | Look at the home screen, open a film, play it, turn subtitles on. | Pictures, film and subtitles all appear. |
| NB4 | In Jellyfin's dashboard on a computer, find the TV under "Active devices" and send it a message or press pause. | It arrives on the TV within a second or two. |
| NB5 | Close Foyarr, switch the TV off and on, open Foyarr. | No new sign-in. |
| NB6 | **The next day** (more than 24 hours later) open Foyarr again. | "Sign in once more" ("Einmal neu anmelden") with a code. NetBird ends every sign-in after 24 hours. After scanning and typing you are back where you were. |
| NB7 | Do NB6 once **while a film is playing**: start it shortly before the 24 hours are over. | The film pauses and asks. After signing in it goes on at the same place. |
| NB8 | Settings of the sign-in: on the screen from NB6 choose "Enter with the remote" ("Mit der Fernbedienung eingeben") instead of the phone. | NetBird's own page opens on the TV and can be used with the remote. |

**Without signing in every day** (recommended for a TV):

| # | Do this | You should see |
|---|---|---|
| NB9 | In NetBird: your service → Authentication → Header → "Custom Header". Name `X-Foyarr-Token`, value: a long random text. Your other ways to sign in can stay on. | Saved. |
| NB10 | On the TV, on the screen from NB6 or when adding the server: "Advanced" ("Erweitert") → "NetBird". Enter the same value, then "Save and connect" ("Speichern und verbinden"). | Straight to "Who's watching?", without NetBird's page. It also stays that way the next day. |
| NB11 | Change one letter of the value on the TV. | A clear message that NetBird did not accept the header. (After five wrong tries NetBird blocks the TV for 15 minutes.) |

**Please send back:** which way of signing in your server uses (password, PIN, or SSO with which provider), the
numbers that did not work, what the TV and the phone showed (a photo helps, **without** address, codes and
passwords), and the log: sign-in screen on the TV → scan the code → "Download log" ("Log herunterladen") on the phone.

# Profile pictures (0.6.0-alpha.4)

Everything here is **untested on device**.

| # | Device | Do this | Expected |
|---|---|---|---|
| AV1 | any TV | "Who's watching?" → hold OK on a profile → "Choose a picture". | 24 pictures and 8 for kids; the focused one is shown large on the right. All of them are easy to recognise from the sofa. |
| AV2 | any TV | Choose one, then a colour. | It is on the profile's tile and in the rail at once. |
| AV3 | phone or computer | Open Jellyfin in the browser, or another Jellyfin app, with the same user. | The same picture there (reload the page if necessary). |
| AV4 | any TV | A profile with a photo from Jellyfin: open "Choose a picture", choose one, stop at the colours and press Back twice. | The line under the colours says that your picture in Jellyfin will be replaced. After Back the photo is still there. |
| AV5 | any TV | Add a new profile for a user without a picture. | Foyarr offers the pictures right away. "Not now" skips them. |
| AV6 | any TV | In Jellyfin's dashboard, take the user's right to change the own settings away ("Allow this user to manage their own preferences" or similar), then choose a picture. | It shows on this TV, and Foyarr says that the server does not allow more. |
| AV7 | any TV | A kids' profile → options → "Choose a picture". | The kids' pictures come first; no pig with a cigar and none of the other funny ones. |

# Colour from the film (0.6.0-alpha.3)

Everything here is **untested on device**, and the speed was not measured.

| # | Device | Do this | Expected |
|---|---|---|---|
| FC1 | any TV | Home: rest on a title with a colourful picture, then move to the next one and wait. | The lower part of the screen softly turns a very dark shade of the picture's main colour. It stays nearly black, and the focus frame stays white. |
| FC2 | STRONG box, Fire TV | Hold Right and Down for a while, then let go. | As smooth as before; the colour only comes when the focus rests. **Please say so if it got slower.** |
| FC3 | any TV, dark room | Look at the dark gradient from close up. | No clear stripes. **If there are, a photo helps.** |
| FC4 | any TV | Open the title, go back; open "Films A to Z" and move around. | The details page keeps the colour. The list takes it on too. |
| FC5 | any TV | Settings → "Reduce motion" on, then move on Home. | The colour changes at once, without fading. |
| FC6 | any TV | Settings → "Appearance" → "Colour from the film" off; then on again and "Smaller pictures" on. | Plain black both times. With "Smaller pictures" the line says why. |
| FC7 | any TV | A kids' profile. | Plain black. |

# Title logos (0.6.0-alpha.2)

Everything here is **untested on device**. Logos come from Jellyfin; a title without one keeps its written title.

| # | Device | Do this | Expected |
|---|---|---|---|
| LO1 | any TV | Home: move slowly through a row, then hold Right for a while and let go. | Titles with a logo show it instead of the written title, others show the written one. Nothing jumps, and it stays as smooth as before. |
| LO2 | any TV | Look at a very wide logo (one line) and at a tall one (an emblem, several lines). | Both look about equally large. None is cut off or touches the line below. |
| LO3 | any TV | Look for a title whose logo is black or very dark (in Jellyfin web you see it on the title's page). | Foyarr writes the title instead. **If a logo is hard to read, or a good one is missing, please send the title's name.** |
| LO4 | any TV | Open a film and a series. | The same logo above the buttons, in the same place; buttons do not move while it loads. |
| LO5 | any TV | Play an episode and pause for a while, until the pause screen comes. | The logo of the series, below it season, episode and its name. |
| LO6 | any TV | Wait for the screensaver, also at a bright picture. | The logo is readable on bright pictures too, with a soft dark shadow. |
| LO7 | any TV | Watch to the end credits of a film. | The card on the left starts with the film's logo or its name. |
| LO8 | TV with TalkBack or VoiceView | Go through Home and a details page. | The title is still spoken. |

# Requests through Seerr (from 0.5.0-alpha.4)

Everything here is **untested on device**, and Foyarr was never connected to a real Seerr. First install the plugin
"Foyarr Companion" in Jellyfin's dashboard and enter Seerr's address and key on its page, as its own
[README](https://github.com/BlackRelaxoo/foyarr-companion#readme) says; switch on "Enable Image Caching" in Seerr,
or there are no pictures. Then open Foyarr and visit the home screen **twice**: it looks for the plugin on the
first visit. AH14 to AH16 are the way without the plugin.

| # | Device | Do this | Expected |
|---|---|---|---|
| AH1 | TV, admin | Einstellungen → "Wünsche (Seerr)". | "Das Plugin Foyarr Companion … verbindet Foyarr mit Seerr" and "Seerr ist verbunden." No address, no key. |
| AH2 | TV | Search for a film you do not have, open it. | A page with picture, year and text, "Fehlt", and the focus on "Wünschen". |
| AH3 | TV | Press OK. | "Wartet auf Freigabe", or "Wird gesucht" if Seerr approves by itself. In Seerr the request is there, **under your own name**. |
| AH4 | TV | Go back to Start. | The row "Deine Wünsche" below "Als Nächstes", with your film. If it is not there yet: after the next visit of the home screen. |
| AH5 | TV | Request something Radarr finds, and leave the home screen open with that row on the screen. | "Wird geladen · 64 % · noch etwa 12 Min." with a champagne bar that grows by itself about once a minute, then "Wird vorbereitet", then "Bereit". **Write down if a state looks wrong or stays too long.** |
| AH6 | TV | Request a film that is only announced. | "Digital ab 12. März", or the cinema date, or "Noch kein Termin bekannt". Not "Wird gesucht". |
| AH7 | TV | Watch something else while a request arrives (up to ten minutes later). | At the top "„…“ ist jetzt da". The film goes on, the remote works as before, the notice goes by itself. |
| AH8 | TV | Then open Start. | A button "„…“ ist jetzt da: Abspielen"; OK plays it. Afterwards the button is gone. |
| AH9 | TV | Open a series of which some seasons are missing. | A line such as "Staffeln 1 und 2 da, Staffel 3 fehlt", and "Staffeln wünschen". Compare the numbers of episodes with Sonarr. |
| AH10 | TV | "Staffeln wünschen" → one season. | Only that one is requested, in Seerr too. |
| AH11 | TV | Start → "Entdecken". | "Gerade beliebt, aber noch nicht hier", "Demnächst: Filme", "Demnächst: Serien", "Beliebt bei …" for services of your country. Nothing you already have in the first row. Hold OK on a film: "Wünschen". |
| AH12 | TV | Start, "Filme" and "Serien", each twice: the Top 10. | As in AB3 and AB4, now without anything set up on the TV. |
| AH13 | TV, kids' profile; then a user Seerr does not know | Look at Start, the search and a series. | Kids: nothing of all this. The other: "Seerr kennt dich noch nicht …" when requesting. |
| AH14 | TV, admin, plugin switched off in the dashboard, Jellyfin restarted | Einstellungen → "Wünsche (Seerr)": address in the home network and the API key. | "Eingerichtet". AH2 to AH11 work the same. |
| AH15 | TV, admin, only if Seerr has a proxy of its own | Enter Seerr's outside address, and its service token below. | Works. A wrong token: "Der Proxy vor Seerr verlangt eine eigene Anmeldung …". |
| AH16 | TV and phone, the same | Without a service token: "Mit dem Handy anmelden", scan the code, sign in as in the browser. | "Fertig", and back in the settings the connection is checked at once. Jellyfin itself stays signed in. |

# Watching together (from 0.5.0-alpha.3)

Everything here is **untested on device**. On a computer it was tried with Jellyfin's web page in the group. You
need two screens: two TVs with Foyarr, or a TV and Jellyfin's web page in a browser (there SyncPlay is the icon
with the two people at the top right). Best with two different users. "Gemeinsam schauen" only appears when the
dashboard allows it (Users → the user → "SyncPlay access"; allowed by default) and after a visit of the home
screen.

| # | Device | Do this | Expected |
|---|---|---|---|
| AG1 | TV | Menu on the left → "Gemeinsam schauen" → "Neue Gruppe". | At the top "Die Gruppe ist bereit. Was du startest, läuft für alle darin." |
| AG2 | Second screen | Join the group "Gruppe von …". | On the TV: "<Name> schaut mit". |
| AG3 | TV | Start a film. | It opens on the other screen too, and both begin at the same moment. With the controls the TV shows "Gemeinsam · 2" at the top right. |
| AG4 | Both, side by side with sound | Listen for a minute. | No echo, or only a very small one. The picture does not jump, the voices do not sound changed. **Please write down what you hear;** this is the point a computer cannot test. |
| AG5 | Both in turn | Pause, play on, jump forward and back. | Always both, at the same place. |
| AG6 | Second screen | Leave the group, join it again in the middle of the film. | It starts where the TV is. Meanwhile the TV pauses for a moment; if it takes longer, "Warte auf die anderen …". |
| AG7 | TV | While it waits, press OK. | The film goes on without the slow one. |
| AG8 | TV | Start an episode in the group and jump to its end. | The next episode starts on both, without a countdown. |
| AG9 | TV | Back out of the film. | "Nicht mehr gemeinsam schauen?" with "Gruppe verlassen" (the other one watches on) and "Für alle beenden" (both are back, the group stays). |
| AG10 | TV | While a film plays alone: "Mehr" → "Gemeinsam schauen" → "Neue Gruppe". Join from the other screen. | The film goes on from where it is, for both. |
| AG11 | TV | In a group press Home, or switch the profile. | The TV leaves the group; the other one watches on. |
| AG12 | TV | In a group unplug the network cable for ten seconds. | It is back in the group by itself, if somebody else stayed in it. |
| AG13 | TV behind Cloudflare or Pangolin | AG1 to AG5. | The same. If "Es gibt keine dauerhafte Verbindung zum Server" appears, AE10 fails too: the proxy passes no WebSockets on. |
| AG14 | TV | Let the proxy's sign-in expire during a film, in a group and alone. | "Einmal neu anmelden", then the film goes on **where it was**. |
| AG15 | TV with a soundbar that gets Dolby or DTS unchanged | AG3 and AG4. | In step too, but small differences are made up with a short jump, at most every 30 seconds, instead of quietly. |

# The TV's own search (from 0.5.0-alpha.2)

Everything here is **untested on device**. Only classic Android TV asks apps in its search. On Google TV and
Fire TV the same can be tried with a computer and adb, with a title's id from the address in Jellyfin's web page
(the 32 letters and digits after `id=`):

```bash
adb shell am start -n io.github.blackrelaxoo.foyarr/.MainActivity -a android.intent.action.VIEW -d foyarr://item/ID
```

| # | Device | Do this | Expected |
|---|---|---|---|
| AF1 | TV with Foyarr closed | Choose a title of Foyarr in the TV's search, or use the command. | "Wer schaut?", and next to it "Danach: <Titel>". Choose somebody: the title's page. Back leads to that person's home screen. |
| AF2 | The same | Choose another profile than last time. | The same title, in that profile. |
| AF3 | The same, a profile with a PIN | Choose it. | The PIN first, then the title. |
| AF4 | The same, a child's profile | A title above its age limit. | The child's home screen and "Dieser Titel ist für <Name> nicht verfügbar." |
| AF5 | The same | On "Wer schaut?" press Home. Open Foyarr from the home screen and choose somebody. | The normal home screen; the title does not come back. |
| AF6 | The same | While a film plays in Foyarr. | "Wer schaut?". The film continues later where it stopped. |

# Remote control from the dashboard (from 0.5.0-alpha.1)

Everything here is **untested on device**. You need Jellyfin's dashboard in a browser, signed in as admin
("Dashboard" → "Active Devices" on its first page), and Foyarr open on the TV with a profile chosen. The
buttons on a device's card show when it can be controlled.

| # | Device | Do this | Expected |
|---|---|---|---|
| AE1 | TV box + browser | Open Foyarr, choose a profile, look at the dashboard. | The TV's card has a button for a message. While something plays also pause and stop. |
| AE2 | TV box + browser | Play a film. In the dashboard press pause, again, then stop. | The TV follows within a second. Stop goes back to where the film was started, and it continues there later. |
| AE3 | TV box + browser | While a film plays: send a message from the card. | A quiet notice at the top of the picture with your text, for about 5 seconds. The film plays on and the remote control works as ever. |
| AE4 | TV box + browser | Send two messages quickly, one of them long. Then one on the home screen. | One after the other, both readable. The focus on the TV does not move. |
| AE5 | TV box + phone or browser | In Jellyfin's web page or app, choose the TV with the "Play on" button at the top and start a film there. | It starts on the TV, also from the home screen of Foyarr. |
| AE6 | TV box + phone or browser | From there: jump, other sound track, subtitles on and off, next and previous episode of a series. | As if done on the TV. |
| AE7 | TV box + phone or browser | "Play next" or "Add to queue" with another film while one plays. | It follows at the end of the film. |
| AE8 | TV box + phone or browser | Volume up, down, mute. | The TV's volume changes. If the TV does not let apps change it (often with a soundbar on HDMI), there is no slider; write down which it is. |
| AE9 | TV box + phone or browser | The same with music: an album, pause, next song. Press Home on the TV, then pause again from the phone. | Works also in the background, as long as the music plays. |
| AE10 | TV box behind Cloudflare Access or Pangolin | AE2 and AE3. | The same. If the dashboard has no buttons for the TV, the proxy may not pass WebSockets on: write down "Remote" and "Socket" lines from the log. **No** "Einmal neu anmelden" because of that. |
| AE11 | TV box | Switch the TV off for an hour, then on again. | The buttons in the dashboard are back within a minute after Foyarr shows. |
| AE12 | TV box, kids' profile | "Play on" with music, then with a film above the age limit, then with an allowed one. | Only the allowed film starts. No question for a PIN shows. |

# The public version and updates inside the app (from 0.4.0-alpha.8)

Everything here is **untested on device**. AD1 to AD5 with the first public release, right after step 8 of
`docs/PUBLISHING.md`; AD6 to AD10 with the version after it, because only then there is something to update
to.

| # | Device | Do this | Expected |
|---|---|---|---|
| AD1 | One device that still has 0.4.0-alpha.7 or older | Before uninstalling, try to install the new APK over it. | Android refuses ("App nicht installiert" or a similar message). The old Foyarr still starts with all profiles. |
| AD2 | The same, then every other device | Step 9 of `docs/PUBLISHING.md`: remove the server, uninstall, install, sign in. At least once through Cloudflare Access or Pangolin. | Works like the very first time. Watched titles, positions and favourites are there again, because the server keeps them. |
| AD3 | TV box | Einstellungen → "Über Foyarr und Lizenzen". | The version is 0.4.0-alpha.8, the source is `github.com/BlackRelaxoo/foyarr`, and "com.android.tools" is in the list with a long text. |
| AD4 | TV box + phone | Einstellungen → "Jemanden einladen", scan the code. | The page opens, names your server and expiry date, and its button downloads `foyarr-0.4.0-alpha.8.apk`. In Downloader on a TV, the address on the page leads to the list of releases, and the `.apk` can be chosen there with the remote. |
| AD5 | TV box and Fire TV | Einstellungen → "Nach Updates suchen". | "Du hast die neueste Version." If it says "Aus", a debug build is installed and not the APK from the releases page. |
| AD6 | TV box, when the next version is out | Close Foyarr and open it again, choose a profile. | The notice with what is new. "Später": "Update verfügbar" stays in the menu on the left. |
| AD7 | TV box | "Update verfügbar" → "Installieren". | The first time the TV has to allow Foyarr to install apps; the button opens the right setting. Then Android asks once whether to update. |
| AD8 | TV box | Agree, then open Foyarr again. | The new version at the bottom of the menu, **all profiles, PINs and settings still there**. |
| AD9 | Fire TV | AD6 to AD8. | The same. The setting is under My Fire TV → Entwickleroptionen → "Unbekannte Apps installieren". |
| AD10 | Whichever device says "Das hat nicht geklappt" | Do not try again. Write down the version and open the log on the phone page. | A line with `Update not installed` names the kind of error. `SecurityException` means that Foyarr could not recognise its own key on this device; then install by hand as before. |

# Text fields and the TV's keyboard (from 0.4.0-alpha.7)

Everything here is **untested on device**. About 10 minutes on the Fire TV, 3 on the TV box. The Fire
TV comes first: that is where no text field could be left (device test of 0.4.0-alpha.6). If a step
fails, write down which key you pressed, what the keyboard did, and whether the field or a button has
the white frame afterwards.

| # | Device | Do this | Expected |
|---|---|---|---|
| AC1 | Fire TV | Menu on the left → "Suche". The keyboard opens. Type two letters, press **Back** on the remote once. | The keyboard closes, the letters stay, the white frame is on the search field. Foyarr stays open. |
| AC2 | Fire TV | Press Back once more. | You are back where you opened the search. |
| AC3 | Fire TV | "Suche" again, type part of a title, then the keyboard's button at the end (or Play/Pause on the remote). | The keyboard closes, the results show, and the first title has the white frame. With a slow server that takes a moment. |
| AC4 | Fire TV | Up to the search field. Type nonsense such as "xqz" and press the keyboard's button. | "Nichts gefunden …", the keyboard is closed, the frame stays on the search field. With Jellyseerr set up and a title that is not on the server, the first title you could request has the frame. |
| AC5 | Fire TV | With the keyboard closed and the frame on the search field, press OK. | The keyboard opens again. Back closes it again. |
| AC6 | Fire TV | "Wer schaut?" → "+" → "Mit der Fernbedienung eingeben". Type the user name, press the keyboard's "Next" (Play/Pause). Type the password, press the button at the end. | From the user name to the password, the keyboard stays or opens again. After the password it closes, Foyarr signs in, and the frame is on "Anmelden". A wrong password says so in plain sight. |
| AC7 | Fire TV | The same page: open the keyboard in the password field, press Back, then Back again. | First the keyboard closes, then the QR code is back. |
| AC8 | Fire TV | "Wer schaut?" → hold OK on "+" → "Server hinzufügen" → "Mit der Fernbedienung eingeben". Press Back, OK, type an address, then the keyboard's button. | Back closes the keyboard. The button closes it and connects; if the address is wrong, the message shows and the frame is on "Weiter". |
| AC9 | Fire TV | "Server hinzufügen" once more, but choose "Erweitert": go through all five fields with the keyboard's button alone. Then once with Back and Down. | Address → "Keins" → (Down) name → value → name → value → "Speichern und verbinden". With Back and Down every field can be left as well. |
| AC10 | Fire TV (Cloudflare or Pangolin) | Add a server behind the proxy "Mit der Fernbedienung", so its sign-in page opens on the TV. Open the keyboard in the email field and press Back. | The keyboard closes, the page stays. Back once more leaves the page. **This is a web page, not Foyarr's own field: please look closely.** |
| AC11 | Fire TV | The other fields, one Back and one button each: "PIN vergessen?" at a profile's PIN, "Name auf diesem Fernseher" (hold OK on "+"), "Neue Playlist" (a film's menu → playlist), and for admins in the settings "Wake-on-LAN-Adresse" and "Wünsche (Jellyseerr)". | Back closes the keyboard and nothing is saved. The button closes it, saves as before, and the frame is on the button below. |
| AC12 | TV box | AC1 to AC5 and AC6 with the TV box's keyboard. | The same. New here is only that the keyboard's button leads on: to the results, the next field or the button. |
| AC13 | Fire TV + phone | Einstellungen → "Handy als Fernbedienung", then "Suche". With the TV's keyboard open press "Back" on the phone, twice. | First the keyboard closes, then the search. |

# Seasons, trends, closing and updates (from 0.4.0-alpha.6)

Everything here is **untested on device**. About 10 minutes.

| # | Device | Do this | Expected |
|---|---|---|---|
| AB1 | TV box, the series with the most seasons | Open it, go down to the season tabs and hold Right to the last one. Then hold Left back to the first. | The tabs scroll along, the frame stays on the chosen tab the whole way. No jump to the top left corner. |
| AB2 | TV box | On the last season press Up, then Down, then Down again, then Up. | Up: "Fortsetzen" (or "Abspielen"). Down: the same tab. Down again: an episode of that season. Up: the tab. Left past the first tab opens the menu on the left. |
| AB3 | TV box, admin | Einstellungen → "Wünsche (Jellyseerr)": address in the home network, for example `http://192.168.1.5:5055`, and the API key. Then open "Start", "Filme" and "Serien", each twice. | "Top 10 – weltweit im Trend" on Start, "Top 10 Filme – weltweit im Trend" under "Filme" with films only, "Top 10 Serien – weltweit im Trend" under "Serien" with series only. Every title is in your library and opens. |
| AB4 | TV box | Compare the order with "Trending" in Jellyseerr. | The same order, without the titles you do not have. (Jellyseerr shows the day's trends, Foyarr the week's: single titles may differ.) |
| AB5 | TV box | Remove Jellyseerr again, open "Start" twice. | "Top 10 auf diesem Server diese Woche" (or "auf diesem Fernseher") as before. |
| AB6 | TV box | On the home screen go down a few rows and press Back three times, slowly the first time, then quickly. | First: to the top. Second: "Nochmal Zurück zum Beenden". Third within 2 seconds: Foyarr closes. |
| AB7 | TV box | At the top press Back once, wait 3 seconds, press Back once more. Then press an arrow key. | The notice goes by itself; the next Back shows it again instead of closing. An arrow key removes it. |
| AB8 | TV box | Start a film and press Back at once, while it still loads. | You are back where you came from. |
| AB9 | TV box, kids' profile and an adult with a PIN | In the kids' profile press Back twice at the top. Press Back at the PIN. Again Back twice, then an adult's PIN. Open Foyarr again. | "Zum Beenden braucht es die PIN eines Erwachsenen". Back leads to the child's home. With the PIN Foyarr closes; opened again it is still the kids' profile. |
| AB10 | TV box | Open the menu on the left. | "Foyarr" with the version you installed, small and grey at the bottom, nothing cut off by the edge of the TV. |
| AB11 | TV box | Einstellungen → App → "Nach Updates suchen". | "Aus", with the reason: the app cannot see its versions until Foyarr is public. Nothing else to test yet. |
| AB12 | TV box | Einstellungen → App → "Über Foyarr und Lizenzen". | Name, version, TMDB's logo with an English sentence, then the licences. |

# After Android closed Foyarr (from 0.4.0-alpha.5)

Everything here is **untested on device**. About 5 minutes. Android closes apps in the background
when it needs memory. To make it do that at once: Android settings → System → Entwickleroptionen →
"Aktivitäten nicht beibehalten" on (the name differs a little between makers; Fire TV has no such
switch: there, open several large apps one after the other). **Switch it off again afterwards.**
"Stopp erzwingen" is something else: after it Foyarr starts as set in "Beim Start der App".

| # | Device | Do this | Expected |
|---|---|---|---|
| AA1 | TV box, two profiles | Open "Filme" → A to Z, go down a few rows, open a film. Press Home on the remote, then open Foyarr again and choose the **same** profile. | "Wer schaut?" with your profile focused. Then the film's page; Back leads to the poster it was opened from. |
| AA2 | TV box | The same again, but choose the **other** profile. | Its own home screen, at the top. |
| AA3 | TV box | The same with a profile that has a PIN. | The PIN first, then the place. |
| AA4 | TV box | "Beim Start der App": "Das letzte Profil". Home, then Foyarr again. | Still "Wer schaut?" first. |
| AA5 | TV box, kids' profile and an adult with a PIN | In the kids' profile press Home, then open Foyarr again. Choose a profile **without** a PIN, then Back, then the kids' profile. | The other profile asks for an adult's PIN, Back leads to "Wer schaut?", the kids' profile opens where the child was. |
| AA6 | TV box | Start a film, press Home, open Foyarr again, choose the same profile. | Home or the page the film was started from, with the film to continue. |

# Screen reader (from 0.4.0-alpha.5)

Everything here is **untested on device**: a computer cannot run a real screen reader. About 10
minutes. Turn it on:

- **TV box:** Android settings → Bedienungshilfen → TalkBack. If it is missing, install "Android
  Accessibility Suite" from the Play Store. TalkBack takes the arrow keys itself then; OK chooses.
- **Fire TV:** Einstellungen → Bedienungshilfen → VoiceView.

Remember where the switch is before you start: with it on, the settings are read aloud as well.

| # | Device | Do this | Expected |
|---|---|---|---|
| Z1 | TV box | TalkBack on, open Foyarr, go to the home screen. | It says "Start", then the first title with its facts, its row and its place, for example "…, noch 40 Min., Weiterschauen, 1 von 9". |
| Z2 | TV box | Rechts through a whole row, then Links back to its start. | One title after the other, none left out, none twice. The row moves along. |
| Z3 | TV box | Runter through five rows, then up again. | Every row answers with the title that is under the white frame, and going back leads to the titles you came from. |
| Z4 | TV box | On a title OK, then back; then hold OK. | OK does what it says ("Abspielen" or "Details"). Holding OK opens the menu, and only the menu is read until it closes. |
| Z5 | TV box | Links from the first title, then to "Filme", "Serien", "Meine Liste" and a genre. | The menu on the left is read, each entry once. Every page says its name and reads its titles like the home screen. |
| Z6 | TV box | "Filme" → A to Z. | One stop per poster: title, then "Gesehen" if it is. |
| Z7 | Fire TV | Z1 to Z5 with VoiceView. | The same. **Write down where it says nothing or something else than the white frame shows.** |
| Z8 | TV box | TalkBack off, back to the home screen. | It looks as before: the row under the focused one is a little lower again. |

# Retest after the device test of 0.4.0-alpha.2

Fixes and the new player controls from the test on the STRONG box. Everything here is **untested on
device**. Where older steps below open something in the player, they already name the new icons:
Down shows the controls, Down again reaches the icons.

| # | Device | Do this | Expected |
|---|---|---|---|
| X1 | TV box | A film with preview pictures: move along the timeline in small steps and hold Right through the whole film. Then OK at a scene you recognise. | A different picture every few seconds up to the end, nothing repeats, and the film goes on at the scene the picture showed. |
| X2 | TV box | Subtitles off, during a dialogue: "Audio & Untertitel" → "Was haben die gesagt?". Wait 15 s. Leave the film and start it again. | 10 s back with subtitles, then off again by themselves, and still off after starting again. **A film where they stuck before may start with subtitles once more: turn them off once.** |
| X3 | TV box | The same with another track on (for example English), and with forced subtitles only. | After the part the track from before is back. |
| X4 | TV box | Controls hidden: press Up, wait, press Down. | Only the controls appear, never a menu. |
| X5 | TV box | Controls visible: Down, then Left and Right through all icons, Up, Left and Right. | Every icon has its label; the chosen one is white. Up returns to the timeline, where Left and Right seek. Down returns to the last icon. |
| X6 | TV box | OK on each icon, in an episode and in a film with chapters. | Pause and play; previous and next go to the episode, or to the chapter in a film; the others open a panel from the right while the film goes on. The first episode has "Vorherige Folge" greyed out and skipped. |
| X7 | TV box | "Audio & Untertitel": choose a sound track, press Right, choose a subtitle. | Two columns; the change is heard and seen at once, the panel stays open. Right lands on the subtitle in use. |
| X8 | TV box | Open "Mehr" → "Qualität", then press Back four times slowly. | Back to "Mehr", panel closed (focus on "Mehr"), controls hidden, player left. |
| X9 | TV box | "Audio & Untertitel" → "Untertitel-Stil" with subtitles on. | The subtitles move beside the panel, so the change is visible. |
| X10 | TV box | Einstellungen → Darstellung → "Bewegung reduzieren", then open a panel. | It fades in briefly instead of sliding. **Without the setting: is the slide smooth?** |
| X11 | TV box | The end of four films if you have them: with and without a marked credits segment on the server, in a Jellyfin collection and not in one. Start about 2 minutes before the end. | At the credits (or 30 s before the end) the card at the left. In the last 20 s the suggestion: the next part of the collection you have not seen, else a similar title. |
| X12 | TV box | A film with marked credits: "Abspann überspringen". | It jumps to the last 20 s and shows the suggestion with its countdown, instead of starting the next film at once. |
| X13 | TV box | Live TV: Menu key, "Audio & Untertitel", Back twice. | The panel comes from the right too; Back returns to the line, then to the picture. |

# Retest after the device test of 0.4.0-alpha.1

Fixes for what the owner found on the STRONG Leap-S3 4K (2026-12-22). Everything here is
**untested on device**. Do these first.

| # | Device | Do this | Expected |
|---|---|---|---|
| V1 | TV box | Open a film. Go down to the last row, then up to the top buttons. | The page is exactly as when it opened: picture, title and description fully visible. |
| V2 | TV box | The same with a series (go through some episodes on the way), a person, Live-TV, Musik and an album. | The same. The series shows its own description again, not that of the last episode. |
| V3 | TV box | Einstellungen: go down to "Bereiche der Startseite", OK, Back. Then the same with "Erweiterte Wiedergabe" and "Lizenzen". | The focus is on the line you opened, and the list has not moved. |
| V4 | TV box | Erweiterte Wiedergabe → "Tontest" → a format, Back, Back, Back. | Back to the format, then to "Tontest", then to "Erweiterte Wiedergabe". |
| V5 | TV box | "Wer schaut?" → hold OK on a profile. Open "Profil entfernen" and cancel, then "Diagnose" and Back. | Each time the focus is on the button you pressed. |
| V6 | TV box | Filme A bis Z: "Ansicht", Back. "Filter" → decade, Back, Back. Then open a film far down, Back. | Back to "Ansicht"; to the decade line, then "Filter"; to the same film at the same place. |
| V7 | TV box | On a film: "Mehr", Back. Then a similar film or a person, go down there, Back. | Back to "Mehr"; to the same tile with the page where it was. |
| V8 | TV box | While a film plays: "Mehr" → any line, Back. | The focus is on that line. |

# Device test for milestone 4

Everything is **untested on device** until you have done these steps. The top menu is gone: older
steps that mention the top menu or the profile panel now mean the rail on the left.

## Phase A: navigation rail

| # | Device | Do this | Expected |
|---|---|---|---|
| NA1 | TV box | Open a profile and look at the left edge of the home screen, with a bright and a dark backdrop. | Small icons in the margin: Home, Films, Series, My list, My media, Search, at the bottom the gear and your picture. Home is white, the others grey, all readable. The rows start where they did before. |
| NA2 | TV box | On the third title of a row press Left until the rail opens. Then press Right. | The first two presses move in the row, the next one slides the rail open with labels, focus on Home, the page dims and does not move. Right closes it and the focus is on the same title as before. |
| NA3 | TV box | Open the rail, press Down a few times, then Back. Open it again, go to Films and press OK. | Moving does not change the page. Back returns to the same title. OK opens Films. |
| NA4 | TV box | Scroll far down on the home screen and press Back twice. | First Back goes to the top, the second shows "Nochmal Zurück zum Beenden" (since 0.4.0-alpha.6; before, it opened the rail). |
| NA5 | TV box | Press the Menu key (☰) on the home screen, in a list and on a details page. | The rail opens with the focus on Settings each time. Holding OK on a title still opens its menu. |
| NA6 | TV box | Rail → profile picture, OK. | "Wer schaut?" opens. |
| NA7 | TV box | Open the rail from the details page, the season tabs, search, my list, my media and the settings with Left. | It always opens from the leftmost item and always returns there. It never shows in the player, the pause screen or the screensaver. |
| NA8 | TV box | Einstellungen → Darstellung → "Bewegung reduzieren", then open the rail. | A short fade instead of the slide. Watch if the slide is smooth without the setting. |

## Phase B: player extras

| # | Device | Do this | Expected |
|---|---|---|---|
| PB1 | TV box + soundbar | While watching: "Mehr" → "Tonversatz". Press "Ton 50 ms später" a few times, then back to 0. Repeat with a film whose sound goes to the soundbar unchanged (Dolby). | Lips and sound move apart at once, also with Dolby. A short hitch at each step is fine, no sound dropouts. The heading names the output (HDMI). |
| PB2 | TV box | Set +100 ms, leave the film, start another one. Then switch the sound to the TV speakers or headphones. | The value stays for the soundbar; the other output has its own (0). Settings → Wiedergabe shows both and resets them. |
| PB3 | TV box | "Audio & Untertitel", then the same lists on the details page. | "Deutsch · Dolby Digital 5.1 · Standard", forced and SDH marked, the same names in both places; "→ umgewandelt in …" when the server converts. |
| PB4 | TV box | Subtitles off, during a dialogue: "Audio & Untertitel" → "Was haben die gesagt?". | 10 s back, subtitles for that part, then off again on their own. |
| PB5 | TV box | Needs a subtitle plugin on the server (Open Subtitles) and the right to manage subtitles: "Audio & Untertitel" → "Untertitel suchen" → Deutsch → choose one. | Results with the best match first; after a moment the subtitle shows. Without a plugin the line is missing. |
| PB6 | TV box | Film with chapters: next and previous track keys, if the remote has them (or set keys in Settings → remote buttons). | Jumps by chapter; back goes to the start of the chapter first. |
| PB7 | TV box | In a series: OK on "Folgen". Down to another episode, Up to the seasons, Back. | The season slides in from the right beside the running picture, with progress and ✓; Back returns to the picture; OK on an episode plays it. |
| PB8 | TV box | Start an episode you have already seen, from the series page. | One question: "Weiter mit S… F…" or "Noch einmal ansehen". Not asked again for this series until the app restarts. |
| PB9 | TV box | In an episode: "Mehr" → "Nach dieser Folge aufhören". | ✓ on the line; after the episode the app goes back instead of playing the next one. |
| PB10 | TV box | Let an episode and a film run into the credits. | A small card at the left edge with cast, music and what comes next. Back hides it. |
| PB11 | TV box | Watch the last minute of a film from a film series, then of a film without one. | In the last 20 s: the next part, or a title that fits. It starts by itself once; if you touch nothing, no second one starts after it. |
| PB12 | TV box | Settings → Wiedergabe: "Vorschlag nach einem Film" and the credits card off. | Both stay away. |

## Phase C: family and comfort

| # | Device | Do this | Expected |
|---|---|---|---|
| PC1 | TV box + phone | Einstellungen → App → "Handy als Fernbedienung", scan the code. Use the arrows, OK, Back, hold OK, and type a title. | Everything answers at once. The TV shows "Handy verbunden". Typed text lands in the search. |
| PC2 | TV box + phone | Start a film with the phone. Pause, move the seek bar, open sound and subtitles. | The phone shows title and position; the bar jumps to the right place. |
| PC3 | Second phone | Open the same address while the first phone is connected. | It is refused. |
| PC4 | TV box + phone | Press Home on the TV remote. Then disconnect in the settings on the next try. | The phone says the connection ended, both times. |
| PC5 | TV box | In Jellyfin give one user an age limit. Hold OK on that profile → "Zum Kinderprofil machen", enter your PIN. | Large tiles, only allowed titles, no settings, no "Meine Medien", no deleting. |
| PC6 | TV box | In the kids' profile: Menu key, profile picture in the rail, Back at the top, close the app and open it again. | Leaving always asks for an adult's PIN; after a restart you are back in the kids' profile. |
| PC7 | TV box | As admin: Einstellungen → Server → Jellyseerr, enter address and API key. | "Eingerichtet". A wrong key is refused and not kept. If Jellyseerr is behind Cloudflare Access too, note what happens. |
| PC8 | TV box | Search for a film you do not have, request it. | "Angefragt". It appears in Jellyseerr under the right person. |
| PC9 | TV box | When it has arrived, open the home screen. | A button says it is here; OK leads to it. |
| PC10 | TV box | Einstellungen → Allgemein → "Stumme Trailer" on (needs trailers stored on the server). Stay on such a title for 2 s, then move on quickly. | The trailer fades in without sound, music from other apps keeps playing. Moving stays smooth; if not, note the frame value from Diagnostics. |
| PC11 | TV box | Series → "Demnächst". | Upcoming episodes by day. The button is missing when Jellyfin knows of none. |
| PC12 | TV away from home, or a phone hotspot | Play a film, then make the connection slower (walk away with the hotspot). | The quality drops before the film stops (a short pause while it switches); "Mehr" → "Qualität" shows the new value. At home nothing changes. |
| PC13 | TV box | Use the app for some days. | If the TV does not keep up, it says once that it now moves less and loads smaller pictures. "Rückgängig" brings everything back. Note it if it appears although everything felt smooth. |
| PC14 | TV box | Look at the pictures after PC13, or with "Kleinere Bilder" on. | Slightly softer, no gaps. |

## Phase D: for the owner as admin

| # | Device | Do this | Expected |
|---|---|---|---|
| PD1 | TV box + phone | As admin: Einstellungen → Server → "Wer schaut gerade", while someone else plays something (once directly, once converted). | Person, device, title, how it plays and the bandwidth; it changes by itself within seconds. The line is missing for people who are not admins. |
| PD2 | TV box | Einstellungen → App → "Nach Updates suchen". | Switched on since 0.4.0-alpha.8, see AD5 to AD10. |

## Phase E: Live TV

Needs a server with a tuner or an M3U list and a guide. **Without Live TV do only PE1.** Nothing
here has ever seen a real channel, so please write down everything odd.

| # | Device | Do this | Expected |
|---|---|---|---|
| PE1 | TV box | Server without Live TV: look at the rail, the home screen, "Meine Medien" and the settings. | Nothing of Live TV anywhere. |
| PE2 | TV box | Server with Live TV: open the home screen. | "Live-TV" appears in the rail and "Läuft jetzt" on the home screen, and both stay after a restart. |
| PE3 | TV box | Live-TV: go through the rows, hold OK on a programme and on a channel. | On now, favourites, coming up, films, sport, children, news, channels. A programme's menu offers recording, a channel's menu the favourite. |
| PE4 | TV box | "TV-Programm": all directions, hold them, fast forward and rewind, Left at the edge. | Smooth, the focus stays at its time when going up and down, the line marks now. Left at the edge opens the rail. |
| PE5 | TV box | In the guide choose "Sport", then "Lieblingssender", then tomorrow evening. | Everything else is dimmed; only favourites; the axis jumps. |
| PE6 | TV box | Watch a channel. **Note how long until the picture.** Press Up five times quickly, then a number, then Left. | The card changes at once, the picture follows when you stop. No "all tuners in use" although you only watch one channel. |
| PE7 | TV box | Watch HD, SD and radio channels for some minutes each. | Clean picture and sound in sync, SD not distorted. **Note channels that stutter, stay black or have stripes** and what the info (Info key or options) says. |
| PE8 | TV box | OK twice → "Direkter Stream" off, watch, on again. | The server converts, the channel goes on. |
| PE9 | TV box | Pause a channel for two minutes, play, then "Zurück zu live". | It continues where it stopped, then jumps to now. |
| PE10 | TV box | Record what is on, record something later, record a series with other options. Stop and cancel each under "Aufnahmen". | The guide marks them; Jellyfin's web page shows the same. A finished recording plays like a film. |
| PE11 | TV box | While watching, press Home; look at Jellyfin's dashboard. | The channel ends at once and the tuner is free. |
| PE12 | TV box, proxy | Let the proxy session expire while watching. | "Einmal neu anmelden", then the same channel. |

## Phase F: music and photos

Needs a music library, for PF12 to PF15 a library with photos. **PF7 and PF8 matter most:** no
test here can tell how these TVs treat an app that plays in the background.

| # | Device | Do this | Expected |
|---|---|---|---|
| PF1 | TV box | Server with music: open the home screen, look at the rail. Do the same without a music library. | "Musik" appears and stays after a restart; without a library nothing of it. |
| PF2 | TV box | Musik: go through the rows, hold OK on an album and on a song. | Rows like the other pages; menus with play next, queue, instant mix, favourite, artist. |
| PF3 | TV box | Open an album, start its third song. Listen to a live or concept album from one song into the next. | Starts within a second or two; **no gap between the songs.** |
| PF4 | TV box | "Läuft gerade": pause, next, previous, seek with Left and Right, shuffle, repeat. Also with the remote's own keys. | Everything at once. Previous goes to the start of the song first. |
| PF5 | TV box | Go up into the queue, hold OK on a song: move, remove. | The music does not stutter. |
| PF6 | TV box | A song with lyrics (LRC), and one with plain text. | The sung line is bright and in time; plain text scrolls with Up and Down. **Note if the lines are early or late.** |
| PF7 | TV box **and** Fire TV | Play an album, press Home, wait 15 minutes, open another app without sound. | It plays on. **Note after how long it stops, if it does.** |
| PF8 | TV box **and** Fire TV | While it plays in the background: Play/Pause on the remote, then open YouTube and start a video. | The remote steers the music; it pauses for the video. |
| PF9 | TV box | While music plays start a film, then a profile change. | It pauses for the film; it ends with the profile. |
| PF10 | TV box | FLAC, MP3, and if you have them ALAC, 24 bit and 5.1. "Mehr" shows the format. | All play. **Note formats that are silent or stutter.** |
| PF11 | TV box, proxy | Let the proxy session expire while music plays. | "Einmal neu anmelden", then the same song goes on. |
| PF12 | TV box | Fotos: open albums, change the view. | Thumbnails load quickly, also with hundreds of photos. |
| PF13 | TV box | "Diashow" in an album and in the whole library; Down: duration, random. | Changes by itself, sharp, upright photos, no black flash between them. |
| PF14 | TV box | OK on one photo, then Left and Right, OK. | Starts paused at that photo; OK starts the slideshow. |
| PF15 | TV box | Start music, then a slideshow; wait 10 minutes. | The music goes on, the TV's screensaver does not start. |
| PF16 | TV box | Search for a song, an album and an artist. | Own rows; OK on a song plays it. |

# Device test for milestone 3

Do the retests above first. Each phase of milestone 3 adds its steps here. Everything is
**untested on device** until you have done these steps.

## Phase A: releases without a computer

| # | Device | Do this | Expected |
|---|---|---|---|
| A1 | Phone (GitHub app) | When Claude asks for it: repository → Actions → "Release" → "Run workflow" on `main`. | The job runs. When it finishes, the release `v<version>` exists with the APK and its SHA-256, and the tag points to the commit it built. |
| A2 | Phone (GitHub app) | Press "Run workflow" again without a new version. | The job stops at once with "Tag v… exists already". Nothing is published twice. |

## Phase B: connecting and accounts

| # | Device | Do this | Expected |
|---|---|---|---|
| B1 | TV box, same Wi-Fi as Jellyfin | Fresh install (or "Server hinzufügen", see B3). Wait 3 s on the first screen. | "In deinem WLAN gefunden:" with the server's name above the QR code; OK fills in the address and goes on. With Jellyfin in Docker (bridge network) it only shows when port 7359/udp is mapped. **Write down whether it appeared and how Jellyfin runs (Docker or not).** |
| B2 | TV box | "Mit der Fernbedienung eingeben" on the first screen. | Under the field: the note about the Wi-Fi and Docker port 7359/udp. |
| B3 | TV box, two servers (or the Cloudflare one plus the demo server `demo.jellyfin.org/stable`, user `demo`, no password) | Hold OK on "+" in "Wer schaut?" → "Server und Profile" → "Server hinzufügen". Sign in to the second server. | "Wer schaut?" shows the server names above each server's profiles. Both work: open each, play something with subtitles. Proxy sign-in of the first server is not asked again. |
| B4 | TV box | "Server und Profile": rename a server, move it up and down, then press "+" and pick the server. | The new name shows on "Wer schaut?"; the order follows. "+" asks "Neues Profil auf welchem Server?" first. |
| B5 | TV box | "Server und Profile" → "Diesen Server entfernen" on the second server, OK twice. | It and its profiles are gone; the first server still works without signing in again. |
| B6 | TV box | "Server und Profile" → "Reihenfolge der Profile" and "Beim Start der App": try each choice, close and reopen the app (Home, then the app again after a minute). | Order changes as named. "Wer schaut?" is skipped with exactly one profile without a PIN; "Immer fragen" always shows it; "Das letzte Profil" opens the last one, with its PIN first if it has one. |
| B7 | TV box | Switch the Jellyfin server off (or pull its network cable) while on the home screen. Wait. Switch it on again. | Instead of an error: at the bottom "<Server> ist nicht erreichbar, zuletzt online …" with "Erneut versuchen". When the server is back, the bar goes away by itself and the rows load again. |
| B8 | TV box, admin profile, server that supports Wake-on-LAN | Einstellungen → "Server" → "Wake-on-LAN-Adresse": type the server's MAC. Put the server to sleep, then "Server jetzt aufwecken" (or "Server aufwecken" in the bar). | The server wakes within about a minute and the bar disappears. Non-admin profiles do not see the "Server" group. **Write down whether it woke.** |
| B9 | TV box, admin profile | Einstellungen → "Server" → "Jemanden einladen". Change "Gültig für". | A QR code, "Gültig bis …" following the choice. With a home-only address (like 192.168.x.x) a warning says a guest elsewhere cannot use it. |
| B10 | Phone, then a second TV box (or the same after "Server hinzufügen") | Scan the invitation QR code. Only once the repository is public: the page explains the install and has "Einladungslink kopieren". On the TV: "Ich habe eine Einladung", scan the TV's code, paste the link. | The TV goes straight to the proxy sign-in of that server (Cloudflare: email and code), then Jellyfin. While the repository is private, the page does not load; paste the link anyway: the TV still accepts it. |
| B11 | TV box | "Ich habe eine Einladung" → type the link of an invitation that has ended (make one with "Gültig für: 1 Tag" and wait two days, or skip this step). | "Diese Einladung ist am … abgelaufen. Frag nach einer neuen." on the TV and the phone. |

## Phase C: curation and browsing

| # | Device | Do this | Expected |
|---|---|---|---|
| C1 | TV box | Open the home screen, then "Filme" and "Serien". Scroll down through all rows. | New rows where the library has enough titles (at least 6 each), for example "Top 10 auf diesem Server diese Woche" (admins; others see "… auf diesem Fernseher …") with large numbers beside the posters, "Filme und Serien zum Wohlfühlen", "Verborgene Schätze", "Diese Woche vor Jahren erschienen", "Made in …". No row twice, no title in more than two mixed rows. **Write down the rows you see and any that feel wrong.** |
| C2 | TV box | "Neu hinzugefügte Filme" on the home screen. | Each poster carries "Heute", "Gestern", "Diese Woche" or "Diesen Monat". |
| C3 | TV box, a series with unwatched new episodes | Home screen. | Above the rows beside the buttons: "N neue Folgen …"; a row "Neu bei dir" with the count on each poster. |
| C4 | TV box | Up from the first row to "Überrasch mich", OK. Choose "Eine halbe Stunde", then "Egal wie lang". | A title you have not started opens on its details page; with nothing short enough: "Nichts Ungesehenes passt. Mehr Zeit?". Settings → "Startseite und Stöbern" → "Überrasch mich fragt nach deiner Zeit" off: the button uses the last answer at once. |
| C5 | TV box, Jellyfin web open on a phone or computer | Hold OK on a film → "Gefällt mir". Then "Nicht meins" on another. | ✓ beside the choice; choosing it again takes it away. In Jellyfin web the first film shows as liked (thumbs up). The disliked one leaves the home rows. |
| C6 | TV box | A series → move down to an episode and wait. | The background shows that episode's picture, "S2 · F4", name, length and air date beside it. With "Spoiler verbergen" on, an unwatched episode keeps the series picture. |
| C7 | TV box | Einstellungen → "Startseite und Stöbern" → "Bereiche der Startseite": switch "Für dich ausgesuchte Reihen" off, move "Als Nächstes" to the top, Back. | The home screen follows at once: no curated rows, "Als Nächstes" first. Films and Series pages are unchanged. |
| C8 | TV box, a series last watched more than a year ago | "Als Nächstes behält Serien": 365 Tage, then "Ohne Grenze". "Als Nächstes zeigt Serien zum Wiedersehen" on. | The old series is missing at 365 days and back without a limit. Finished series you watched again appear with the switch on. |
| C9 | TV box | A library's grid (Filme → "Filme von A bis Z", or "Meine Medien" → a library) → "Ansicht": change picture, size and direction. Back and in again. | Posters, thumbnails or banners in the chosen size; "Richtung: seitwärts" scrolls sideways. Each library keeps its own choice. |
| C10 | TV box | Settings: "Gesehen-Zeichen" → "Nur Serien und Folgen", then "Nie". "Fehlende Folgen" off. | Watched ticks vanish from films, then everywhere. Missing episodes ("Nicht in der Mediathek") vanish from the series page. |
| C11 | TV box, a playlist made in Jellyfin web | "Meine Medien" → "Playlists" → the playlist. "Abspielen". | Its titles in its order under "In dieser Playlist"; Play starts at the first and plays on. "Mehr" → "Zufällig abspielen" shuffles. |
| C12 | TV box, Jellyfin web open | Hold OK on a film → "Zur Playlist hinzufügen" → a playlist, then again → "Neue Playlist", keep the name, "Anlegen". | "Zu „…“ hinzugefügt". In Jellyfin web the film is in both playlists. Only your own playlists (and those shared with you for editing) are listed. |
| C13 | TV box, a profile whose Jellyfin user may delete media (Dashboard → Users → "Allow media deletion from"; try on a test file!) | A test film → "Mehr" → "Vom Server löschen" → "Behalten", then again → "Löschen". | "Behalten" is focused first and does nothing. "Löschen" removes the film from the server and goes back. A profile without the right sees no such line. |
| C14 | TV box, a film with a YouTube trailer in its metadata | Details → "Trailer". | YouTube (or the browser) opens the trailer; Back returns to Foyarr. Without an app for it: "Keine App auf diesem Fernseher kann Trailer aus dem Netz öffnen." With a local trailer too, "Trailer" lists both. |
| C15 | Classic Android TV (not Google TV, not Fire TV) | TV settings → search → searchable apps: Foyarr on. Then use the TV's own search (microphone or the search icon), type a film title. | Foyarr's titles appear with posters (also behind Cloudflare); choosing one opens its details. With the last profile protected by a PIN, or "Titel in der Suche des Fernsehers" off, nothing from Foyarr appears. **Write down the TV model; on Google TV and Fire TV this cannot work.** |

## Phase D: watching comfort

| # | Device | Do this | Expected |
|---|---|---|---|
| D1 | TV box | Play an episode, pause, touch nothing for 30 s. Then press any key; pause again and press Back once. | After 30 s the controls give way to "Du schaust" with the series, "S… F…", episode name, description, rating and "Endet um …, wenn du jetzt weiterschaust". A key or Back hides it (Back does not leave the player). Note whether the TV's own screensaver comes first. |
| D2 | TV box | Pause and wait 5 more minutes on the pause screen. Press Right, then Back twice. | Large pictures from the library fade into each other with title, year, rating and a line of text. Right returns to the pause screen, the film stays paused. |
| D3 | TV box | Leave the home screen alone for 3 minutes (Einstellungen → "Pause und Bildschirmschoner" → "Bildschirmschoner nach": 1 Minute makes it quicker). Press OK on a picture; another time press Back. Then set "Nie". | The screensaver starts; OK opens the title shown, Back returns to where you were. "Nie" switches it off. |
| D4 | TV box, a profile whose Jellyfin user has a parental rating limit | Einstellungen → "Altersgrenze des Bildschirmschoners: Bis 12", "Bildschirmschoner zeigt nur Ungesehenes" on. | Only titles that profile may see, rated 12 or lower, not yet watched. Titles without a rating are left out. With an empty library the screensaver simply does not start. |
| D5 | TV box | During an episode: "Mehr" → "Schlaf-Timer" → "30 Min." and wait. Another time choose "Nach dieser Folge" near the end of an episode. | The control bar shows "Schlafen in 30 Min." counting down. During the last minute sound gets quieter and the picture darker; then playback stops and Foyarr returns to the series. "Nach dieser Folge" stops at the end of the episode instead of playing the next. |
| D6 | TV box, a series **without** the intro plugin (no "Intro überspringen") | Episode 1: right after the intro starts, press Right several times until it is over, then wait 10 s. Play episode 2. | In episode 2 "Intro überspringen" appears at the same place; OK jumps to where you stopped jumping. It never skips by itself. A series with the server plugin keeps the server's times. |
| D7 | TV box, a series with several episodes | Watch an episode to the credits and let the next one start. | The next episode starts noticeably faster than the first one did. Back during the credits instead: the app returns normally; nothing keeps loading (watch the network use of the box, if you can). |
| D8 | TV box, a server with the "Cinema Mode" or "Local Intros" plugin and some intros | Play a film from the beginning. Then again, pressing OK during the intro. Then Einstellungen → "Kinomodus" off. | The intros and trailers play first, then the film. OK ("Weiter zum Film") jumps to the film. Back during an intro returns to the film's page. With Kinomodus off, or a film resumed in the middle, the film starts at once. Without a plugin nothing changes. |
| D9 | TV box, with a soundbar or receiver | Einstellungen → "Erweiterte Wiedergabe" → "Dolby Digital an den Receiver" off, play a film with AC-3 sound. Then "Tonausgabe: Stereo", then "Nachtmodus". | With passthrough off the receiver shows PCM instead of Dolby. Stereo: the receiver gets two channels. Nachtmodus: quiet dialogue louder, explosions softer. "Zurück auf automatisch" restores everything. **Note what your receiver shows each time.** |
| D10 | TV box with "Bildwiederholrate anpassen" on, a 1080p film | "Auflösung beim Umschalten: Die des Films", "Startverzögerung: 2 s". Play the film. | The TV switches to 1080p at the film's rate (its info button shows it); the picture starts 2 s later. |
| D11 | TV box with Dolby Vision | "Dolby Vision" off. Play a Dolby Vision film. | The TV shows HDR10 instead of Dolby Vision (profile 8 files), or the server converts (profile 5). On again: Dolby Vision as before. |
| D12 | TV box | "Software-Decoder zuerst" on, play a 1080p H.264 film; "Höchstes HEVC-Level: 5.1", play a 4K HEVC film. "Vorausladen: Mehr". | The film plays (the info overlay names a decoder starting with "c2.android" or "OMX.google"). A 4K film above level 5.1 is converted by the server. Nothing stutters more than before. |
| D13 | TV box with VLC or MX Player installed | Einstellungen → "Videoplayer: Andere App". Play a film that is half watched, behind Cloudflare Access. Stop in the other app after a minute, go back. | Foyarr shows "„…“ läuft in einer anderen App."; the other app starts where you stopped and plays (also behind Cloudflare). After going back, Foyarr's details page shows the new position. In Jellyfin web's dashboard the session showed as playing. |
| D14 | TV box without another video app | "Videoplayer: Andere App", play. | "Keine andere Video-App installiert." Back returns. |

## Phase E: app settings and housekeeping

All lines are at the end of Einstellungen, under "Aussehen", "Tasten der Fernbedienung" and "App".

| # | Device | Do this | Expected |
|---|---|---|---|
| E1 | TV box | "Akzentfarbe" → Grün, go back to the home screen and play a half-watched film. Then back to Champagner. | Green are the progress lines on the tiles, the bar beside the active entry on the left and the bar in the player. The focus frame stays white. |
| E2 | TV box | "Hintergrundbild": Weich, then Aus. "Hintergrund abdunkeln": Wenig, then Stark. Look at the home screen, a film's details and "Wer schaut?" each time. | Weich: the picture is blurred (on Android 7 to 11 it is only softer, not truly blurred: note how it looks). Aus: plain black. Wenig: more picture, text still readable; Stark: everything darker. |
| E3 | TV box | "Uhr": In den Menüs, then Beim Schauen, Immer, Nie. | In the menus the time sits top right, left of the profile button, in the TV's 24-hour or 12-hour format, and changes on the minute. While watching it shows with the controls and the pause screen. |
| E4 | TV box, remote with a subtitle or audio key (or colour keys) | Play an episode with several audio tracks and subtitles. Press the subtitle key, Back, then the audio key. | The subtitle choice opens at once; Back closes it entirely. The audio key opens the audio choice. **Note which keys your remote has** and what happens when you press them. |
| E5 | TV box | "Taste für Untertitel" → press the red key (or any spare key). Then OK on "Keine Taste". Try an arrow key too. | The red key is taken and the line shows "Rot"; it opens the subtitles while watching. Arrows, OK and Back are never taken. "Keine Taste" removes it. |
| E6 | TV box | "Bild-Cache leeren". Then go to the home screen. | The line showed some MB and then about 0 MB. Posters load again (briefly grey), also behind Cloudflare Access. |
| E7 | TV box, Jellyfin admin | "Wiedergabe-Fähigkeiten melden". Then in Jellyfin web: Dashboard → Logs. | The line says "Im Log-Ordner des Servers". A file "upload_Foyarr_…log" lists the decoders and the device profile; no server address, no user name, no token. With "Allow client log upload" off in the dashboard the line says the server takes no documents. |
| E8 | TV box | Check that "Absturzberichte an deinen Server" is "Aus". Switch it on. | Off by default. On adds "Das Log der App mitschicken". A real crash can only be tested if one happens: the report then appears in the server's logs as an upload after the next start. |
| E9 | TV box | "Lizenzen", OK on Albert Sans, Back, OK on org.jellyfin.sdk, scroll with Down. | The list shows the font, TweetNaCl.js and the libraries; each opens its full licence text, which Down and Up scroll. |

# Device test for milestone 2

Do the milestone 1 test above first. Each phase of milestone 2 adds its steps here. Everything is
**untested on device** until you have done these steps.

## Phase A: clean up milestone 1

| # | Device | Do this | Expected |
|---|---|---|---|
| A1 | TCL | Profile 2 has the PIN 1234 (step 7). Hold OK on profile 2 → PIN → "Profil entfernen" → "Entfernen"; cancel instead of confirming. | The options ask for the PIN; removing then asks nothing more. |
| A2 | TCL | Hold OK on "+" → "Diagnose" → "Von diesem Server abmelden", then press Back on the PIN pad. | The PIN pad of profile 2 appears before anything is removed. Back returns to "Wer schaut?" and nothing was removed. |
| A3 | TCL | Choose profile 2, on the PIN pad press Down → "PIN vergessen?". Type a wrong password, then user 2's Jellyfin password. | Wrong: "Das Passwort stimmt nicht." Right: the profile opens; on "Wer schaut?" it has no lock any more. Set the PIN 1234 again afterwards. |
| A4 | TCL | Play a film for a minute. Unplug the network cable or switch off Wi-Fi at the router, wait 15 seconds, press Back. | The grid shows the new position anyway. |
| A5 | TCL | Connect the network again and wait a few seconds. Look at the film in Jellyfin web as the same user. | Jellyfin web shows the position from step A4, not the older one. |
| A6 | TCL + phone | Repeat A4. Before reconnecting the TV, play the same film on the phone (as the same user) for a minute further and stop. Then reconnect the TV. | Jellyfin keeps the phone's newer position; the TV does not overwrite it. |
| A7 | TCL | Hold OK on a film that was started → "Von vorn". | The film starts at 0:00. Holding OK on a film never started offers only "Abspielen". |

## Phase B: home screen

| # | Device | Do this | Expected |
|---|---|---|---|
| B1 | Fire TV | Choose a profile. | The home screen shows within about 1.5 s: big title, facts line, description, "Weiterschauen" (if something was started) with wide tiles. Nothing of another profile flashes up. |
| B2 | Fire TV | Press Down a few times, then Up. | The active row always sits at the same height. The row above fades out quickly while moving up a little; the next row shows dimmed below. The frame glides and changes size between wide and poster tiles. |
| B3 | Fire TV | In a poster row press Right ten times, then Left. | The frame moves to the last visible place, then the row moves under it. Coming back to the row later, it is where you left it. |
| B4 | Fire TV | Rest on a tile for a moment. | After a short pause the background and title follow with a soft crossfade. |
| B5 | Fire TV | Hold Down for five seconds. | Movement stays smooth; nothing jumps or loses focus. Note the impression. |
| B6 | Fire TV | Press Back in a lower row, then again, then again. | First row, then the menu (frame on "Start"), then "Wer schaut?". The app never closes. |
| B7 | Fire TV | OK on a tile in "Weiterschauen". OK on a poster further down. | The first plays at once. The second will open the details (phase C). |
| B8 | Fire TV | Hold OK (or press Menu) on a started film. | A small menu: Fortsetzen, Details, Von vorn, Als gesehen markieren, Zu Meiner Liste hinzufügen, Aus Weiterschauen entfernen. Each does what it says; Jellyfin web shows the change. |
| B9 | Fire TV | Profile → "Einstellungen" → "Bewegung reduzieren" on, then move around home. | No sliding, only short fades. |
| B10 | Fire TV | Profile → "Diagnose". | "Startseite nach der Profilwahl" and "Langsame Bilder beim Halten einer Richtungstaste" show the values measured on this TV. Please send both. |
| B11 | Fire TV | Use home on two different days. | The mixed rows below the fixed ones are in another order on the second day, but stay the same during one day. |
| B12 | TCL | Unplug the network, open the app, choose a profile. | The last home screen shows at once; nothing spins. |
| B13 | Fire TV (computer) | Install "Foyarr Benchmark" (`./gradlew :app:installBenchmark`), sign in once with a profile without PIN, then run `./gradlew :benchmark:connectedBenchmarkAndroidTest`. | Cold start and home scrolling numbers in `benchmark/build/outputs`. Please send the JSON files. The `BaselineProfileGenerator` test writes a recorded profile (Android 13+ or root; Fire TV may refuse). |

## Phase C: details, series, lists and search

| # | Device | Do this | Expected |
|---|---|---|---|
| C1 | Fire TV | On home, OK on a film poster. | The background stays, the title moves down and grows a little. Buttons "Fortsetzen" (or "Abspielen"), "Von vorn" if started, "Trailer" if the film has a local one, "Auf die Liste", "Mehr". Below: time left with "endet um", "Ton: …", "Untertitel: …". |
| C2 | Fire TV | Press Down to "Ton", OK, choose another language, then "Fortsetzen". | The film plays with the chosen audio (Jellyfin web → Dashboard → Activity shows the stream). Same for "Untertitel". |
| C3 | Fire TV | Scroll down on the details page. | Kapitel (OK starts there), Besetzung und Team (OK opens the person: age, birthplace, their titles of your library), Trailer und Extras, Ähnliche Titel. |
| C4 | Fire TV | A film with two versions (for example 4K and 1080p in one folder). | "Version: …" in the button row; the chosen one plays. |
| C5 | Fire TV | Open a series you are halfway through. | The first button says "Fortsetzen: Staffel X, Folge Y"; that season's tab is chosen and that episode is in view. Down lands on the season, Down again on that episode. |
| C6 | Fire TV | Move along the season tabs. | The episodes change at once, nothing loads. Watched episodes have ✓, missing ones are dimmed, unreleased ones say "Noch nicht erschienen". |
| C7 | Fire TV | "Mehr" → "Spoiler verbergen", then move over unwatched episodes. | Their descriptions stay empty; watched ones still show theirs. The setting stays for the profile. |
| C8 | Fire TV | Menu "Filme", then "Serien". | Curated rows like home (Weiterschauen / Nächste Folgen, Neu bei dir, genres, decades …), in another order than home. "Alle Genres" and "Filme von A bis Z" sit under the menu. With several film libraries a third button chooses one. |
| C9 | Fire TV | "Alle Genres" → a genre. | A page of rows for that genre only. |
| C10 | Fire TV | "Filme von A bis Z": change the sort, add filters, press a letter on the right, leave and come back. | Count, sort and filters work; the letter jumps there. After leaving and coming back (even after restarting the app) sort and filters are still set. |
| C11 | Fire TV | Hold OK on a title → "Zu Meiner Liste hinzufügen", then menu "Meine Liste". | The title is there, in a row of its kind. Removing it there makes it disappear at once; Jellyfin web shows the favourite change. |
| C12 | Fire TV | Profile picture → "Meine Medien". | Every library, also home videos and mixed ones; folders open further, videos play. |
| C13 | Fire TV | Menu "Suche", type two letters with the remote keyboard. | Results appear while typing: Filme, Serien, Folgen, Personen each in a row. |
| C14 | Fire TV | "Sprechen" (only shown if the TV has speech recognition), say a title. | The spoken words are searched. |
| C15 | Fire TV + phone | "Mit dem Handy tippen", scan the QR code, type on the phone and press "Suchen". | The TV searches the phone's text. Back closes the phone panel first. |
| C16 | TCL (Cloudflare) | Let the Cloudflare session expire, then open details, a person, the A to Z grid and search. | "Einmal neu anmelden" appears; afterwards the screen you were on comes back with its pictures. |


## Phase D: player

Needs a series with media segments (Jellyfin 10.10+ with an intro-detection plugin, for example
"Intro Skipper"), trickplay images (Dashboard → Libraries → Trickplay) and a film with PGS or ASS
subtitles. Everything in this table is **untested on device**.

| # | Device | Do this | Expected |
|---|---|---|---|
| D1 | Fire TV | Play an episode with an intro segment. | During the intro, "Intro überspringen" appears bottom right and disappears when the intro ends. OK jumps to its end. |
| D2 | Fire TV | Einstellungen → "Intros, Abspann und mehr" → Intro → "Automatisch", play the next episode. | The intro is skipped without asking; "Intro übersprungen" shows briefly. Seeking back into the intro does not skip it again. |
| D3 | Fire TV | Let an episode run into the credits. | A card "Nächste Folge in 10 s" with picture, title and "OK Jetzt abspielen / Zurück Abbrechen". OK starts it, Back cancels and the credits keep running. Without credits segment the card comes 30 s before the end. |
| D4 | Fire TV | Let three episodes run on into each other without pressing anything. | Before the fourth: "Schaust du noch?" and playback pauses. "Weiterschauen" goes on, "Beenden" leaves. |
| D5 | Fire TV | Press Right once, then hold Right. | A preview picture above the bar (trickplay) and the target time; held, the steps grow (10 s, 30 s, 1 min, 2 min). OK jumps there at once; without OK it jumps after 2 s. Back returns to the old position. |
| D6 | Fire TV | Press Down twice while playing, go through the icons, open "Mehr". | Play/pause, previous and next, "Audio & Untertitel", "Folgen" (series), "Mehr" with speed, quality, picture, sound delay, "Kein Ton?", sleep timer, chapters and playback info. Back closes the panel. |
| D7 | Fire TV | In "Audio & Untertitel" change audio and subtitles of an episode. Play another episode of the same series. | The switch happens without leaving the player (direct play within about a second). The next episode starts with the same languages. A film or another series uses the Jellyfin language settings of the user. |
| D8 | Fire TV | "Untertitel-Stil": change size, colour, background, edge, position. "Untertitel-Timing": twice "Später zeigen". | Each change shows at once on the running subtitles. The timing shows "+0,2 s" and the subtitles come later. |
| D9 | Fire TV | Play the film with PGS subtitles, then the one with ASS subtitles. | PGS pictures and ASS text show without the server transcoding (Jellyfin Dashboard → Activity: direct play). "Mehr" → "Wiedergabe-Info" shows how it plays. |
| D10 | Fire TV | Einstellungen → "PGS-Untertitel direkt zeigen" off, play the PGS film again. | The server transcodes; "Wiedergabe-Info" (Up) says "Vom Server eingebrannt". |
| D11 | Fire TV | "Geschwindigkeit" 1,5×, leave, play another episode of the same series. | It starts at 1,5×. A film starts at 1×. |
| D12 | Fire TV | "Bild" → "Bildschirm füllen" on a 4:3 or 2.39:1 film. | No black bars; the setting stays for the profile. |
| D13 | Fire TV | "Qualität" → 4 Mbit/s. | Short pause, then the film continues at the same spot in lower quality. Jellyfin Activity shows transcoding. |
| D14 | TCL | Einstellungen → "Qualität unterwegs" 4 Mbit/s. Play through the proxy address (away), then through the home address. | "Mehr" → "Wiedergabe-Info" → "Qualitätsgrenze" says "(unterwegs)" or "(zu Hause)". Note: an address that goes through Cloudflare or Pangolin always counts as away. |
| D15 | TCL | Einstellungen → "Bildwiederholrate anpassen" on, play a 24p film. | The TV switches to 24 Hz (or 48 Hz) and back after leaving. Off by default. |
| D16 | Fire TV | While playing, wait 4 s; press Back, then Back again. | The controls hide after 4 s. The first Back hides them, the second leaves. |
| D17 | Fire TV | Play a film with a strongly coloured poster, then one with a grey poster. | The progress bar takes a colour from the picture; with grey or dark pictures it stays white. |
| D18 | TCL (Cloudflare) | With an expired Cloudflare session start an episode with external subtitles and trickplay. | "Einmal neu anmelden" first; afterwards video, subtitles, trickplay pictures and the next-episode picture all load. |
| D19 | Fire TV | Einstellungen → "Sprungweite" 30 s, "Beim Fortsetzen zurückspringen" 10 s, "Nächste Folge" → "Kleine Karte", "Countdown zur nächsten Folge" 5 s. | Right jumps 30 s; resuming starts 10 s earlier; the next card has no picture and counts from 5. |
