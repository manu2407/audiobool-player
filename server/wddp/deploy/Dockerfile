# Build stage
FROM rust:1.80-slim-bookworm AS builder

WORKDIR /usr/src/wddp

# Install build dependencies
RUN apt-get update && apt-get install -y --no-install-recommends \
    pkg-config \
    libssl-dev \
    && rm -rf /var/lib/apt/lists/*

COPY . .

RUN cargo build --release --bin wddp-server

# Runtime stage
FROM debian:bookworm-slim

RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates \
    && rm -rf /var/lib/apt/lists/*

# Run as non-root user
RUN useradd -u 10001 -m -s /bin/sh wddp

WORKDIR /data
RUN chown -R wddp:wddp /data

COPY --from=builder /usr/src/wddp/target/release/wddp-server /usr/local/bin/wddp-server

USER wddp

ENV DATA_DIR=/data \
    PORT=8765 \
    RUST_LOG=info

VOLUME ["/data"]

EXPOSE 8765

ENTRYPOINT ["/usr/local/bin/wddp-server"]
