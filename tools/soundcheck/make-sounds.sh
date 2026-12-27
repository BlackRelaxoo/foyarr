#!/usr/bin/env bash
# Makes the sound check's test sounds (IDEAS W8) in app/src/main/assets/soundcheck/.
# Our own sound: a 660 Hz tone that walks front left, centre, front right, surround right,
# surround left, then a 60 Hz tone on the subwoofer; 0.8 s each, 6 s in all, 5.1 at 48 kHz.
# Encoded with FFmpeg's own encoders; only FFmpeg's output is in the app, not FFmpeg.
# There is no free Dolby Atmos encoder, so there is no Atmos sound.
set -euo pipefail
out="$(cd "$(dirname "$0")/../.." && pwd)/app/src/main/assets/soundcheck"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
w() { echo "between(t,$1,$1+0.8)*sin(PI*(t-$1)/0.8)"; }
tone="0.35*sin(2*PI*660*t)"
# 5.1(side) order: FL FR FC LFE SL SR
exprs="$tone*$(w 0)|$tone*$(w 2)|$tone*$(w 1)|0.6*sin(2*PI*60*t)*$(w 5)|$tone*$(w 4)|$tone*$(w 3)"
ff() { ffmpeg -hide_banner -loglevel error -y "$@"; }
ff -f lavfi -i "aevalsrc=exprs='$exprs':c=5.1(side):s=48000:d=6" -c:a pcm_s16le "$tmp/walk.wav"
mkdir -p "$out"
common=(-fflags +bitexact -map_metadata -1)
ff -i "$tmp/walk.wav" -c:a ac3 -b:a 384k "${common[@]}" "$out/ac3.mka"
ff -i "$tmp/walk.wav" -c:a eac3 -b:a 384k "${common[@]}" "$out/eac3.mka"
ff -i "$tmp/walk.wav" -strict -2 -c:a dca -b:a 768k "${common[@]}" "$out/dts.mka"
ff -i "$tmp/walk.wav" -strict -2 -c:a truehd "${common[@]}" "$out/truehd.mka"
ls -l "$out"
