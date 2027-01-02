use regex::Regex;
use std::sync::LazyLock;

static ISBN_PREFIX: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"(?i)^isbn:?\s*").unwrap());
static CLEAN_CHARS: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"[\s\-_]+").unwrap());

/// Validates and normalizes ISBN-10 or ISBN-13 strings according to official checksum algorithms.
/// Matches RaveBSD's isbnOf() pure helper.
pub fn isbn_of(input: &str) -> Option<String> {
    let trimmed = input.trim();
    let cleaned = ISBN_PREFIX.replace(trimmed, "");
    let s = CLEAN_CHARS.replace_all(&cleaned, "").to_string();

    if s.len() == 10 {
        let chars: Vec<char> = s.chars().collect();
        let mut sum = 0;
        for i in 0..9 {
            if let Some(digit) = chars[i].to_digit(10) {
                sum += (10 - i as u32) * digit;
            } else {
                return None;
            }
        }
        let check_val = if chars[9] == 'X' || chars[9] == 'x' {
            10
        } else if let Some(digit) = chars[9].to_digit(10) {
            digit
        } else {
            return None;
        };
        sum += check_val;
        if sum % 11 == 0 {
            let mut out = s[0..9].to_string();
            out.push(if chars[9] == 'x' { 'X' } else { chars[9] });
            return Some(out);
        }
    } else if s.len() == 13 {
        let chars: Vec<char> = s.chars().collect();
        let mut sum = 0;
        for i in 0..12 {
            if let Some(digit) = chars[i].to_digit(10) {
                let weight = if i % 2 == 0 { 1 } else { 3 };
                sum += weight * digit;
            } else {
                return None;
            }
        }
        if let Some(check_digit) = chars[12].to_digit(10) {
            let rem = sum % 10;
            let expected = if rem == 0 { 0 } else { 10 - rem };
            if check_digit == expected {
                return Some(s);
            }
        }
    }

    None
}

#[derive(Debug, Clone, Default, PartialEq)]
pub struct SearchQueryParts {
    pub isbn: Option<String>,
    pub clean_query: String,
    pub title: Option<String>,
    pub author: Option<String>,
}

impl SearchQueryParts {
    pub fn parse(text: &str) -> Self {
        let trimmed = text.trim();
        let isbn = isbn_of(trimmed);
        Self {
            isbn,
            clean_query: trimmed.to_string(),
            title: None,
            author: None,
        }
    }
}

pub fn parse_search_opts(
    year_str: Option<&str>,
    formats_str: Option<&str>,
    sources_str: Option<&str>,
) -> (Option<u32>, Option<u32>, Vec<String>, Vec<String>) {
    let mut year_from = None;
    let mut year_to = None;

    if let Some(y) = year_str {
        let parts: Vec<&str> = y.split('-').collect();
        if let Some(first) = parts.get(0).and_then(|s| s.parse::<u32>().ok()) {
            year_from = Some(first);
            year_to = parts.get(1).and_then(|s| s.parse::<u32>().ok()).or(Some(first));
        }
    }

    let formats = formats_str
        .map(|s| {
            s.split(',')
                .map(|p| p.trim().to_lowercase())
                .filter(|p| !p.is_empty())
                .collect()
        })
        .unwrap_or_default();

    let sources = sources_str
        .map(|s| {
            s.split(',')
                .map(|p| p.trim().to_lowercase())
                .filter(|p| !p.is_empty())
                .collect()
        })
        .unwrap_or_default();

    (year_from, year_to, formats, sources)
}
