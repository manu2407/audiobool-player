use super::models::{ReleaseFormat, ResolvedRelease};
use std::collections::HashSet;

/// Words that carry no identifying weight in a title comparison.
const STOP_WORDS: &[&str] = &[
    "a", "an", "and", "are", "as", "at", "be", "by", "for", "from", "he", "her", "his", "in", "is",
    "it", "its", "me", "my", "of", "on", "or", "our", "she", "that", "the", "their", "them",
    "they", "this", "those", "to", "was", "we", "were", "who", "whom", "whose", "with", "you",
    "your",
];

/// Marketing/subtitle words. They appear across every volume of a series, so a
/// release matching only these is not evidence that it is the right book.
const GENERIC_TITLE_WORDS: &[&str] = &[
    "abridged",
    "adventure",
    "anniversary",
    "audio",
    "audiobook",
    "book",
    "books",
    "box",
    "collection",
    "complete",
    "edition",
    "epic",
    "fantasy",
    "fiction",
    "litrpg",
    "novel",
    "omnibus",
    "part",
    "romance",
    "saga",
    "science",
    "series",
    "set",
    "thriller",
    "unabridged",
    "vol",
    "volume",
    "volumes",
];

/// Strips tracker noise tokens, brackets, and technical encoding tags from release titles.
pub fn clean_release_title(raw: &str) -> String {
    let lower = raw.to_lowercase();
    // Replace separators with spaces
    let with_spaces = lower.replace(['.', '_', '-', '[', ']', '(', ')'], " ");

    let noise_words: HashSet<&'static str> = [
        "unabridged",
        "abridged",
        "audiobook",
        "audiobooks",
        "audio",
        "book",
        "books",
        "mp3",
        "m4b",
        "aac",
        "flac",
        "ogg",
        "opus",
        "zip",
        "64kbps",
        "128kbps",
        "32kbps",
        "192kbps",
        "256kbps",
        "320kbps",
        "vbr",
        "cbr",
        "retail",
        "web-dl",
        "web",
        "rip",
        "cd",
        "repack",
        "audiobookbay",
        "abb",
        "archive",
        "torrent",
        "full",
        "cast",
        "edition",
    ]
    .into_iter()
    .collect();

    let cleaned_tokens: Vec<&str> = with_spaces
        .split_whitespace()
        // Keep single-digit volume markers ("Monsters 8"); drop only stray
        // one-letter artifacts.
        .filter(|token| {
            !noise_words.contains(token)
                && (token.len() > 1 || token.chars().all(|c| c.is_ascii_digit()))
        })
        .collect();

    cleaned_tokens.join(" ")
}

/// Detects the physical format of a release from its raw title or filename.
pub fn detect_format(raw_title: &str) -> ReleaseFormat {
    let lower = raw_title.to_lowercase();
    if lower.contains("m4b") {
        ReleaseFormat::SingleM4bWithChapters
    } else if lower.contains(".zip") || lower.contains("zip") {
        ReleaseFormat::CompressedZip
    } else if lower.contains("mp3") {
        ReleaseFormat::TaggedMp3Collection
    } else {
        ReleaseFormat::Unknown
    }
}

/// Computes the Levenshtein distance between two strings.
pub fn levenshtein_distance(s1: &str, s2: &str) -> usize {
    let v1: Vec<char> = s1.chars().collect();
    let v2: Vec<char> = s2.chars().collect();
    let l1 = v1.len();
    let l2 = v2.len();

    if l1 == 0 {
        return l2;
    }
    if l2 == 0 {
        return l1;
    }

    let mut prev_row: Vec<usize> = (0..=l2).collect();
    let mut curr_row: Vec<usize> = vec![0; l2 + 1];

    for (i, ch1) in v1.iter().enumerate() {
        curr_row[0] = i + 1;
        for (j, ch2) in v2.iter().enumerate() {
            let cost = if ch1 == ch2 { 0 } else { 1 };
            curr_row[j + 1] = (curr_row[j] + 1)
                .min(prev_row[j + 1] + 1)
                .min(prev_row[j] + cost);
        }
        prev_row.copy_from_slice(&curr_row);
    }

    prev_row[l2]
}

/// Normalizes distance into a similarity coefficient between 0.0 and 1.0.
pub fn levenshtein_similarity(s1: &str, s2: &str) -> f32 {
    let max_len = s1.chars().count().max(s2.chars().count());
    if max_len == 0 {
        return 1.0;
    }
    let dist = levenshtein_distance(s1, s2);
    1.0 - (dist as f32 / max_len as f32)
}

