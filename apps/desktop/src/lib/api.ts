import { invoke, isTauri } from "@tauri-apps/api/core";
import { mockApi } from "./mock";
import type {
  BookDetail,
  BookSummary,
  Bookmark,
  LibraryFolder,
  MpvStatus,
  ScanSummary,
} from "./types";

export const api = {
  scanLibrary: (folderPath: string): Promise<ScanSummary> =>
    isTauri() ? invoke("scan_library", { folderPath }) : mockApi.scanLibrary(folderPath),

  listBooks: (): Promise<BookSummary[]> =>
    isTauri() ? invoke("list_books") : mockApi.listBooks(),

  getBook: (bookId: string): Promise<BookDetail> =>
    isTauri() ? invoke("get_book", { bookId }) : mockApi.getBook(bookId),

  libraryFolder: (): Promise<LibraryFolder | null> =>
    isTauri() ? invoke("library_folder") : mockApi.libraryFolder(),

  savePosition: (
    bookId: string,
    positionMs: number,
    durationMs: number,
  ): Promise<void> =>
    isTauri()
      ? invoke("save_position", { bookId, positionMs, durationMs })
      : mockApi.savePosition(bookId, positionMs, durationMs),

  saveSpeed: (bookId: string, speed: number): Promise<void> =>
    isTauri() ? invoke("save_speed", { bookId, speed }) : mockApi.saveSpeed(bookId, speed),

  listBookmarks: (bookId: string): Promise<Bookmark[]> =>
    isTauri() ? invoke("list_bookmarks", { bookId }) : mockApi.listBookmarks(bookId),

  addBookmark: (
    bookId: string,
    positionMs: number,
    note?: string | null,
  ): Promise<number> =>
    isTauri()
      ? invoke("add_bookmark", { bookId, positionMs, note: note ?? null })
      : mockApi.addBookmark(bookId, positionMs, note),

  deleteBookmark: (id: number): Promise<void> =>
    isTauri() ? invoke("delete_bookmark", { id }) : mockApi.deleteBookmark(id),

  mpvPlay: (path: string, startMs: number, speed: number): Promise<void> =>
    isTauri() ? invoke("mpv_play", { path, startMs, speed }) : mockApi.mpvPlay(path, startMs, speed),

  mpvSetPaused: (paused: boolean): Promise<void> =>
    isTauri() ? invoke("mpv_set_paused", { paused }) : mockApi.mpvSetPaused(paused),

  mpvSeekRelative: (seconds: number): Promise<void> =>
    isTauri() ? invoke("mpv_seek_relative", { seconds }) : mockApi.mpvSeekRelative(seconds),

  mpvSeekAbsolute: (seconds: number): Promise<void> =>
    isTauri() ? invoke("mpv_seek_absolute", { seconds }) : mockApi.mpvSeekAbsolute(seconds),

  mpvSetSpeed: (speed: number): Promise<void> =>
    isTauri() ? invoke("mpv_set_speed", { speed }) : mockApi.mpvSetSpeed(speed),

  mpvSetVolume: (volume: number): Promise<void> =>
    isTauri() ? invoke("mpv_set_volume", { volume }) : mockApi.mpvSetVolume(volume),

  mpvStop: (): Promise<void> => (isTauri() ? invoke("mpv_stop") : mockApi.mpvStop()),

  mpvSetAudioFilter: (filter: string): Promise<void> =>
    isTauri() ? invoke("mpv_set_audio_filter", { filter }) : mockApi.mpvSetAudioFilter(filter),

  mpvStatus: (): Promise<MpvStatus> =>
    isTauri() ? invoke("mpv_status") : mockApi.mpvStatus(),

  /** Average cover hue as #rrggbb, or null without readable cover art. */
  coverAccent: (bookId: string): Promise<string | null> =>
    isTauri() ? invoke("cover_accent", { bookId }) : mockApi.coverAccent(bookId),

  setFavorite: (bookId: string, favorite: boolean): Promise<void> =>
    isTauri() ? invoke("set_favorite", { bookId, favorite }) : mockApi.setFavorite(bookId, favorite),

  getSetting: (key: string): Promise<string | null> =>
    isTauri() ? invoke("get_setting", { key }) : mockApi.getSetting(key),

  setSetting: (key: string, value: string): Promise<void> =>
    isTauri() ? invoke("set_setting", { key, value }) : mockApi.setSetting(key, value),

  getCoverData: (path: string): Promise<string | null> =>
    isTauri() ? invoke("get_cover_data", { path }) : mockApi.getCoverData(path),
};
