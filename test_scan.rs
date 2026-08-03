use audiobool_library::scan_folder;
use std::path::Path;

fn main() {
    let folder = Path::new("/storage/emulated/0/Download/Telegram");
    let cache = Path::new("/data/local/tmp/scan-cache");
    std::fs::create_dir_all(cache).unwrap();
    let prior = vec![];
    let result = scan_folder(folder, cache, &prior, None).unwrap();
    println!("Added: {}", result.added.len());
    println!("Duplicates: {}", result.duplicates.len());
    println!("Failures: {}", result.failures.len());
    println!("Removed: {}", result.removed.len());
    println!("Unchanged: {}", result.unchanged);
    for book in &result.added {
        println!("  {} - {} ({})", book.file_path, book.title, book.format);
    }
    for fail in &result.failures {
        println!("  FAIL: {} - {}", fail.path, fail.error);
    }
}