use wddp_core::*;

#[test]
fn test_parse_filesize_bytes_matches_ravebsd() {
    // LibGen: single lowercase letter
    assert_eq!(parse_filesize_bytes("5.2", "m"), 5_200_000);
    assert_eq!(parse_filesize_bytes("1", "g"), 1_000_000_000);
    assert_eq!(parse_filesize_bytes("500", "k"), 500_000);

    // Anna's Archive: uppercase 2-letter unit
    assert_eq!(parse_filesize_bytes("0.5", "MB"), 500_000);
    assert_eq!(parse_filesize_bytes("2", "GB"), 2_000_000_000);
    assert_eq!(parse_filesize_bytes("10", "KB"), 10_000);

    // AudiobookBay: lowercased full word
    assert_eq!(parse_filesize_bytes("750", "mb"), 750_000_000);
    assert_eq!(parse_filesize_bytes("1.5", "gb"), 1_500_000_000);

    // Unknown/missing unit falls back to KB scale
    assert_eq!(parse_filesize_bytes("3", ""), 3_000);
}

#[test]
fn test_royallib_unit_char_matches_ravebsd() {
    assert_eq!(royallib_unit_char("Кб"), 'k');
    assert_eq!(royallib_unit_char("кб"), 'k');
    assert_eq!(royallib_unit_char("Мб"), 'm');
    assert_eq!(royallib_unit_char("мб"), 'm');
    assert_eq!(royallib_unit_char("Гб"), 'g');
    assert_eq!(royallib_unit_char(""), 'k');
}

#[test]
fn test_isbn_validation_matches_ravebsd() {
    assert_eq!(isbn_of("9780547928227"), Some("9780547928227".to_string()));
    assert_eq!(isbn_of(" ISBN 978-0-547-92822-7 "), Some("9780547928227".to_string()));
    assert_eq!(isbn_of("isbn: 0-261-10221-4"), Some("0261102214".to_string()));
    assert_eq!(isbn_of("080442957X"), Some("080442957X".to_string()));
    assert_eq!(isbn_of("080442957x"), Some("080442957X".to_string()));

    // Invalid check digits
    assert_eq!(isbn_of("9780547928228"), None);
    assert_eq!(isbn_of("1234567890123"), None);
    assert_eq!(isbn_of("the hobbit"), None);
    assert_eq!(isbn_of("catch 22"), None);
}

#[test]
fn test_ranking_and_relevance_matches_ravebsd() {
    let q = "the word for world is forest";
    assert_eq!(relevance("The Word for World Is Forest", "Ursula K. Le Guin", q), 1.0);
    assert_eq!(relevance_band("Critical Explorations in Science Fiction", "", q), 0);
    assert_eq!(relevance_band("Forests of the World", "", q), 2);

    assert_eq!(relevance("Dune", "Frank Herbert", "dune frank herbert"), 1.0);
    assert_eq!(relevance_band("The Dune Encyclopedia", "Willis McNelly", "dune frank herbert"), 1);

    // Diacritic folding: Les Misérables matches les miserables
    assert_eq!(relevance("Les Misérables", "", "les miserables"), 1.0);

    // Token coverage
    let q2 = "Hollywood Ending John Green";
    let score_jg = score_result("Hollywood, Ending", "John Green", Some("epub"), Some(2020), q2);
    let score_junk = score_result("Pizzagate", "", Some("pdf"), Some(2020), q2);
    let score_other = score_result("Hollywood Ending", "Charles, Kathy", Some("epub"), Some(2020), q2);

    assert!(score_jg > score_junk);
    assert!(score_jg > score_other);
    assert_eq!(token_coverage("Hollywood, Ending", "John Green", q2), 1.0);
}

#[test]
fn test_interleave_groups_matches_ravebsd() {
    #[derive(Clone)]
    struct Item {
        source: &'static str,
        g: u32,
    }
    let list = vec![
        Item { source: "A", g: 3 },
        Item { source: "A", g: 3 },
        Item { source: "B", g: 3 },
        Item { source: "C", g: 1 },
    ];

    let interleaved = interleave_groups(list, |r| r.g, |r| r.source);
    let sources: Vec<&str> = interleaved.into_iter().map(|r| r.source).collect();
    assert_eq!(sources, vec!["A", "B", "A", "C"]);
}
