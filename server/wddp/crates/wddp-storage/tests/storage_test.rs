use wddp_protocol::{LibraryItemInput, NormalizedMetadata, ReadingStatus};
use wddp_storage::*;

#[test]
fn test_storage_database_and_bookmarks() {
    let db = Database::open_in_memory().expect("open in-memory db");
    let bookmark_store = BookmarkStore::new(db.clone());

    let input = LibraryItemInput {
        metadata: NormalizedMetadata {
            title: "Project Hail Mary".to_string(),
            author: "Andy Weir".to_string(),
            narrator: Some("Ray Porter".to_string()),
            series: None,
            series_number: None,
            year: Some(2021),
            format: Some("m4b".to_string()),
            filesize_bytes: Some(500_000_000),
            filesize_display: Some("500 MB".to_string()),
            language: Some("English".to_string()),
            isbn: None,
            publisher: None,
            abridged: Some(false),
            bitrate: None,
        },
        reading_status: ReadingStatus::WantToRead,
        user_notes: "Recommended by friend".to_string(),
        rating: Some(5),
    };

    let item = bookmark_store.add(input).expect("add bookmark");
    assert_eq!(item.metadata.title, "Project Hail Mary");
    assert_eq!(item.reading_status, ReadingStatus::WantToRead);

    let list = bookmark_store.list().expect("list bookmarks");
    assert_eq!(list.len(), 1);
    assert_eq!(list[0].id, item.id);

    let deleted = bookmark_store.delete(&item.id).expect("delete bookmark");
    assert!(deleted);

    let list_after = bookmark_store.list().expect("list bookmarks");
    assert_eq!(list_after.len(), 0);
}

#[test]
fn test_settings_store_defaults_and_update() {
    let db = Database::open_in_memory().expect("open in-memory db");
    let settings_store = SettingsStore::new(db);

    let defaults = settings_store.get_settings().expect("get defaults");
    assert_eq!(defaults.access_mode, "private");
    assert!(defaults.enabled_sources.contains(&"libgen".to_string()));

    let mut modified = defaults.clone();
    modified.access_mode = "family".to_string();
    settings_store.save_settings(&modified).expect("save modified");

    let loaded = settings_store.get_settings().expect("get modified");
    assert_eq!(loaded.access_mode, "family");
}
