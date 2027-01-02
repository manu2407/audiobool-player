use crate::normalize::fold;
use std::collections::HashSet;

/// Stop words dropped during relevance comparison (RaveBSD small words).
const STOP_WORDS: &[&str] = &[
    "the", "a", "an", "and", "or", "of", "in", "for", "on", "with", "at", "by", "from", "to", "is",
    "it", "as", "be", "this", "that",
];

pub fn format_score(format: &str) -> u32 {
    match format.to_lowercase().as_str() {
        "epub" => 40,
        "m4b" => 40,
        "mobi" => 30,
        "mp3" => 30,
        "fb2" => 25,
        "azw3" => 25,
        "djvu" => 15,
        "pdf" => 10,
        "cbz" => 5,
        "cbr" => 5,
        _ => 5,
    }
}

/// Computes the ratio of search tokens present in title + author.
pub fn token_coverage(title: &str, author: &str, query: &str) -> f32 {
    let q_folded = fold(query);
    let q_tokens: Vec<&str> = q_folded.split_whitespace().filter(|t| !t.is_empty()).collect();
    if q_tokens.is_empty() {
        return 0.0;
    }

    let combined = format!("{} {}", fold(title), fold(author));
    let haystack_tokens: HashSet<&str> = combined.split_whitespace().collect();

    let matched = q_tokens
        .iter()
        .filter(|&&t| haystack_tokens.contains(t) || combined.contains(t))
        .count();

    matched as f32 / q_tokens.len() as f32
}

/// Determines the relevance score (0.0 to 1.0) ignoring stop words and folding diacritics.
pub fn relevance(title: &str, author: &str, query: &str) -> f32 {
    let q_folded = fold(query);
    let meaningful_query_tokens: Vec<&str> = q_folded
        .split_whitespace()
        .filter(|t| !STOP_WORDS.contains(t))
        .collect();

    if meaningful_query_tokens.is_empty() {
        return 1.0;
    }

    let combined = format!("{} {}", fold(title), fold(author));
    let matched = meaningful_query_tokens
        .iter()
        .filter(|&&t| combined.contains(t))
        .count();

    matched as f32 / meaningful_query_tokens.len() as f32
}

/// Computes the relevance band (0 = unrelated, 1 = weak, 2 = partial, 3 = good match, 4 = phrase in title, 5 = exact title).
pub fn relevance_band(title: &str, author: &str, query: &str) -> u8 {
    let q_folded = fold(query);
    let t_folded = fold(title);

    // Exact title match (excluding subtitles/series)
    let clean_title = title
        .split('·')
        .last()
        .unwrap_or(title)
        .split(':')
        .next()
        .unwrap_or(title)
        .split('(')
        .next()
        .unwrap_or(title)
        .split('[')
        .next()
        .unwrap_or(title);
    if fold(clean_title) == q_folded {
        return 5;
    }

    // Full query phrase appears contiguously inside the title
    if !q_folded.is_empty() && t_folded.contains(&q_folded) {
        return 4;
    }

    let cov = token_coverage(title, author, query);
    let rel = relevance(title, author, query);

    if cov >= 1.0 || rel >= 0.8 {
        3
    } else if cov >= 0.5 || rel >= 0.5 {
        2
    } else if cov > 0.0 || rel > 0.0 {
        1
    } else {
        0
    }
}

/// Total score combining coverage, exact title matches, author matching, format, and recency.
pub fn score_result(
    title: &str,
    author: &str,
    format: Option<&str>,
    year: Option<u32>,
    query: &str,
) -> f32 {
    let mut score = 0.0;
    let band = relevance_band(title, author, query);
    score += (band as f32) * 20.0;

    let cov = token_coverage(title, author, query);
    score += cov * 30.0;

    if let Some(f) = format {
        score += format_score(f) as f32 * 0.5;
    }

    if let Some(y) = year {
        if y >= 2000 && y <= 2030 {
            score += ((y - 2000) as f32) * 0.2;
        }
    }

    let q_folded = fold(query);
    let t_folded = fold(title);
    let a_folded = fold(author);

    // Bonus if author matches query tokens
    if !a_folded.is_empty() && q_folded.contains(&a_folded) {
        score += 15.0;
    }

    // Exact title bonus
    if t_folded == q_folded {
        score += 25.0;
    }

    score
}
