use wddp_protocol::*;

#[test]
fn test_capabilities_default() {
    let caps = CapabilitiesResponse::default();
    assert_eq!(caps.protocol, "WDDP/1.0");
    assert!(caps.features.magnets);
    assert!(caps.features.covers);
    assert!(!caps.features.direct_downloads);

    let json = serde_json::to_string(&caps).expect("serialize capabilities");
    let back: CapabilitiesResponse = serde_json::from_str(&json).expect("deserialize capabilities");
    assert_eq!(caps, back);
}

#[test]
fn test_search_request_roundtrip() {
    let json = r#"{
        "protocol": "WDDP/1.0",
        "query": {
            "text": "The Way of Kings",
            "media_type": "all",
            "title": "The Way of Kings",
            "author": "Brandon Sanderson",
            "language": ["English"]
        },
        "filters": {
            "sources": ["libgen", "audiobookbay"],
            "formats": ["epub", "m4b"],
            "year_from": 2010,
            "year_to": 2026,
            "abridged": false
        },
        "options": {
            "max_results": 50,
            "live": true,
            "resolve_magnets": true
        }
    }"#;

    let req: SearchRequest = serde_json::from_str(json).expect("parse search request");
    assert_eq!(req.query.text, "The Way of Kings");
    assert_eq!(req.query.media_type, MediaType::All);
    assert_eq!(req.filters.formats, vec!["epub", "m4b"]);
    assert_eq!(req.options.max_results, 50);
    assert!(req.options.resolve_magnets);
}

#[test]
fn test_search_result_serialization() {
    let res = SearchResult {
        id: "wddp_res_01".to_string(),
        protocol: "WDDP/1.0".to_string(),
        metadata: NormalizedMetadata {
            title: "Dune".to_string(),
            author: "Frank Herbert".to_string(),
            narrator: None,
            series: Some("Dune".to_string()),
            series_number: Some(1.0),
            year: Some(1965),
            format: Some("epub".to_string()),
            filesize_bytes: Some(1024000),
            filesize_display: Some("1.0 MB".to_string()),
            language: Some("English".to_string()),
            isbn: Some("9780441172719".to_string()),
            publisher: Some("Chilton Books".to_string()),
            abridged: Some(false),
            bitrate: None,
        },
        provider: ProviderInfo {
            id: "libgen".to_string(),
            name: "Library Genesis".to_string(),
            media_type: "ebook".to_string(),
        },
        links: ResultLinks {
            source_page: Some("https://example.org/book".to_string()),
            cover_url: Some("/v1/covers/123".to_string()),
            magnet_uri: None,
            direct_url: None,
        },
        availability: ResultAvailability {
            source_page: true,
            magnet: false,
        },
        score: ScoreInfo {
            relevance_band: 5,
            confidence_score: 95.0,
        },
    };

    let json = serde_json::to_string(&res).expect("serialize result");
    assert!(json.contains("Dune"));
    assert!(json.contains("Frank Herbert"));
    assert!(!json.contains("direct_download"));
}
