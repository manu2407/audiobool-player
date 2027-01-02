#!/usr/bin/env bash
# Kestrel smoke test: starts a throwaway server and exercises the core APIs.
# No network access is required unless KESTREL_SMOKE_NETWORK=1.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FIXTURE="$ROOT/tests/fixtures/track.mp3"
BODY=""
PID=""
PASS=0
FAIL=0

if [[ ! -f "$FIXTURE" ]]; then
  echo "Missing fixture: $FIXTURE" >&2
  exit 1
fi

BIN="${KESTREL_BIN:-}"
if [[ -z "$BIN" ]]; then
  for candidate in target/release/kestrel-audio target/debug/kestrel-audio; do
    if [[ -x "$ROOT/$candidate" ]]; then
      BIN="$ROOT/$candidate"
      break
    fi
  done
fi
if [[ ! -x "$BIN" ]]; then
  echo "No Kestrel binary found. Build first: cargo build --release" >&2
  exit 1
fi

TMP="$(mktemp -d)"
trap 'if [[ -n "$PID" ]]; then kill "$PID" 2>/dev/null || true; wait "$PID" 2>/dev/null || true; fi; rm -rf "$TMP"' EXIT
BODY="$TMP/body.json"

PORT="${KESTREL_SMOKE_PORT:-$(python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1",0)); print(s.getsockname()[1]); s.close()')}"
LIB="$TMP/library"
DATA="$TMP/data"
mkdir -p "$LIB/Smoke Author - Smoke Book" "$DATA/incoming" "$DATA/torrents" "$DATA/covers"
cp "$FIXTURE" "$LIB/Smoke Author - Smoke Book/01 - Track One.mp3"
cp "$FIXTURE" "$LIB/Smoke Author - Smoke Book/02 - Track Two.mp3"

ok() { printf '  \033[32mPASS\033[0m  %s\n' "$1"; PASS=$((PASS + 1)); }
fail() { printf '  \033[31mFAIL\033[0m  %s\n' "$1"; FAIL=$((FAIL + 1)); }
assert_eq() {
  if [[ "$2" == "$3" ]]; then ok "$1"; else fail "$1 (got '$2', expected '$3')"; fi
}
jget() {
  python3 -c 'import json,sys; d=json.load(open(sys.argv[1])); print(eval(sys.argv[2], {"d": d}))' "$BODY" "$1"
}
req() {
  local method="$1" path="$2"; shift 2
  curl -sS --max-time 20 -o "$BODY" -w '%{http_code}' -X "$method" \
    "http://127.0.0.1:${PORT}${path}" "$@"
}

echo "==> Starting $BIN on port $PORT"
KESTREL_BIND=127.0.0.1 \
KESTREL_PORT="$PORT" \
KESTREL_LIBRARY_DIR="$LIB" \
KESTREL_DATA_DIR="$DATA" \
KESTREL_INCOMING_DIR="$DATA/incoming" \
KESTREL_TORRENT_STATE_DIR="$DATA/torrents" \
KESTREL_WEB_DIR="$ROOT/web" \
KESTREL_WORKERS=1 \
KESTREL_DOWNLOAD_PEERS=10 \
RUST_LOG=warn \
  "$BIN" > "$TMP/server.log" 2>&1 &
PID=$!

ready=0
for _ in $(seq 1 60); do
  if curl -sf --max-time 1 "http://127.0.0.1:$PORT/api/v1/health" >/dev/null 2>&1; then
    ready=1
    break
  fi
  sleep 0.25
done
if [[ "$ready" != 1 ]]; then
  echo "Server failed to start:" >&2
  cat "$TMP/server.log" >&2
  exit 1
fi

echo "==> Health"
code=$(req GET /api/v1/health)
assert_eq "health returns 200" "$code" "200"
assert_eq "engine is kestrel-rust-axum" "$(jget 'd["engine"]')" "kestrel-rust-axum"
assert_eq "discovery is embedded" "$(jget 'd["discovery"]')" "wddp-embedded"
rss="$(jget 'd["rssMb"]')"
if awk -v v="$rss" 'BEGIN { exit !(v < 100) }'; then ok "idle RSS under 100 MB ($rss MB)"; else fail "idle RSS $rss MB"; fi

echo "==> Library and multi-track"
code=$(req GET /api/v1/books)
assert_eq "list books" "$code" "200"
assert_eq "one book indexed" "$(jget 'len(d["books"])')" "1"
BOOK_ID="$(jget 'd["books"][0]["id"]')"
assert_eq "book title from album tag" "$(jget 'd["books"][0]["title"]')" "Smoke Book"
assert_eq "book has two tracks" "$(jget 'd["books"][0]["trackCount"]')" "2"

code=$(req GET "/api/v1/books/$BOOK_ID/tracks")
assert_eq "list tracks" "$code" "200"
assert_eq "two track rows" "$(jget 'len(d["tracks"])')" "2"
TRACK_PATH="$(jget 'd["tracks"][1]["path"]')"
if [[ -f "$TRACK_PATH" ]]; then ok "track 1 path exists"; else fail "track 1 path missing: $TRACK_PATH"; fi

