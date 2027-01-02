use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};
use thiserror::Error;
use url::Url;

#[derive(Debug, Error)]
pub enum SafeFetchError {
    #[error("Not a valid web (http/https) link: {0}")]
    InvalidProtocol(String),
    #[error("Invalid URL format: {0}")]
    InvalidUrl(String),
    #[error("DNS resolution failed for host: {0}")]
    DnsLookupFailed(String),
    #[error("Forbidden link pointing to private or reserved network: {0}")]
    PrivateIpBlocked(String),
    #[error("Too many redirects (max 5)")]
    TooManyRedirects,
    #[error("HTTP transport error: {0}")]
    Http(#[from] reqwest::Error),
}

/// Evaluates if an IPv4 address belongs to a private, loopback, link-local, or reserved range.
/// Faithfully reproduces RaveBSD's v4Private().
pub fn is_private_v4(ip: Ipv4Addr) -> bool {
    let octets = ip.octets();
    let a = octets[0];
    let b = octets[1];

    if a == 0 || a == 10 || a == 127 || a >= 224 {
        return true;
    }
    // CGNAT (RFC 6598) 100.64.0.0/10 (also used by Tailscale)
    if a == 100 && (64..=127).contains(&b) {
        return true;
    }
    // Link-local 169.254.0.0/16
    if a == 169 && b == 254 {
        return true;
    }
    // Private-use 172.16.0.0/12
    if a == 172 && (16..=31).contains(&b) {
        return true;
    }
    // Private-use 192.168.0.0/16
    if a == 192 && b == 168 {
        return true;
    }
    // Benchmark testing 198.18.0.0/15
    if a == 198 && (b == 18 || b == 19) {
        return true;
    }

    false
}

/// Evaluates if an IPv6 address is private, loopback, unique-local, link-local, or 6to4/NAT64/Teredo.
/// Faithfully reproduces RaveBSD's isPrivateIp() for IPv6.
pub fn is_private_v6(ip: Ipv6Addr) -> bool {
    let seg = ip.segments();

    // Loopback ::1
    if ip.is_loopback() {
        return true;
    }
    // Unspecified ::
    if ip.is_unspecified() {
        return true;
    }

    // IPv4-compatible (::a.b.c.d) or IPv4-mapped (::ffff:a.b.c.d)
    if seg[0] == 0 && seg[1] == 0 && seg[2] == 0 && seg[3] == 0 && seg[4] == 0 {
        if seg[5] == 0 || seg[5] == 0xffff {
            let v4 = Ipv4Addr::new(
                (seg[6] >> 8) as u8,
                (seg[6] & 0xff) as u8,
                (seg[7] >> 8) as u8,
                (seg[7] & 0xff) as u8,
            );
            return is_private_v4(v4);
        }
    }

    // NAT64 64:ff9b::/96
    if seg[0] == 0x0064 && seg[1] == 0xff9b && seg[2] == 0 && seg[3] == 0 && seg[4] == 0 && seg[5] == 0 {
        let v4 = Ipv4Addr::new(
            (seg[6] >> 8) as u8,
            (seg[6] & 0xff) as u8,
            (seg[7] >> 8) as u8,
            (seg[7] & 0xff) as u8,
        );
        return is_private_v4(v4);
    }

    // 6to4 2002::/16
    if seg[0] == 0x2002 {
        let v4 = Ipv4Addr::new(
            (seg[1] >> 8) as u8,
            (seg[1] & 0xff) as u8,
            (seg[2] >> 8) as u8,
            (seg[2] & 0xff) as u8,
        );
        return is_private_v4(v4);
    }

    // Teredo (2001::/32) and documentation (2001:db8::/32)
    if seg[0] == 0x2001 && (seg[1] == 0 || seg[1] == 0x0db8) {
        return true;
    }

    // Discard prefix 0100::/64
    if seg[0] == 0x0100 && seg[1] == 0 && seg[2] == 0 && seg[3] == 0 {
        return true;
    }

    // Unique local fc00::/7 (fc00:: or fd00::)
    if (seg[0] & 0xfe00) == 0xfc00 {
        return true;
    }
    // Link-local unicast fe80::/10
    if (seg[0] & 0xffc0) == 0xfe80 {
        return true;
    }
    // Site-local fec0::/10 (deprecated)
    if (seg[0] & 0xffc0) == 0xfec0 {
        return true;
    }
    // Multicast ff00::/8
    if (seg[0] & 0xff00) == 0xff00 {
        return true;
    }

    false
}

pub fn is_private_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => is_private_v4(v4),
        IpAddr::V6(v6) => is_private_v6(v6),
    }
}

/// Asserts that a target URL is public, rejecting RFC 1918/4193 addresses.
pub async fn assert_public_url(raw_url: &str) -> Result<Url, SafeFetchError> {
    let parsed = Url::parse(raw_url).map_err(|e| SafeFetchError::InvalidUrl(e.to_string()))?;
    if parsed.scheme() != "http" && parsed.scheme() != "https" {
        return Err(SafeFetchError::InvalidProtocol(parsed.scheme().to_string()));
    }

    let host_str = parsed
        .host_str()
        .ok_or_else(|| SafeFetchError::InvalidUrl("Missing host".to_string()))?;

    // Direct IP address check
    if let Ok(ip) = host_str.parse::<IpAddr>() {
        if is_private_ip(ip) {
            return Err(SafeFetchError::PrivateIpBlocked(ip.to_string()));
        }
        return Ok(parsed);
    }

    // DNS lookup
    let addrs: Vec<std::net::SocketAddr> = tokio::net::lookup_host(format!("{}:80", host_str))
        .await
        .map_err(|_| SafeFetchError::DnsLookupFailed(host_str.to_string()))?
        .collect();

    if addrs.is_empty() {
        return Err(SafeFetchError::DnsLookupFailed(host_str.to_string()));
    }

    for addr in addrs {
        if is_private_ip(addr.ip()) {
            return Err(SafeFetchError::PrivateIpBlocked(addr.ip().to_string()));
        }
    }

    Ok(parsed)
}
