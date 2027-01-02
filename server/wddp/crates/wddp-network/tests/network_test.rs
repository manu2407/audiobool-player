use std::net::{Ipv4Addr, Ipv6Addr};
use wddp_network::*;

#[test]
fn test_ssrf_private_v4_detection() {
    assert!(is_private_ip(std::net::IpAddr::V4(Ipv4Addr::new(127, 0, 0, 1))));
    assert!(is_private_ip(std::net::IpAddr::V4(Ipv4Addr::new(10, 0, 1, 5))));
    assert!(is_private_ip(std::net::IpAddr::V4(Ipv4Addr::new(192, 168, 1, 1))));
    assert!(is_private_ip(std::net::IpAddr::V4(Ipv4Addr::new(172, 16, 0, 1))));
    assert!(is_private_ip(std::net::IpAddr::V4(Ipv4Addr::new(172, 31, 255, 255))));
    assert!(is_private_ip(std::net::IpAddr::V4(Ipv4Addr::new(169, 254, 169, 254)))); // AWS/cloud metadata
    assert!(is_private_ip(std::net::IpAddr::V4(Ipv4Addr::new(100, 64, 0, 1)))); // CGNAT / Tailscale

    // Public addresses must be allowed
    assert!(!is_private_ip(std::net::IpAddr::V4(Ipv4Addr::new(8, 8, 8, 8))));
    assert!(!is_private_ip(std::net::IpAddr::V4(Ipv4Addr::new(1, 1, 1, 1))));
    assert!(!is_private_ip(std::net::IpAddr::V4(Ipv4Addr::new(140, 82, 121, 4))));
}

#[test]
fn test_ssrf_private_v6_detection() {
    assert!(is_private_ip(std::net::IpAddr::V6(Ipv6Addr::LOCALHOST)));
    assert!(is_private_ip(std::net::IpAddr::V6(Ipv6Addr::UNSPECIFIED)));
    assert!(is_private_ip(std::net::IpAddr::V6("fc00::1".parse().unwrap())));
    assert!(is_private_ip(std::net::IpAddr::V6("fe80::1".parse().unwrap())));
    assert!(is_private_ip(std::net::IpAddr::V6("::ffff:192.168.1.1".parse().unwrap()))); // IPv4-mapped private

    // Public IPv6
    assert!(!is_private_ip(std::net::IpAddr::V6("2001:4860:4860::8888".parse().unwrap())));
}

#[test]
fn test_host_gap_ms_matches_ravebsd() {
    assert_eq!(TrafficController::host_gap_ms("audiobookbay.lu"), 1500);
    assert_eq!(TrafficController::host_gap_ms("www.audiobookbay.lu"), 1500);
    assert_eq!(TrafficController::host_gap_ms("annas-archive.gl"), 1000);
    assert_eq!(TrafficController::host_gap_ms("forum.mobilism.org"), 1000);
    assert_eq!(TrafficController::host_gap_ms("libgen.li"), 300);
    assert_eq!(TrafficController::host_gap_ms("example.com"), 0);
}

#[tokio::test]
async fn test_rank_mirrors_cooldown_and_latency() {
    let breaker = CircuitBreaker::new();
    let static_list = vec![
        "https://a.li".to_string(),
        "https://b.li".to_string(),
        "https://c.li".to_string(),
    ];

    // No health: retains original order
    let initial = rank_mirrors(&static_list, &breaker).await;
    assert_eq!(initial, static_list);

    // Observed latency wins: c.li (100ms) beats b.li (900ms)
    breaker.note_success("c.li", 100).await;
    breaker.note_success("b.li", 900).await;
    let ranked = rank_mirrors(&static_list, &breaker).await;
    assert_eq!(ranked, vec!["https://c.li", "https://b.li", "https://a.li"]);

    // Bot challenge on c.li cools it down
    breaker.note_bot_challenge("c.li").await;
    let after_block = rank_mirrors(&static_list, &breaker).await;
    assert!(!after_block.contains(&"https://c.li".to_string()));
    assert_eq!(after_block, vec!["https://b.li", "https://a.li"]);
}
