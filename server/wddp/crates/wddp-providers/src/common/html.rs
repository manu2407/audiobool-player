use regex::Regex;
use std::sync::LazyLock;

static HTML_TAGS: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"<[^>]*>").unwrap());
static MULTI_SPACE: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"\s+").unwrap());

/// Strips HTML tags and normalizes whitespace.
pub fn strip_tags(html: &str) -> String {
    let unescaped = html
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">");
    let no_tags = HTML_TAGS.replace_all(&unescaped, " ");
    MULTI_SPACE.replace_all(&no_tags, " ").trim().to_string()
}
