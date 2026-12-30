# Security

What Foyarr protects, how, and where the limits are. Nothing here has been reviewed by an outside
party.

## Signing in with the phone

The TV shows a QR code with `http://<lan-ip>:<port>/#<code>`. The phone opens a page that the TV
serves itself on the local network. The phone needs no app; the page is plain HTTP because a TV
cannot get a certificate for a LAN address.

### What protects the typed values

- **Pairing code.** 6 characters from an alphabet without look-alikes (no 0/O, 1/I/L). It is in the
  URL fragment (`#…`), which browsers do not send to the server; the page removes it from the
  address bar after reading it. Valid for 10 minutes, then the TV shows a new one. After 5 wrong
  tries the TV makes a new code; from the second such round on it also pauses, 15 seconds first,
  then twice as long each time, up to 5 minutes. One phone at a time; a second phone gets "busy".
- **Encryption.** Each side makes a fresh X25519 key pair. The key for the session is
  `SHA-512("foyarr-pair-v1" ‖ shared secret ‖ TV public key ‖ phone public key ‖ code)`, first 32
  bytes. Every message in both directions is sealed with XSalsa20-Poly1305 (NaCl `secretbox`)
  under that key, with a random nonce. The TV refuses a repeated nonce, and a phone's key pair that
  was used before with the same code, so nothing recorded can be sent again.
- **The code never travels.** It is only mixed into the key. A phone with the wrong code cannot
  decrypt the TV's answers, and the TV cannot decrypt the phone's messages.
- **Bundled crypto.** The page uses tweetnacl-js 1.0.3 from the APK (`core/auth/src/main/assets/phone`).
  No file comes from a CDN. `crypto.subtle` is not used because browsers disable it on plain HTTP.
- **Lifetime.** The phone page server runs only while a sign-in, "type with the phone" or the phone's
  remote is open, and stops with it. It listens only on the TV's own address in the local network.
  Each request has 15 seconds, and one device gets at most 8 connections at a time.

### The limit

This protects against **someone listening** on the Wi-Fi: they see encrypted blobs and public keys,
not the email address, password or codes.

It does **not** protect against **someone who can change traffic** on the same network
(for example a hostile access point or ARP spoofing) at the moment of sign-in. Such an attacker can
replace the page itself with one that sends the typed values to them before encrypting. Plain HTTP
gives the phone no way to check that the page really came from the TV. The code mixed into the key
does not help much here: with 6 characters there are about 900 million codes, which a computer that
sits in the middle can try out.

If that matters on your network, use "Enter with the remote" on the TV instead, or a device token
(below), which needs no typing at all.

## Proxy sign-in on the TV

- The proxy's own login page runs in an Android WebView on the TV. Foyarr reads the visible form,
  sends a description to the phone and fills the values back in. It never stores the email,
  password or one-time code.
- File and content access, pop-up windows and mixed content are off in the WebView. Links to
  anything other than `http`/`https` are blocked. Certificate errors cancel the page load; there is
  no "continue anyway". (Instrumented tests can pin one test certificate by its SHA-256; the
  release app never sets this.)
- After sign-in, cookies are copied from the WebView for the server host only. The app's cookie jar
  sends them only to that exact host and only over HTTPS; never to subdomains, other hosts or plain HTTP.

## Device tokens (custom headers)

The advanced options can add headers to every request to the server, with presets for Pangolin
(`P-Access-Token-Id`, `P-Access-Token`), Cloudflare service tokens (`CF-Access-Client-Id`,
`CF-Access-Client-Secret`) and NetBird (`X-Foyarr-Token`, or any name the admin chooses there except
`Authorization`). Whoever holds such a token gets past the proxy without a second
factor; the screen says so. The values are stored encrypted (below) and never logged.

## Seerr (requests)

- **With the plugin Foyarr Companion** the TV knows neither Seerr's address nor its key. It only talks to
  Jellyfin, with the profile's own sign-in, and pictures come from there too.
- **Without it** an admin enters Seerr's address and API key on the TV. That key can do everything in Seerr, so
  the app recommends the plugin for TVs outside the household. Address, key and the two optional headers for a
  proxy in front of Seerr are stored encrypted (below), are never shown again and never logged.
- Key and headers go to Seerr's own host only, the Jellyfin server's headers, cookies and token never there, and
  a redirect to another host gets none of them.

## Storage on the TV

