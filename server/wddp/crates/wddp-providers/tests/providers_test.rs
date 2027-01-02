use wddp_providers::audiobook::AudiobookBayProvider;
use wddp_providers::ebook::AnnasArchiveProvider;

#[test]
fn test_audiobookbay_html_search_parsing() {
    let sample_html = r#"
    <div class="post">
        <div class="postTitle">
            <h2><a href="/audio-books/the-way-of-kings-brandon-sanderson/">The Way of Kings - Brandon Sanderson</a></h2>
        </div>
        <div class="postContent">
            <img src="https://example.com/cover.jpg" />
            <p style='text-align:center;'>Format: <span style='color:#a00;'>M4B</span> / Bitrate: <span style='color:#a00;'>Mixed</span><br />File Size: <span style='color:#00f;'>4.39</span> GBs</p>
        </div>
        <div class="postInfo">
            Language: English
            Category: Fantasy&nbsp;Audiobooks<br/>
        </div>
    </div>
    "#;

    let items = AudiobookBayProvider::parse_search_html(sample_html, "https://audiobookbay.lu");
    assert_eq!(items.len(), 1);
    assert_eq!(items[0].title, "The Way of Kings - Brandon Sanderson");
    assert_eq!(
        items[0].detail_url,
        "https://audiobookbay.lu/audio-books/the-way-of-kings-brandon-sanderson/"
    );
    assert_eq!(
        items[0].cover_url,
        Some("https://example.com/cover.jpg".to_string())
    );
    assert_eq!(items[0].format, Some("m4b".to_string()));
    assert_eq!(items[0].filesize_display, Some("4.39 GB".to_string()));
    assert_eq!(items[0].filesize_bytes, Some(4_390_000_000));
}

#[test]
fn test_audiobookbay_magnet_assembly() {
    let detail_html = r#"
    <table>
        <tr><td>Info Hash:</td><td>4a12bc3456de7890abcdef1234567890abcdef12</td></tr>
        <tr><td>Announce URL:</td><td>udp://tracker.openbittorrent.com:80/announce</td></tr>
        <tr><td>Tracker:</td><td>udp://tracker.opentrackr.org:1337/announce</td></tr>
    </table>
    "#;

    let (magnet, hash, trackers) = AudiobookBayProvider::extract_magnet(detail_html, "The Way of Kings")
        .expect("extract magnet");

    assert_eq!(hash, "4a12bc3456de7890abcdef1234567890abcdef12");
    assert_eq!(trackers.len(), 2);
    assert!(magnet.starts_with("magnet:?xt=urn:btih:4a12bc3456de7890abcdef1234567890abcdef12"));
    assert!(magnet.contains("&dn=The%20Way%20of%20Kings"));
    assert!(magnet.contains("&tr=udp%3A%2F%2Ftracker.openbittorrent.com%3A80%2Fannounce"));
}

#[test]
fn test_audiobookbay_ban_detection() {
    assert!(AudiobookBayProvider::is_banned_or_challenged("<h1>You are banned from accessing this site</h1>"));
    assert!(AudiobookBayProvider::is_banned_or_challenged("<div>Too many requests. Please wait.</div>"));
    assert!(AudiobookBayProvider::is_banned_or_challenged("<html><title>Just a moment...</title></html>"));
    assert!(!AudiobookBayProvider::is_banned_or_challenged("<div class='post'><div class='postTitle'>Normal</div></div>"));
    // Ensure titles/content with "just a moment" or "access denied" don't falsely trip the ban detector when post is present
    assert!(!AudiobookBayProvider::is_banned_or_challenged("<div class='post'><div class='postTitle'>Just a moment in time</div></div>"));
    assert!(!AudiobookBayProvider::is_banned_or_challenged("<table><tr><td>Info Hash:</td><td>4a12bc3456de7890abcdef1234567890abcdef12</td></tr><tr><td>Wait just a moment</td></tr></table>"));
}

#[test]
fn test_annas_challenge_detection() {
    assert!(AnnasArchiveProvider::is_challenge_page("<title>DDoS-Guard</title>", 403));
    assert!(AnnasArchiveProvider::is_challenge_page("<html><div class='cf-turnstile'></div></html>", 200));
    assert!(!AnnasArchiveProvider::is_challenge_page("<html><div class='results'>Normal results</div></html>", 200));
}

#[test]
fn test_audiobooksbee_parsing() {
    let sample = "The Way of Kings By Brandon Sanderson";
    let (title, author) = if let Some(idx) = sample.to_lowercase().find(" by ") {
        let (t, a) = sample.split_at(idx);
        (t.trim().to_string(), a[4..].trim().to_string())
    } else {
        (sample.to_string(), String::new())
    };

    assert_eq!(title, "The Way of Kings");
    assert_eq!(author, "Brandon Sanderson");
}

#[test]
fn test_archive_json_parsing() {
    let json_sample = r#"{
        "response": {
            "docs": [
                {
                    "identifier": "testbook123",
                    "title": "A Journey to the Center of the Earth",
                    "creator": ["Jules Verne"],
                    "year": "1864",
                    "format": ["EPUB", "PDF"]
                }
            ]
        }
    }"#;

    let v: serde_json::Value = serde_json::from_str(json_sample).unwrap();
    let docs = v["response"]["docs"].as_array().unwrap();
    assert_eq!(docs.len(), 1);
    assert_eq!(docs[0]["identifier"], "testbook123");
    assert_eq!(docs[0]["title"], "A Journey to the Center of the Earth");
    assert_eq!(docs[0]["creator"][0], "Jules Verne");
}
