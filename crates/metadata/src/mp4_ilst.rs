//! M4B/M4A/MP4 freeform tag reader.
//!
//! Audiobook conventions store narrator and series in freeform iTunes atoms
//! (`----:com.apple.iTunes:NARRATOR`). lofty keeps these out of the generic
//! `Tag` API, but its format-specific `Ilst` reader preserves them, so we read
//! them through lofty rather than parsing MP4 atoms by hand.

use std::fs::File;
use std::path::Path;

use lofty::config::ParseOptions;
use lofty::file::AudioFile;
use lofty::mp4::{AtomData, AtomIdent, Mp4File};

use crate::custom::CustomTags;

/// `mean` value of the freeform atoms used by audiobook producers.
const ITUNES_MEAN: &str = "com.apple.iTunes";

/// Common spellings of the narrator freeform atom name, most specific first.
const NARRATOR_NAMES: &[&str] = &[
    "NARRATOR",
    "Narrator",
    "narrator",
    "Narrated By",
    "narrated by",
    "narratedby",
    "NarratedBy",
    "NARRATEDBY",
];

/// Common spellings of the series freeform atom name, most specific first.
const SERIES_NAMES: &[&str] = &["SERIES", "Series", "series", "SeriesName", "seriesname"];

/// Common spellings of the publisher freeform atom name, most specific first.
const PUBLISHER_NAMES: &[&str] = &["PUBLISHER", "Publisher", "publisher", "RecordLabel"];

/// Common spellings of the description freeform atom name, most specific first.
const DESCRIPTION_NAMES: &[&str] = &[
    "DESCRIPTION",
    "Description",
    "description",
    "Synopsis",
    "synopsis",
    "Summary",
    "summary",
];

/// Reads narrator, series, publisher, and description from the file's `ilst`
/// freeform atoms.
///
/// Returns [`CustomTags::default()`] when the file cannot be read as MP4 or
/// contains no matching atoms. Never fails.
pub fn narrator_and_series(path: &Path) -> CustomTags {
    let Ok(mut reader) = File::open(path) else {
        return CustomTags::default();
    };
    let Ok(file) = Mp4File::read_from(&mut reader, ParseOptions::new()) else {
        return CustomTags::default();
    };
    let Some(ilst) = file.ilst() else {
        return CustomTags::default();
    };

    CustomTags {
        narrator: first_atom_text(ilst, NARRATOR_NAMES),
        series: first_atom_text(ilst, SERIES_NAMES),
        publisher: first_atom_text(ilst, PUBLISHER_NAMES),
        description: first_atom_text(ilst, DESCRIPTION_NAMES),
    }
}

fn first_atom_text(ilst: &lofty::mp4::Ilst, names: &[&str]) -> Option<String> {
    names.iter().find_map(|name| {
        let ident = AtomIdent::Freeform {
            mean: ITUNES_MEAN.into(),
            name: (*name).into(),
        };
        let atom = ilst.get(&ident)?;
        atom.data().find_map(|data| match data {
            AtomData::UTF8(text) if !text.trim().is_empty() => Some(text.clone()),
            AtomData::UTF16(text) if !text.trim().is_empty() => Some(text.clone()),
            _ => None,
        })
    })
}
