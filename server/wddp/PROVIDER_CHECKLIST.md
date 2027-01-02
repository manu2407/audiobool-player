# WDDP Provider Migration & Compatibility Checklist

This checklist audits every provider in the original RaveBSD implementation (`src/sources.js`), defining its access policy, anti-bot stance, WDDP implementation strategy, and rate limits.

---

## 1. Provider Compatibility Inventory

| Provider | Media Type | RaveBSD Mechanism | WDDP Stance & Strategy | Output Type | Rate Limit / Host Gap |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **LibGen** | Ebook, Audio (partial) | Mirrors HTML scraping (`req`, `columns[]`, `topics[]`) | **Keep**: Metadata discovery only. Drop file download resolution. Honor SLUM mirror ranking. | Metadata | 300 ms min gap; 1 concurrent |
| **Anna's Archive** | Ebook | Mirror HTML scraping (`/search?q=...&index=meta`) | **Keep**: Metadata discovery only. Strict detection of Cloudflare challenges; do not evade; cool down on block. | Metadata | 1000 ms min gap; 1 concurrent |
| **Internet Archive** | Ebook, Audiobook | Advanced Search JSON API | **Keep**: Official, clean JSON catalog search. High reliability. | Metadata | 500 ms min gap; 2 concurrent |
| **Project Gutenberg**| Ebook | Gutendex REST API | **Keep**: Public domain catalog search via clean JSON API. | Metadata | 500 ms min gap; 2 concurrent |
| **OpenStax** | Ebook (Textbooks) | OpenStax public catalog query | **Keep**: Free textbook catalog search. | Metadata | 500 ms min gap; 1 concurrent |
| **LibreTexts** | Ebook (Textbooks) | LibreTexts OER search | **Keep**: Open educational resources metadata search. | Metadata | 500 ms min gap; 1 concurrent |
| **Memory of the World**| Ebook | Library catalogue search | **Keep**: Public library catalogue query. | Metadata | 1000 ms min gap; 1 concurrent |
| **RoyalLib** | Ebook | HTML scraping with Cyrillic size unit parser | **Keep**: Metadata search with Cyrillic character handling. | Metadata | 1000 ms min gap; 1 concurrent |
| **Z-Library** | Ebook | Singlelogin / guest or user credentials API | **Keep (Configurable)**: Disabled by default. Enabled only when operator configures valid credentials or personal domain. | Metadata | 1500 ms min gap; 1 concurrent |
| **Mobilism** | Ebook, Audiobook | Forum phpBB HTML search | **Keep (Configurable)**: Disabled by default. Enabled with user forum credentials or public indexer. | Metadata | 1000 ms min gap; 1 concurrent |
| **AudiobookBay** | Audiobook | Mirror HTML search + detail page info-hash & tracker extraction | **Keep**: Audiobook metadata and public magnet URI assembly. | Metadata + Magnet URI | 1500 ms min gap; 1 concurrent |
| **LibriVox** | Audiobook | Official LibriVox JSON API | **Keep**: Official public domain audiobook search. | Metadata | 500 ms min gap; 2 concurrent |
| **AudiobooksBee** | Audiobook | WordPress blog HTML search | **Keep**: Metadata search only. Filter out non-audiobook tag hits. | Metadata | 1500 ms min gap; 1 concurrent |

---

## 2. External Link-Out Providers

Configurable external providers that are never scraped; WDDP outputs parameterized search URLs directly to clients.

### Ebooks
- Z-Library (`https://z-lib.gd/s/{q}`)
- Ocean of PDF (`https://oceanofpdf.com/?s={q}`)
- Liber3 (`https://liber3.eth.limo/#/search?q={q}`)
- Standard Ebooks (`https://standardebooks.org/ebooks?query={q}`)
- PDF Drive (`https://www.pdfdrive.com/search?q={q}`)
- Manybooks (`https://manybooks.net/search-book?search={q}`)
- Open Library (`https://openlibrary.org/search?q={q}`)
- HathiTrust (`https://babel.hathitrust.org/cgi/ls?q1={q};anyall1=phrase;lmt=ft`)
- Wikisource (`https://en.wikisource.org/w/index.php?search={q}`)
- Feedbooks (`https://www.feedbooks.com/search?query={q}`)
- Smashwords (`https://www.smashwords.com/books/search?query={q}`)
- Faded Page (`https://www.fadedpage.com/csearch.php?title={q}`)
- Planet eBook (`https://www.planetebook.com/?s={q}`)
- Free-Ebooks.net (`https://www.free-ebooks.net/search/{q}`)
- Bookshare (`https://www.bookshare.org/search?keyword={q}`)
- DOAB (`https://directory.doabooks.org/discover?query={q}`)
- Unglue.it (`https://unglue.it/search/?q={q}`)
- Libby (`https://libbyapp.com/search/query-{q}/page-1`)
- Hoopla (`https://www.hoopladigital.com/search?q={q}`)
- BookBub (`https://www.bookbub.com/search?search={q}`)
- Kobo (`https://www.kobo.com/search?query={q}`)
- Google Books (`https://www.google.com/search?tbm=bks&q={q}`)
- Baen Free Library (`https://www.baen.com/catalogsearch/result/?q={q}`)
- Wattpad (`https://www.wattpad.com/search/{q}`)

### Audiobooks
- AudioAZ (`https://audioaz.com/en/search?q={q}`)
- Tokybook (`https://tokybook.com/?s={q}`)
- GoldenAudiobook (`https://goldenaudiobook.net/?s={q}`)
- Fulllengthaudiobooks (`https://fulllengthaudiobooks.net/?s={q}`)
- Hdaudiobooks (`https://hdaudiobooks.net/?s={q}`)
- Archive.org audio (`https://archive.org/search?query={q}&and[]=mediatype%3A%22audio%22`)
- Loyal Books (`https://www.loyalbooks.com/search?q={q}`)
- Lit2Go (`https://etc.usf.edu/lit2go/search/?q={q}`)
- Open Culture (`https://www.openculture.com/?s={q}`)
- Libby (`https://libbyapp.com/search/query-{q}/page-1`)
- Hoopla (`https://www.hoopladigital.com/search?q={q}`)
- Audible (`https://www.audible.com/search?keywords={q}`)

---

## 3. Policy & Anti-Abuse Rules

1. **Anti-Evasion Doctrine**: WDDP never executes scripts to solve Cloudflare Turnstile, hCaptcha, DDoS-Guard, or Google reCAPTCHA. If a provider returns a challenge page (HTTP 403 or HTML challenge indicator), WDDP sets the provider state to `Protected` / `VerificationRequired` and cools down for at least 10 minutes.
2. **Honest Identification**: WDDP sends an honest identification header (`WDDP/1.0 (+https://github.com/wddp/wddp)`) by default, with an optional browser User-Agent setting for sites with rigid user-agent filters.
3. **No Circumvention Mirror Hopping**: When a specific mirror blocks a query with HTTP 403, WDDP will NOT cycle through all known mirrors to circumvent the block.
4. **No Direct Downloads**: No provider adapter may return a direct file-download URL. If a scraper extracts a download URL, it must be mapped to `links.source_page` or dropped, unless it is a valid `magnet:` URI.