code=$(curl -sS -o "$TMP/stream.bin" -w '%{http_code}' --max-time 10 \
  "http://127.0.0.1:$PORT/api/v1/books/$BOOK_ID/stream?track=1")
assert_eq "stream track 1" "$code" "200"
if [[ -s "$TMP/stream.bin" ]]; then ok "stream returned bytes"; else fail "stream was empty"; fi

code=$(curl -sS -o "$TMP/range.bin" -D "$TMP/range.h" -w '%{http_code}' --max-time 10 \
  -H 'Range: bytes=0-9' "http://127.0.0.1:$PORT/api/v1/books/$BOOK_ID/stream?track=0")
assert_eq "range request" "$code" "206"
if grep -qi '^content-range: bytes 0-9/' "$TMP/range.h"; then ok "content-range header"; else fail "content-range header missing"; fi
code=$(curl -sS -o /dev/null -w '%{http_code}' --max-time 10 \
  "http://127.0.0.1:$PORT/api/v1/books/$BOOK_ID/stream?track=99")
assert_eq "unknown track is 404" "$code" "404"

code=$(req GET "/api/v1/books/$BOOK_ID/cover")
assert_eq "missing cover is 404" "$code" "404"
code=$(req POST /api/v1/books/rescan)
assert_eq "rescan" "$code" "200"
assert_eq "rescan indexed one book" "$(jget 'd["indexed"]')" "1"

echo "==> Discovery and acquire validation"
code=$(req POST /api/v1/sources/resolve -H 'Content-Type: application/json' \
  --data-binary '{"sourcePage":"http://127.0.0.1/not-audiobookbay","title":"x"}')
assert_eq "resolve rejects non-AudiobookBay hosts" "$code" "502"
code=$(req POST /api/v1/acquire -H 'Content-Type: application/json' \
  --data-binary '{"title":"No source"}')
assert_eq "acquire requires a source" "$code" "400"
code=$(req POST /api/v1/acquire -H 'Content-Type: application/json' \
  --data-binary '{"title":"Bad magnet","magnet":"http://example.com/file"}')
assert_eq "acquire rejects non-magnet URIs" "$code" "400"
code=$(req POST /api/v1/acquire -H 'Content-Type: application/json' \
  --data-binary '{"title":"Private URL","directUrl":"http://127.0.0.1/x"}')
assert_eq "acquire rejects private URLs" "$code" "400"

if [[ "${KESTREL_SMOKE_NETWORK:-0}" == "1" ]]; then
  code=$(req GET '/api/v1/sources/search?q=test&provider=audiobookbay')
  assert_eq "live WDDP search" "$code" "200"
  if python3 -c 'import json,sys; assert isinstance(json.load(open(sys.argv[1]))["results"], list)' "$BODY"; then
    ok "WDDP results is an array"
  else
    fail "WDDP results shape"
  fi
else
  echo "  SKIP  live WDDP search (set KESTREL_SMOKE_NETWORK=1 to enable)"
fi

echo "==> Download jobs"
code=$(req GET /api/v1/downloads)
assert_eq "list downloads" "$code" "200"
assert_eq "no jobs initially" "$(jget 'len(d["jobs"])')" "0"
code=$(req GET /api/v1/downloads/does-not-exist)
assert_eq "missing job is 404" "$code" "404"
code=$(req POST /api/v1/downloads/does-not-exist/pause)
assert_eq "pausing missing job is 400" "$code" "400"
code=$(req GET /api/v1/downloads/does-not-exist/resume)
assert_eq "resume uses POST (GET is 405)" "$code" "405"

echo "==> Wishlist"
code=$(req POST /api/v1/wishlist -H 'Content-Type: application/json' \
  --data-binary '{"asin":"SMOKE001","region":"us","title":"Smoke Wish","authors":["Smoke Author"],"seriesName":null,"seriesPosition":null,"priority":"normal","shelf":"Up Next","notes":""}')
assert_eq "add wishlist item" "$code" "201"
code=$(req GET /api/v1/wishlist)
assert_eq "list wishlist" "$code" "200"
assert_eq "wishlist has one item" "$(jget 'len(d["items"])')" "1"
code=$(req PATCH /api/v1/wishlist/SMOKE001 -H 'Content-Type: application/json' \
  --data-binary '{"priority":"high"}')
assert_eq "patch wishlist item" "$code" "200"
code=$(req DELETE /api/v1/wishlist/SMOKE001)
assert_eq "delete wishlist item" "$code" "204"

echo
if [[ "$FAIL" -eq 0 ]]; then
  printf '\033[32mAll %d smoke checks passed.\033[0m\n' "$PASS"
  exit 0
fi
printf '\033[31m%d of %d checks failed. Server log:\033[0m\n' "$FAIL" "$((PASS + FAIL))"
cat "$TMP/server.log" >&2
exit 1
