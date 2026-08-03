#!/usr/bin/env bash
# Regenerates the committed scanner/metadata test fixtures in crates/fixtures.
#
# The M4B narrator/series tags are written by a lofty helper (examples/
# tag_m4b_fixture) because ffmpeg drops freeform `----:com.apple.iTunes:`
# atoms from the mov muxer.
#
# Run from the repository root:
#   ./crates/fixtures/generate.sh
set -euo pipefail

FIXTURES="$(cd "$(dirname "$0")" && pwd)"

mkdir -p "$FIXTURES"
cd "$FIXTURES"

# --- Cover art --------------------------------------------------------------
ffmpeg -y -loglevel error -f lavfi -i color=c=0x3366cc:s=320x320 -frames:v 1 cover.png

# --- Shared audio base: 3.0 s mono silence at 44.1 kHz ----------------------
AUDIO_SOURCE="anullsrc=r=44100:cl=mono"

# --- MP3 with ID3v2 tags + embedded JPEG cover ------------------------------
ffmpeg -y -loglevel error -f lavfi -i "$AUDIO_SOURCE" -i cover.png \
  -map 0:a -map 1:v -disposition:v:0 attached_pic \
  -c:a libmp3lame -b:a 128k -c:v mjpeg -q:v 3 -t 3 \
  -metadata title="The Test Book" \
  -metadata artist="Ada Author" \
  -metadata 'TXXX:Narrator=Nancy Voice' \
  -metadata 'TXXX:Series=Test Series' \
  tagged_book.mp3

# --- M4A with tags, no cover -------------------------------------------------
ffmpeg -y -loglevel error -f lavfi -i "$AUDIO_SOURCE" \
  -c:a aac -b:a 96k -t 3 -f ipod \
  -metadata title="The Test Book" \
  -metadata artist="Ada Author" \
  tagged_book.m4a

# --- M4B base (narrator/series written by lofty helper below) ----------------
ffmpeg -y -loglevel error -f lavfi -i "$AUDIO_SOURCE" -i cover.png \
  -map 0:a -map 1:v -disposition:v:0 attached_pic \
  -c:a aac -b:a 96k -c:v mjpeg -q:v 3 -t 3 -f ipod \
  -metadata title="The Test Book" \
  -metadata artist="Ada Author" \
  tagged_book_raw.m4b

# --- MP4 audio track with tags, no cover -------------------------------------
ffmpeg -y -loglevel error -f lavfi -i "$AUDIO_SOURCE" \
  -c:a aac -b:a 96k -t 3 -f mp4 \
  -metadata title="The Test Book" \
  -metadata artist="Ada Author" \
  audio_track.mp4

# --- Opus with Vorbis-comment tags -------------------------------------------
ffmpeg -y -loglevel error -f lavfi -i "$AUDIO_SOURCE" \
  -c:a libopus -b:a 64k -t 3 \
  -metadata title="The Test Book" \
  -metadata artist="Ada Author" \
  -metadata NARRATOR="Nancy Voice" \
  -metadata SERIES="Test Series" \
  tagged_book.opus

# --- Untagged MP3 ------------------------------------------------------------
ffmpeg -y -loglevel error -f lavfi -i "$AUDIO_SOURCE" \
  -c:a libmp3lame -b:a 128k -t 3 \
  untagged.mp3

# --- Chapter markers file (shared by the chaptered fixtures) -----------------
cat > chaps.txt <<'EOF'
;FFMETADATA1
[CHAPTER]
TIMEBASE=1/1000
START=0
END=1000
title=Intro
[CHAPTER]
TIMEBASE=1/1000
START=1000
END=2000
title=Chapter One
[CHAPTER]
TIMEBASE=1/1000
START=2000
END=3000
title=Chapter Two
EOF

# --- MP3 with embedded ID3v2.4 CHAP/CTOC chapter frames -----------------------
ffmpeg -y -loglevel error -f lavfi -i "$AUDIO_SOURCE" \
  -i chaps.txt -map_metadata 1 \
  -c:a libmp3lame -b:a 128k -t 3 \
  chaptered_book.mp3

# --- M4B with an embedded Nero chpl chapter box -------------------------------
ffmpeg -y -loglevel error -f lavfi -i "$AUDIO_SOURCE" \
  -i chaps.txt -map_metadata 1 -map_chapters 1 \
  -c:a aac -b:a 96k -t 3 -f ipod \
  chaptered_book.m4b

# --- Broken file: truncated copy of the tagged MP3 ---------------------------
SIZE="$(stat -c %s tagged_book.mp3)"
head -c $((SIZE * 40 / 100)) tagged_book.mp3 > broken.mp3

# --- Garbage with a supported extension --------------------------------------
dd if=/dev/urandom of=garbage.mp3 bs=4096 count=2 2>/dev/null

# --- Unsupported files --------------------------------------------------------
echo "not audio" > unsupported.txt
echo "%PDF-1.4 fake" > notes.pdf
cp cover.png image.jpg
ffmpeg -y -loglevel error -f lavfi -i "$AUDIO_SOURCE" -c:a flac -t 3 music.flac

# --- M4B narrator/series freeform atoms via lofty ----------------------------
if [ "${SKIP_LOFTY_TAG:-0}" != "1" ]; then
  cargo run --quiet --manifest-path "$FIXTURES/../library/Cargo.toml" \
    --example tag_m4b_fixture -- "$FIXTURES/tagged_book_raw.m4b" "$FIXTURES/tagged_book.m4b"
else
  mv tagged_book_raw.m4b tagged_book.m4b
fi
rm -f tagged_book_raw.m4b

echo "fixtures generated in $FIXTURES"
