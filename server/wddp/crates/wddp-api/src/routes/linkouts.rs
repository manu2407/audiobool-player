use axum::extract::Query;
use axum::Json;
use serde::{Deserialize, Serialize};

#[derive(Debug, Deserialize)]
pub struct LinkoutQuery {
    pub q: Option<String>,
}

#[derive(Debug, Serialize)]
pub struct LinkoutCatalog {
    pub ebooks: Vec<LinkoutItem>,
    pub audiobooks: Vec<LinkoutItem>,
}

#[derive(Debug, Serialize)]
pub struct LinkoutItem {
    pub name: String,
    pub url: String,
}

pub async fn get_linkouts(Query(params): Query<LinkoutQuery>) -> Json<LinkoutCatalog> {
    let q_encoded = params.q.as_deref().map(urlencoding::encode).unwrap_or_default();

    let substitute = |template: &str| {
        if q_encoded.is_empty() {
            template.to_string()
        } else {
            template.replace("{q}", &q_encoded)
        }
    };

    let ebooks_raw = [
        ("Z-Library", "https://z-lib.gd/s/{q}"),
        ("Ocean of PDF", "https://oceanofpdf.com/?s={q}"),
        ("Liber3", "https://liber3.eth.limo/#/search?q={q}"),
        ("Standard Ebooks", "https://standardebooks.org/ebooks?query={q}"),
        ("PDF Drive", "https://www.pdfdrive.com/search?q={q}"),
        ("Manybooks", "https://manybooks.net/search-book?search={q}"),
        ("Open Library", "https://openlibrary.org/search?q={q}"),
        ("HathiTrust", "https://babel.hathitrust.org/cgi/ls?q1={q};anyall1=phrase;lmt=ft"),
        ("Wikisource", "https://en.wikisource.org/w/index.php?search={q}"),
        ("Feedbooks", "https://www.feedbooks.com/search?query={q}"),
        ("Smashwords", "https://www.smashwords.com/books/search?query={q}"),
        ("Faded Page", "https://www.fadedpage.com/csearch.php?title={q}"),
        ("Planet eBook", "https://www.planetebook.com/?s={q}"),
        ("Free-Ebooks.net", "https://www.free-ebooks.net/search/{q}"),
        ("Bookshare", "https://www.bookshare.org/search?keyword={q}"),
        ("DOAB", "https://directory.doabooks.org/discover?query={q}"),
        ("Unglue.it", "https://unglue.it/search/?q={q}"),
        ("Libby", "https://libbyapp.com/search/query-{q}/page-1"),
        ("Hoopla", "https://www.hoopladigital.com/search?q={q}"),
        ("BookBub", "https://www.bookbub.com/search?search={q}"),
        ("Kobo", "https://www.kobo.com/search?query={q}"),
        ("Google Books", "https://www.google.com/search?tbm=bks&q={q}"),
        ("Baen Free Library", "https://www.baen.com/catalogsearch/result/?q={q}"),
        ("Wattpad", "https://www.wattpad.com/search/{q}"),
    ];

    let audiobooks_raw = [
        ("AudioAZ", "https://audioaz.com/en/search?q={q}"),
        ("Tokybook", "https://tokybook.com/?s={q}"),
        ("GoldenAudiobook", "https://goldenaudiobook.net/?s={q}"),
        ("Fulllengthaudiobooks", "https://fulllengthaudiobooks.net/?s={q}"),
        ("Hdaudiobooks", "https://hdaudiobooks.net/?s={q}"),
        ("Archive.org audio", "https://archive.org/search?query={q}&and[]=mediatype%3A%22audio%22"),
        ("Loyal Books", "https://www.loyalbooks.com/search?q={q}"),
        ("Lit2Go", "https://etc.usf.edu/lit2go/search/?q={q}"),
        ("Open Culture", "https://www.openculture.com/?s={q}"),
        ("Libby", "https://libbyapp.com/search/query-{q}/page-1"),
        ("Hoopla", "https://www.hoopladigital.com/search?q={q}"),
        ("Audible", "https://www.audible.com/search?keywords={q}"),
    ];

    let ebooks = ebooks_raw
        .iter()
        .map(|(name, url)| LinkoutItem {
            name: name.to_string(),
            url: substitute(url),
        })
        .collect();

    let audiobooks = audiobooks_raw
        .iter()
        .map(|(name, url)| LinkoutItem {
            name: name.to_string(),
            url: substitute(url),
        })
        .collect();

    Json(LinkoutCatalog { ebooks, audiobooks })
}
