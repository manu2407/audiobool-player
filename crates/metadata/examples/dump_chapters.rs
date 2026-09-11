use std::path::Path;

fn main() {
    for path in std::env::args().skip(1) {
        let path = Path::new(&path);
        match audiobool_metadata::embedded::embedded_chapters(path) {
            Some(chapters) if !chapters.is_empty() => {
                println!("== {} ({} chapters)", path.display(), chapters.len());
                for (i, c) in chapters.iter().enumerate() {
                    let end = if c.end_ms > 0 {
                        format!("{:.1}s", c.end_ms as f64 / 1000.0)
                    } else {
                        "end".to_string()
                    };
                    println!(
                        "  {:>3}  {:>10.1}s -> {}  {}",
                        i + 1,
                        c.start_ms as f64 / 1000.0,
                        end,
                        c.title
                    );
                }
            }
            other => println!("== {} => {:?}", path.display(), other),
        }
    }
}