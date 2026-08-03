//! Raw Opus `OpusTags` comment reader.
//!
//! Opus tags use the Vorbis comment format: a vendor string followed by
//! `KEY=value` pairs. lofty's generic `Tag` drops comments whose keys are not
//! in its fixed map (such as `NARRATOR`), so we parse the comment block
//! directly. The structure is simple and fully bounded: every length field is
//! validated against the remaining input.

use crate::custom::CustomTags;

const OPUS_TAGS_MAGIC: &[u8; 8] = b"OpusTags";

/// Reads narrator and series values from an Opus file's `OpusTags` block.
///
/// The `OpusTags` magic is located by scanning the file, then the comment
/// block is parsed. Returns [`CustomTags::default()`] for any malformed or
/// truncated input. Never fails.
pub fn narrator_and_series(bytes: &[u8]) -> CustomTags {
    let Some(magic_pos) = find_magic(bytes, OPUS_TAGS_MAGIC) else {
        return CustomTags::default();
    };
    let mut rest = &bytes[magic_pos + OPUS_TAGS_MAGIC.len()..];

    // Vendor string: length (u32 LE) + bytes.
    let Some((vendor_len, next)) = take_u32_le(rest) else {
        return CustomTags::default();
    };
    let vendor_len = vendor_len as usize;
    rest = next;
    if rest.len() < vendor_len {
        return CustomTags::default();
    }
    rest = &rest[vendor_len..];

    // Comment count (u32 LE).
    let Some((count, next)) = take_u32_le(rest) else {
        return CustomTags::default();
    };
    rest = next;

    let mut out = CustomTags::default();
    for _ in 0..count {
        let Some((length, next)) = take_u32_le(rest) else {
            return out;
        };
        let length = length as usize;
        rest = next;
        if rest.len() < length {
            return out;
        }
        let comment = &rest[..length];
        rest = &rest[length..];
        let Some((key, value)) = split_key_value(comment) else {
            continue;
        };
        out.record(key, value);
    }
    out
}

fn find_magic(haystack: &[u8], magic: &[u8]) -> Option<usize> {
    if haystack.len() < magic.len() {
        return None;
    }
    haystack
        .windows(magic.len())
        .position(|window| window == magic)
}

fn take_u32_le(bytes: &[u8]) -> Option<(u32, &[u8])> {
    let (value, rest) = bytes.split_first_chunk::<4>()?;
    Some((u32::from_le_bytes(*value), rest))
}

fn split_key_value(comment: &[u8]) -> Option<(&str, &str)> {
    let pos = comment.iter().position(|&b| b == b'=')?;
    let key = std::str::from_utf8(&comment[..pos]).ok()?;
    let value = std::str::from_utf8(&comment[pos + 1..]).ok()?;
    Some((key, value))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn opus_tags(comments: &[(&str, &str)]) -> Vec<u8> {
        let mut bytes = vec![];
        bytes.extend_from_slice(OPUS_TAGS_MAGIC);
        let vendor = "test-encoder";
        bytes.extend_from_slice(&(vendor.len() as u32).to_le_bytes());
        bytes.extend_from_slice(vendor.as_bytes());
        bytes.extend_from_slice(&(comments.len() as u32).to_le_bytes());
        for (key, value) in comments {
            let comment = format!("{key}={value}");
            bytes.extend_from_slice(&(comment.len() as u32).to_le_bytes());
            bytes.extend_from_slice(comment.as_bytes());
        }
        bytes
    }

    #[test]
    fn reads_narrator_and_series_comments() {
        let bytes = opus_tags(&[
            ("TITLE", "The Test Book"),
            ("ARTIST", "Ada Author"),
            ("NARRATOR", "Nancy Voice"),
            ("SERIES", "Test Series"),
        ]);
        let tags = narrator_and_series(&bytes);
        assert_eq!(tags.narrator.as_deref(), Some("Nancy Voice"));
        assert_eq!(tags.series.as_deref(), Some("Test Series"));
    }

    #[test]
    fn finds_tags_after_a_prefix() {
        let mut bytes = b"OggS garbage ".to_vec();
        bytes.extend_from_slice(&opus_tags(&[("NARRATOR", "Nancy")]));
        let tags = narrator_and_series(&bytes);
        assert_eq!(tags.narrator.as_deref(), Some("Nancy"));
    }

    #[test]
    fn no_magic_yields_empty_tags() {
        assert_eq!(narrator_and_series(b"no tags here"), CustomTags::default());
    }

    #[test]
    fn truncated_input_never_panics() {
        let bytes = opus_tags(&[("NARRATOR", "Nancy"), ("SERIES", "S")]);
        for cut in 0..bytes.len() {
            let _ = narrator_and_series(&bytes[..cut]);
        }
    }
}