fn normalize_words(text: &str) -> Vec<String> {
    text.to_lowercase()
        .chars()
        .map(|c| if c.is_alphanumeric() { c } else { ' ' })
        .collect::<String>()
        .split_whitespace()
        .map(|word| word.to_string())
        .collect()
}

fn is_stop_word(word: &str) -> bool {
    STOP_WORDS.contains(&word)
}

fn is_generic_title_word(word: &str) -> bool {
    GENERIC_TITLE_WORDS.contains(&word)
}

fn match_words(text: &str) -> Vec<String> {
    normalize_words(text)
        .into_iter()
        .filter(|word| !is_stop_word(word) && !is_generic_title_word(word))
        .collect()
}

fn match_tokens(text: &str) -> HashSet<String> {
    match_words(text).into_iter().collect()
}

fn match_text(text: &str) -> String {
    match_words(text).join(" ")
}

/// The main title without a colon-separated marketing subtitle. A missing
/// subtitle in a release title must not make a correct release look wrong.
fn core_title(title: &str) -> &str {
    let trimmed = title.trim();
    let cut = trimmed.find(':').or_else(|| trimmed.find(" - "));
    if let Some(index) = cut {
        let core = trimmed[..index].trim();
        if !core.is_empty() && match_tokens(core).len() >= 2 {
            return core;
        }
    }
    trimmed
}

fn coverage(expected: &HashSet<String>, actual: &HashSet<String>) -> f32 {
    if expected.is_empty() {
        return 1.0;
    }
    let hits = expected.intersection(actual).count();
    hits as f32 / expected.len() as f32
}

/// Matches any alias in a comma/ampersand separated creator credit. Splitting
/// matters because catalog sources often return "Shirtaloon, Travis Deverell"
/// while a release contains only one of the pen names.
fn name_matches(release_words: &HashSet<String>, raw_lower: &str, name: &str) -> bool {
    for alias in name.split([',', '&', '/']) {
        for part in alias.split(" and ") {
            let part = part.trim();
            if part.len() < 2 {
                continue;
            }
            let words = match_words(part);
            if !words.is_empty() && words.iter().all(|word| release_words.contains(word)) {
                return true;
            }
            let lower = part.to_lowercase();
            if lower.len() >= 3 && raw_lower.contains(&lower) {
                return true;
            }
        }
    }
    false
}

#[derive(Debug, Default, Clone, Copy, PartialEq, Eq)]
struct ParsedVolume {
    /// A single explicit volume number: "Book 4", "#7", "Volume II".
    number: Option<u32>,
    /// A range that describes an omnibus: "Books 1-12".
    range: Option<(u32, u32)>,
    /// True for omnibus / box-set / complete-series releases.
    collection: bool,
}

fn volume_tokens(raw: &str) -> Vec<String> {
    let mut tokens = Vec::new();
    let mut current = String::new();
    for ch in raw.to_lowercase().chars() {
        if ch.is_alphanumeric() || ch == '#' || ch == '-' {
            current.push(ch);
        } else if !current.is_empty() {
            tokens.push(std::mem::take(&mut current));
        }
    }
    if !current.is_empty() {
        tokens.push(current);
    }
    tokens
}

fn trim_volume_token(token: &str) -> &str {
    token.trim_matches(|c: char| !c.is_alphanumeric() && c != '-' && c != '#')
}

fn numeric_value(token: &str) -> Option<u32> {
    let cleaned = trim_volume_token(token).trim_start_matches('#');
    if cleaned.is_empty() || !cleaned.chars().all(|c| c.is_ascii_digit()) {
        return None;
    }
    cleaned.parse::<u32>().ok()
}

fn range_value(token: &str) -> Option<(u32, u32)> {
    let cleaned = trim_volume_token(token);
    let (start, end) = cleaned.split_once('-')?;
    let start = numeric_value(start)?;
    let end = numeric_value(end)?;
    if start > 0 && end >= start && end <= 999 {
        Some((start, end))
    } else {
        None
    }
}

fn is_year(number: u32) -> bool {
    (1900..=2099).contains(&number)
}

fn roman_value(token: &str) -> Option<u32> {
    let cleaned = trim_volume_token(token);
    if cleaned.is_empty() {
        return None;
    }
    let mut total = 0i32;
    let mut previous = 0i32;
    for ch in cleaned.chars().rev() {
        let value = match ch {
            'i' => 1,
            'v' => 5,
            'x' => 10,
            'l' => 50,
            'c' => 100,
            _ => return None,
        };
        if value < previous {
            total -= value;
        } else {
            total += value;
            previous = value;
        }
    }
    if total > 0 && total <= 100 {
        Some(total as u32)
    } else {
        None
    }
}

