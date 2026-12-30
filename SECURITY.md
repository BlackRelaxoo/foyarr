# Security policy

## Reporting a vulnerability

**Please do not open a public issue.** Report it privately through GitHub:

1. Open the [Security tab](https://github.com/BlackRelaxoo/foyarr/security) of this repository.
2. Choose **Report a vulnerability** (you need a GitHub account):
   <https://github.com/BlackRelaxoo/foyarr/security/advisories/new>

Only the maintainer sees the report. Helpful are the version of Foyarr, the device and its Android
version, the steps to repeat it, and what someone could do with it. Please leave out real server
addresses, email addresses, passwords and tokens; made-up ones such as `jellyfin.example.com` are enough.

Foyarr is a hobby project of one person. You will get an answer as soon as possible, without a promised
time. Please wait with publishing details until a fixed version is out. There is no reward, but you are
named in the release notes if you like.

## Supported versions

Only the newest release on the [releases page](https://github.com/BlackRelaxoo/foyarr/releases) gets
fixes.

## What belongs here

- Reading or changing what is typed on the phone page, beyond the limits described in
  [docs/SECURITY.md](docs/SECURITY.md)
- Cookies, tokens or passwords that reach another host, a log or another app
- Ways around a profile's PIN or out of a kids' profile without developer access to the TV
- An update that Foyarr would install although it does not come from this repository or is signed with
  another key
- Problems in the build and release workflows

Faults of Jellyfin, Cloudflare Access, Pangolin, NetBird or Seerr themselves belong to those projects.
