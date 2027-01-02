use super::is_remote_uri;
use crate::{CoreError, LibraryStore};

impl LibraryStore {
    /// Returns the cached waveform peaks for one book, if already extracted.
    pub fn waveform_for_book(&self, book_id: String) -> Result<Option<Vec<f32>>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.waveform(&book_id)?)
    }

    /// Decodes one book into waveform peaks, caches them, and returns them.
    ///
    /// The heavy decode runs on a dedicated thread so the bridge executor and
    /// the Dart UI stay responsive; a slow or unsupported file yields `None`
    /// instead of an error so playback is never blocked.
    pub async fn generate_waveform(&self, book_id: String) -> Result<Option<Vec<f32>>, CoreError> {
        const BARS: usize = 4000;
        let database = self.database.clone();
        let file_path = {
            let database = database
                .lock()
                .map_err(|_| CoreError::DatabaseLockPoisoned)?;
            database.book_file_path(&book_id)?
        };
        let Some(file_path) = file_path else {
            return Ok(None);
        };
        if is_remote_uri(&file_path) {
            return Ok(None);
        }
        let format = match shrovia_metadata::format::from_path(std::path::Path::new(&file_path)) {
            Some(format) => format,
            None => return Ok(None),
        };
        let path = file_path.clone();
        let (sender, receiver) = std::sync::mpsc::channel();
        std::thread::spawn(move || {
            let peaks = shrovia_metadata::waveform::waveform_peaks(
                std::path::Path::new(&path),
                format,
                BARS,
            );
            if let Some(peaks) = &peaks {
                if let Ok(mut database) = database.lock() {
                    let _ = database.save_waveform(&book_id, peaks);
                }
            }
            let _ = sender.send(peaks);
        });
        let peaks = receiver
            .recv()
            .map_err(|_| CoreError::Waveform("decode thread failed".to_string()))?;
        Ok(peaks)
    }
}
