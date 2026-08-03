import '../models/book_summary.dart';
import '../models/chapter.dart';
import '../models/scan_status.dart';
import '../models/sort_option.dart';

/// Abstract contract for library data operations.
/// Backed by `flutter_rust_bridge` and SQLite database.
abstract class LibraryRepository {
  /// Stream emitting background scan progress updates.
  Stream<ScanStatus> get scanStatus;

  /// Fetch all books with optional search query and sorting.
  Future<List<BookSummary>> fetchBooks({
    String? searchQuery,
    SortOption sort = SortOption.recentlyAdded,
  });

  /// Fetch chapters for a given book ID.
  Future<List<Chapter>> fetchChapters(String bookId);

  /// Trigger folder selection & scanning.
  Future<void> scanFolder(String folderPath);

  /// Fetch currently configured library folder path.
  Future<String?> getSelectedFolder();

  /// Save configured library folder path.
  Future<void> setSelectedFolder(String path);

  /// Release repository resources (streams, database connections).
  void dispose();
}
