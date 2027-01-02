FROM rust:1.97-alpine AS builder
# aws-lc-sys (pulled in by librqbit's rustls backend) needs a C toolchain.
RUN apk add --no-cache musl-dev pkgconfig cmake make g++ perl linux-headers
WORKDIR /build

# The unified server links the embedded WDDP crates, so the build context is
# the repository root (see docker-compose.yml).
COPY wddp-protocol ./wddp-protocol
COPY kestrel-audio/Cargo.toml kestrel-audio/Cargo.lock ./kestrel-audio/
COPY kestrel-audio/src ./kestrel-audio/src
RUN cargo build --release --locked --manifest-path kestrel-audio/Cargo.toml \
    || cargo build --release --manifest-path kestrel-audio/Cargo.toml

FROM alpine:3.21
RUN apk add --no-cache ca-certificates tzdata
WORKDIR /app
COPY --from=builder /build/kestrel-audio/target/release/kestrel-audio /usr/local/bin/kestrel-audio
COPY kestrel-audio/web ./web

ENV KESTREL_BIND=0.0.0.0 \
    KESTREL_PORT=8484 \
    KESTREL_LIBRARY_DIR=/audiobooks \
    KESTREL_DATA_DIR=/data \
    KESTREL_INCOMING_DIR=/data/incoming \
    KESTREL_TORRENT_STATE_DIR=/data/torrents \
    KESTREL_WEB_DIR=/app/web \
    KESTREL_WORKERS=2 \
    KESTREL_CHUNK_KB=64 \
    KESTREL_SQLITE_CACHE_KB=4096 \
    KESTREL_MAX_DOWNLOADS=1 \
    KESTREL_DOWNLOAD_CONNECTIONS=4 \
    KESTREL_DOWNLOAD_PEERS=50 \
    KESTREL_DOWNLOAD_IDLE_STOP_SECS=600 \
    KESTREL_MAX_DOWNLOAD_BYTES=21474836480 \
    MALLOC_ARENA_MAX=2

VOLUME ["/audiobooks", "/data"]
EXPOSE 8484
ENTRYPOINT ["/usr/local/bin/kestrel-audio"]
