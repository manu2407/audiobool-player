//! Writes narrator/series freeform atoms into the M4B fixture.
//!
//! ffmpeg drops `----:com.apple.iTunes:` freeform atoms, so the fixture
//! generator calls this helper to add `NARRATOR` and `SERIES` to the raw M4B
//! produced by `crates/fixtures/generate.sh`.
//!
//! Usage: `cargo run --example tag_m4b_fixture -- <input.m4b> <output.m4b>`

use lofty::config::{ParseOptions, WriteOptions};
use lofty::file::AudioFile;
use lofty::mp4::{Atom, AtomData, AtomIdent, Mp4File};

fn main() {
    let args: Vec<String> = std::env::args().collect();
    if args.len() != 3 {
        eprintln!("usage: tag_m4b_fixture <input.m4b> <output.m4b>");
        std::process::exit(2);
    }
    let input = &args[1];
    let output = &args[2];

    std::fs::copy(input, output).expect("copy input to output");
    let mut reader = std::fs::File::open(output).expect("open output");
    let mut file = Mp4File::read_from(&mut reader, ParseOptions::new()).expect("read mp4");

    let ilst = file
        .ilst_mut()
        .expect("fixture must contain an ilst tag (it has title/artist/cover)");
    ilst.insert(Atom::new(
        AtomIdent::Freeform {
            mean: "com.apple.iTunes".into(),
            name: "NARRATOR".into(),
        },
        AtomData::UTF8("Nancy Voice".into()),
    ));
    ilst.insert(Atom::new(
        AtomIdent::Freeform {
            mean: "com.apple.iTunes".into(),
            name: "SERIES".into(),
        },
        AtomData::UTF8("Test Series".into()),
    ));

    file.save_to_path(output, WriteOptions::default())
        .expect("write tagged m4b");
}
