use unicode_normalization::UnicodeNormalization;

/// Converts size and unit strings from diverse providers into exact bytes.
/// Accurately reproduces RaveBSD's parseFilesizeBytes().
pub fn parse_filesize_bytes(val: &str, unit: &str) -> u64 {
    let num: f64 = val.trim().parse().unwrap_or(0.0);
    let u = unit.trim().to_lowercase();

    let multiplier = if u.starts_with('g') {
        1_000_000_000.0
    } else if u.starts_with('m') {
        1_000_000.0
    } else if u.starts_with('k') {
        1_000.0
    } else {
        // Unknown/missing unit falls back to KB scale, matching RaveBSD
        1_000.0
    };

    (num * multiplier).round() as u64
}

/// Translates Cyrillic size units from RoyalLib into standard unit chars.
/// Matches RaveBSD's royallibUnitChar().
pub fn royallib_unit_char(s: &str) -> char {
    let lower = s.trim().to_lowercase();
    if lower.starts_with('г') {
        'g'
    } else if lower.starts_with('м') {
        'm'
    } else if lower.starts_with('к') {
        'k'
    } else {
        'k' // Fallback to KB
    }
}

/// Folds a string for comparison: removes diacritics, lowercases, drops non-alphanumeric punctuation.
pub fn fold(s: &str) -> String {
    let decomposed = s.nfd();
    let without_accents: String = decomposed.filter(|&c| !('\u{0300}'..='\u{036f}').contains(&c)).collect();
    let mut out = String::with_capacity(without_accents.len());
    let mut prev_space = true;

    for c in without_accents.chars() {
        if c.is_alphanumeric() {
            for lc in c.to_lowercase() {
                out.push(lc);
            }
            prev_space = false;
        } else if !prev_space {
            out.push(' ');
            prev_space = true;
        }
    }

    out.trim().to_string()
}
