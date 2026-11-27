use shrovia_library::scan_folder;
use std::path::Path;

fn main() {
    // Test with a path that mimics the Telegram structure with unicode/special chars
    let folder = Path::new("/tmp/test_telegram_real");
    let cache = Path::new("/tmp/test_cache_real");

    // Create test structure matching Telegram
    std::fs::create_dir_all(
        folder.join("Actus/Return of the Runebound Professor A Progression Fantasy Epic"),
    )
    .unwrap();
    std::fs::create_dir_all(
        folder
            .join("nobody103, Domagoj Kurmaic/Mother of Learning Arc 1 Mother of Learning, Book 1"),
    )
    .unwrap();
    std::fs::create_dir_all(folder.join("Ryan Rimmel/The Mayor of Noobtown")).unwrap();
    std::fs::create_dir_all(folder.join("Robert Blaise/1% Lifesteal, Volume 4 A LitRPG Adventure"))
        .unwrap();
    std::fs::create_dir_all(folder.join("Nectar/Industrial Mage A LitRPG Adventure (Unabridged)"))
        .unwrap();
    std::fs::create_dir_all(folder.join("Shadow_Slave_401_600")).unwrap();
    std::fs::create_dir_all(folder.join("Shadow_Slave_601_800")).unwrap();
    std::fs::create_dir_all(folder.join("Dark_Magus_Returns_(English)_1_200")).unwrap();
    std::fs::create_dir_all(folder.join("Maxime J. Durand, Void Herald")).unwrap();
    std::fs::create_dir_all(folder.join("!Smart AudioBook Player Statistics")).unwrap();
    std::fs::create_dir_all(folder.join("Dark Batman Nova Setup")).unwrap();
    std::fs::create_dir_all(folder.join("Actus")).unwrap();

    // Copy test files
    std::fs::copy("/home/manu/my self coded programs/Audiobool-player/crates/fixtures/tagged_book.m4b", 
        folder.join("Actus/Return of the Runebound Professor A Progression Fantasy Epic/Return of the Runebound Professor 1.m4b")).unwrap();
    std::fs::copy("/home/manu/my self coded programs/Audiobool-player/crates/fixtures/tagged_book.m4b", 
        folder.join("nobody103, Domagoj Kurmaic/Mother of Learning Arc 1 Mother of Learning, Book 1/Arc 1 - Mother of Learning Arc 1.m4b")).unwrap();
    std::fs::copy(
        "/home/manu/my self coded programs/Audiobool-player/crates/fixtures/tagged_book.m4b",
        folder.join("Ryan Rimmel/The Mayor of Noobtown/01 - The Mayor of Noobtown (64k).m4b"),
    )
    .unwrap();
    std::fs::copy("/home/manu/my self coded programs/Audiobool-player/crates/fixtures/tagged_book.m4b", 
        folder.join("Robert Blaise/1% Lifesteal, Volume 4 A LitRPG Adventure/1% Lifesteal, Volume 4 A LitRPG Adventure.m4b")).unwrap();
    std::fs::copy(
        "/home/manu/my self coded programs/Audiobool-player/crates/fixtures/tagged_book.m4b",
        folder.join("Nectar/Industrial Mage A LitRPG Adventure (Unabridged)/Industrial Mage.m4b"),
    )
    .unwrap();
    std::fs::copy(
        "/home/manu/my self coded programs/Audiobool-player/crates/fixtures/tagged_book.m4b",
        folder.join("Shadow_Slave_401_600/Shadow_Slave_401_600.m4b"),
    )
    .unwrap();
    std::fs::copy(
        "/home/manu/my self coded programs/Audiobool-player/crates/fixtures/tagged_book.m4b",
        folder.join("Shadow_Slave_601_800/Shadow_Slave_601_800.m4b"),
    )
    .unwrap();
    std::fs::copy(
        "/home/manu/my self coded programs/Audiobool-player/crates/fixtures/tagged_book.m4b",
        folder.join("Dark_Magus_Returns_(English)_1_200/Dark_Magus_Returns_(English)_1_200.m4b"),
    )
    .unwrap();

    std::fs::create_dir_all(cache).unwrap();
    let prior = vec![];
    let result = scan_folder(folder, cache, &prior, None).unwrap();
    println!("=== SCAN RESULT ===");
    println!("Added: {}", result.added.len());
    println!("Duplicates: {}", result.duplicates.len());
    println!("Failures: {}", result.failures.len());
    println!("Removed: {}", result.removed.len());
    println!("Unchanged: {}", result.unchanged);
    for book in &result.added {
        println!(
            "  ADDED: {} - {} ({})",
            book.file_path, book.title, book.format
        );
    }
    for dup in &result.duplicates {
        println!("  DUP: {} -> {}", dup.path, dup.of_path);
    }
    for fail in &result.failures {
        println!("  FAIL: {} - {}", fail.path, fail.error);
    }
}