fn number_word(token: &str) -> Option<u32> {
    match token {
        "one" | "first" => Some(1),
        "two" | "second" => Some(2),
        "three" | "third" => Some(3),
        "four" | "fourth" => Some(4),
        "five" | "fifth" => Some(5),
        "six" | "sixth" => Some(6),
        "seven" | "seventh" => Some(7),
        "eight" | "eighth" => Some(8),
        "nine" | "ninth" => Some(9),
        "ten" | "tenth" => Some(10),
        "eleven" | "eleventh" => Some(11),
        "twelve" | "twelfth" => Some(12),
        "thirteen" | "thirteenth" => Some(13),
        "fourteen" | "fourteenth" => Some(14),
        "fifteen" | "fifteenth" => Some(15),
        "sixteen" | "sixteenth" => Some(16),
        "seventeen" | "seventeenth" => Some(17),
        "eighteen" | "eighteenth" => Some(18),
        "nineteen" | "nineteenth" => Some(19),
        "twenty" | "twentieth" => Some(20),
        _ => None,
    }
}

/// Extracts a volume marker from a release title. Explicit markers ("Book 4",
/// "#7", "Vol. II") win; otherwise a bare number immediately after the series
/// name is used ("He Who Fights with Monsters 4"). Standalone years and
/// technical numbers are never treated as volumes.
fn parse_volume(raw: &str, series: Option<&str>) -> ParsedVolume {
    let lower = raw.to_lowercase();
    let tokens = volume_tokens(raw);
    let mut parsed = ParsedVolume::default();

    if lower.contains("omnibus")
        || lower.contains("box set")
        || lower.contains("boxset")
        || lower.contains("complete series")
        || lower.contains("complete collection")
    {
        parsed.collection = true;
    }

    // Explicit markers: "Book 4", "Vol. II", "Books 1-12".
    for index in 0..tokens.len() {
        let marker = trim_volume_token(&tokens[index]);
        if !matches!(
            marker,
            "book" | "books" | "vol" | "volume" | "volumes" | "bk" | "part" | "parts"
        ) {
            continue;
        }
        let mut cursor = index + 1;
        while cursor < tokens.len() && cursor <= index + 4 {
            let next = trim_volume_token(&tokens[cursor]);
            if next.is_empty() || matches!(next, "no" | "number" | "nr" | "the" | "of") {
                cursor += 1;
                continue;
            }
            if let Some((start, end)) = range_value(next) {
                parsed.range = Some((start, end));
                parsed.collection = true;
                break;
            }
            if let Some(number) =
                numeric_value(next).filter(|n| (1..=999).contains(n) && !is_year(*n))
            {
                // "Books 01 - 10" survives tokenization as three tokens.
                if cursor + 2 < tokens.len() {
                    let separator = trim_volume_token(&tokens[cursor + 1]);
                    if matches!(separator, "-" | "to" | "through") {
                        if let Some(end) = numeric_value(trim_volume_token(&tokens[cursor + 2]))
                            .filter(|end| *end >= number && *end <= 999)
                        {
                            parsed.range = Some((number, end));
                            parsed.collection = true;
                            break;
                        }
                    }
                }
                parsed.number.get_or_insert(number);
                break;
            }
            if let Some(number) = roman_value(next).or_else(|| number_word(next)) {
                parsed.number.get_or_insert(number);
                break;
            }
            break;
        }
        if parsed.number.is_some() || parsed.range.is_some() {
            break;
        }
    }

    // "#7" style marker.
    if parsed.number.is_none() && parsed.range.is_none() {
        for token in &tokens {
            let cleaned = trim_volume_token(token);
            if let Some(rest) = cleaned.strip_prefix('#') {
                if let Some(number) =
                    numeric_value(rest).filter(|n| (1..=999).contains(n) && !is_year(*n))
                {
                    parsed.number = Some(number);
                    break;
                }
            }
        }
    }

    // Spaced range: "Books 01 - 10".
    if parsed.range.is_none() {
        for index in 1..tokens.len().saturating_sub(1) {
            if trim_volume_token(&tokens[index]) != "-" {
                continue;
            }
            let start = numeric_value(trim_volume_token(&tokens[index - 1]));
            let end = numeric_value(trim_volume_token(&tokens[index + 1]));
            let preceded_by_books = tokens[..index]
                .iter()
                .any(|token| matches!(trim_volume_token(token), "books" | "volumes"));
            if let (Some(start), Some(end)) = (start, end) {
                if preceded_by_books && start > 0 && end >= start && end <= 999 {
                    parsed.range = Some((start, end));
                    parsed.collection = true;
                    break;
                }
            }
        }
    }

    // Bare volume after the series name: "He Who Fights with Monsters 4".
    if parsed.number.is_none() && parsed.range.is_none() {
        if let Some(series_name) = series {
            let series_tokens: Vec<String> = volume_tokens(series_name)
                .iter()
                .map(|token| trim_volume_token(token).to_string())
                .filter(|token| !token.is_empty())
                .collect();
            let release_tokens: Vec<String> = tokens
                .iter()
                .map(|token| trim_volume_token(token).to_string())
                .collect();
            if series_tokens.len() >= 2 {
                for start in 0..=release_tokens.len().saturating_sub(series_tokens.len()) {
                    if release_tokens[start..start + series_tokens.len()] != series_tokens[..] {
                        continue;
                    }
                    let next_index = start + series_tokens.len();
                    if next_index >= release_tokens.len() {
                        break;
                    }
                    let next = release_tokens[next_index].as_str();
                    if let Some((start, end)) = range_value(next) {
                        parsed.range = Some((start, end));
                        parsed.collection = true;
                    } else if let Some(number) =
                        numeric_value(next).filter(|n| (1..=999).contains(n) && !is_year(*n))
                    {
                        parsed.number = Some(number);
                    }
                    break;
                }
            }
        }
    }

    parsed
}

