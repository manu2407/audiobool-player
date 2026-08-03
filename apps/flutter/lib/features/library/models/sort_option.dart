/// Sorting criteria for library books.
enum SortOption {
  recentlyAdded('Recently Added'),
  title('Title'),
  author('Author'),
  duration('Duration');

  final String label;
  const SortOption(this.label);
}