- Cookies, the Jellyfin token, custom headers and everything else the app keeps are stored encrypted
  with AES-256-GCM. The values are encrypted with a random data key; the data key itself is stored
  encrypted with a key that lives in the Android Keystore (`foyarr-secrets`) and cannot be
  exported. The deprecated `EncryptedSharedPreferences` is not used.
- The data key and each value are decrypted once and then kept in the app's memory while it runs,
  because every Keystore operation is slow on TV boxes and the cookies are needed for every request.
  They were in memory during use anyway (request headers); on the disk they are always encrypted.
- A stored value is deleted only when it is not genuine or has a wrong format. If the Keystore does
  not answer, the app tries again and keeps the files.
- The files are in `noBackupFilesDir`, and Android backup is off, so they do not leave the device.
- Jellyfin passwords are never stored.
- Profile PINs are stored only as a salted slow hash: PBKDF2-HMAC-SHA256, 60,000 iterations, a
  random 16-byte salt per PIN, compared in constant time. A 4-digit PIN has only 10,000 values,
  so the hash alone would not stop someone who has the files; the lockout does the real work:
  after 5 wrong tries the profile waits 30 seconds, and each further wrong try doubles the wait,
  up to 30 minutes. The count and the wait are stored, so restarting the app does not reset them,
  and neither does changing the TV's clock: the wait is measured by the time since the TV started.
  Only after a restart of the TV does its clock count.
  A PIN keeps children and guests out of a profile on a shared TV; it is not a protection against
  someone with developer access to the device.
- When Android closes the app in the background, it keeps where the person was (ids of titles,
  names of genres and folders, the search text) in its memory, for this app only. Nobody is signed
  in then: the profile picker comes first, and a profile with a PIN asks for it before its place
  opens. In a kids' profile an adult's PIN stays before every other profile.
- Each profile's Jellyfin token is stored separately and is only sent while that profile is open.
  Removing a profile ends its session on the server.
- Removing or signing out a PIN-protected profile asks for its PIN first. "Sign out of this
  server" removes every profile, so it asks for the PIN of every protected one in turn. A PIN typed
  to open a profile's options covers removing it from that menu; once someone is inside a profile,
  signing it out asks again.
- "Forgot PIN" asks for the profile's Jellyfin password and checks it by signing in to Jellyfin.
  If it is right, the PIN is removed, the new token replaces the old one and the old session is
  ended. The password is never stored. A PIN on a Jellyfin account without a password therefore
  protects little; the screen cannot tell the two cases apart without asking the server.
- Playback positions the server could not receive (no network, proxy session expired) are kept in
  the same encrypted storage, per profile, until they are sent. They contain item ids, positions
  and times, nothing else.

## Network

- One OkHttp client for everything, video included. The Jellyfin token goes in the
  `Authorization: MediaBrowser …` header, never in a URL, so it does not end up in proxy or server
  access logs. If a server puts an `api_key` into a transcoding URL, the app removes it before use.
- An expired proxy session is recognised on every response and leads to "Sign in once more",
  never to a wrong-password or "server not found" message.
- Plain HTTP to the Jellyfin server is allowed, because many home servers have no certificate.
  With a proxy in front, the address is normally HTTPS anyway.

## Logs

The app keeps a short log in memory; the phone page can download it ("Help me test"). Every line is
redacted before it is stored: the server host, cookies, tokens, pairing codes, every value typed
on the phone, and anything that looks like an email address are replaced by `<redacted>`.
Stack traces are not logged, only exception class and redacted message.

## Updates inside the app

Foyarr looks for new versions only in the release list of `BlackRelaxoo/foyarr` on GitHub, over HTTPS.
Three checks stand between a file and the TV:

- **The checksum** from the release (`foyarr-<version>.apk.sha256`). It catches a broken download, nothing
  more: whoever could replace the APK could replace the checksum as well.
- **The key.** Foyarr compares the package name and the signing certificates of the downloaded APK with
  its own before it hands the file to Android's installer (`update/SameKey.kt`). Any difference ends the
  update, nothing is installed.
- **Android itself** refuses an update that is not signed with the key of the installed app, and it asks
  the person before it installs anything.

So a stranger who took over the releases could not bring a changed Foyarr onto a TV without the signing
key too. A first installation has no such protection: get the APK only from the releases page.

## Reporting a problem

Privately, see [SECURITY.md](../SECURITY.md). Please do not open a public issue for it.