/// Counts title words that are not just the series name, generic marketing
/// words, or the volume number. A sequel with no distinctive words can only be
/// verified when the release names its volume explicitly.
fn distinctive_title_words(title: &str, series: Option<&str>) -> usize {
    let title_tokens = match_tokens(core_title(title));
    let series_tokens = series.map(match_tokens).unwrap_or_default();
    title_tokens
        .iter()
        .filter(|word| !series_tokens.contains(*word))
        .filter(|word| !word.chars().all(|c| c.is_ascii_digit()))
        .count()
}

/// Scores a candidate release from RaveBSD against the canonical title, author,
/// narrator, and series volume.
///
/// Explicitly different volumes are rejected rather than allowed to ride a high
/// title/narrator score into the verified list. Omnibus releases are treated as
/// first-class results: when their range contains the requested volume they
/// verify and receive a usability bonus, because one omnibus folder holds
/// nearly the whole series.
#[allow(clippy::too_many_arguments)]
pub fn score_candidate_release(
    canonical_title: &str,
    canonical_author: &str,
    canonical_narrator: Option<&str>,
    canonical_series: Option<&str>,
    canonical_volume: Option<u32>,
    release_id: &str,
    source_name: &str,
    raw_title: &str,
    magnet_url: Option<String>,
    direct_url: Option<String>,
    seeders: Option<u32>,
    size_bytes: Option<u64>,
) -> ResolvedRelease {
    let cleaned_release = clean_release_title(raw_title);
    let release_tokens = match_tokens(&cleaned_release);
    let release_text = normalize_words(raw_title).join(" ");

    // Parse volumes first: the volume number is matched by the dedicated gate
    // below, not by title-token coverage. Otherwise a correct omnibus such as
    // "Books 1-12" would lose coverage for containing "1 12" instead of "8".
    let parsed_canonical = parse_volume(canonical_title, canonical_series);
    let expected_volume = match (
        canonical_volume.filter(|volume| *volume > 0),
        parsed_canonical.number,
    ) {
        (Some(1), Some(parsed)) if parsed > 1 => Some(parsed),
        (Some(volume), _) => Some(volume),
        (None, parsed) => parsed,
    };
    let release_volume = parse_volume(raw_title, canonical_series);

    // Match against both the full title and the title without its subtitle.
    // Catalog titles often carry a marketing subtitle that release names omit.
    let core = core_title(canonical_title);
    let mut full_tokens = match_tokens(canonical_title);
    let mut core_tokens = match_tokens(core);
    if parsed_canonical.number.is_some() {
        if let Some(volume) = expected_volume {
            let volume_token = volume.to_string();
            full_tokens.remove(&volume_token);
            core_tokens.remove(&volume_token);
        }
    }
    let title_token_match =
        coverage(&full_tokens, &release_tokens).max(coverage(&core_tokens, &release_tokens));

    let full_clean = match_text(canonical_title);
    let core_clean = match_text(core);
    let release_clean = match_text(&cleaned_release);
    let lev_similarity = levenshtein_similarity(&full_clean, &release_clean)
        .max(levenshtein_similarity(&core_clean, &release_clean));

    // 1. Composite title confidence.
    let mut confidence = (0.65 * title_token_match) + (0.35 * lev_similarity);

    // 2. Creator bonuses. Split credits so pen names work ("Shirtaloon,
    // Travis Deverell") and a misspelled alias does not erase the match.
    let author_lower = canonical_author.trim().to_lowercase();
    if !author_lower.is_empty() && name_matches(&release_tokens, &release_text, canonical_author) {
        confidence = (confidence + 0.10).min(1.0);
    }
    if let Some(narrator) = canonical_narrator {
        let narrator = narrator.trim();
        if !narrator.is_empty() && name_matches(&release_tokens, &release_text, narrator) {
            confidence = (confidence + 0.15).min(1.0);
        }
    }

    // 3. Series context, then a phrase bonus for an exact core title.
    if let Some(series) = canonical_series {
        if coverage(&match_tokens(series), &release_tokens) >= 1.0 {
            confidence = (confidence + 0.04).min(1.0);
        }
    }
    if !core_clean.is_empty() && release_text.contains(&core_clean) {
        confidence = (confidence + 0.03).min(1.0);
    }

    // 4. Edition penalties: abridged recordings and study guides are not the
    // audiobook the user asked for, even when the title matches perfectly.
    let lower_raw = raw_title.to_lowercase();
    let abridged = lower_raw.contains("abridged") && !lower_raw.contains("unabridged");
    if abridged {
        confidence -= 0.20;
    }
    let derivative_edition = [
        "summary",
        "study guide",
        "analysis",
        "cliffsnotes",
        "sparknotes",
        "book review",
    ]
    .iter()
    .any(|marker| lower_raw.contains(marker));
    if derivative_edition {
        confidence *= 0.35;
    }

    // 5. Volume gate. The catalog's series position wins; a title marker is
    // the fallback when the position is missing/defaulted.
    let collection_release = release_volume.collection;
    // An omnibus covers the requested book when its range contains the
    // expected volume. A collection with no explicit range ("Complete Series")
    // is assumed to cover every volume in the series.
    let collection_covers = collection_release
        && match expected_volume {
            Some(expected) => release_volume
                .range
                .is_none_or(|(start, end)| start <= expected && expected <= end),
            None => true,
        };
    let volume_mismatch = if collection_release {
        !collection_covers
    } else {
        match (expected_volume, release_volume.number) {
            (Some(expected), Some(actual)) => expected != actual,
            _ => false,
        }
    };
    if volume_mismatch {
        // A different volume is a different book. Keep the text similarity for
        // diagnostics, but never let it outrank or verify against the request.
        confidence = (confidence * 0.45).min(0.50);
    }

    let distinct_words = distinctive_title_words(canonical_title, canonical_series);
    let unmarked_sequel =
        expected_volume.unwrap_or(0) > 1 && release_volume.number.is_none() && !collection_covers;
    let ambiguous_sequel =
        unmarked_sequel && (distinct_words == 0 || title_token_match < 0.80 || confidence < 0.82);

    let verified = confidence >= 0.78
        && title_token_match >= 0.66
        && !volume_mismatch
        && !abridged
        && !derivative_edition
        && !ambiguous_sequel;

    let format = detect_format(raw_title);
    let format_bonus = match format {
        ReleaseFormat::SingleM4bWithChapters => 15.0,
        ReleaseFormat::CompressedZip => 12.0,
        ReleaseFormat::TaggedMp3Collection => 10.0,
        ReleaseFormat::SingleAudioFile => 8.0,
        ReleaseFormat::Unknown => 0.0,
    };

    // An omnibus contains nearly every book in one folder, so when it covers
    // the requested volume it should outrank a thin single-volume listing.
    let omnibus_bonus = if collection_covers { 15.0 } else { 0.0 };
    let seeders_score = seeders.unwrap_or(0).min(35) as f32;
    let usability_score = (confidence * 50.0) + seeders_score + format_bonus + omnibus_bonus;
    let (collection_start, collection_end) = release_volume
        .range
        .map(|(start, end)| (Some(start), Some(end)))
        .unwrap_or((None, None));

    ResolvedRelease {
        release_id: release_id.to_string(),
        source_name: source_name.to_string(),
        raw_title: raw_title.to_string(),
        magnet_url,
        direct_url,
        format,
        seeders,
        size_bytes,
        match_confidence: confidence,
        verified_release: verified,
        usability_score,
        release_volume: release_volume.number,
        expected_volume,
        volume_mismatch,
        collection_release,
        collection_covers,
        collection_start,
        collection_end,
    }
}
