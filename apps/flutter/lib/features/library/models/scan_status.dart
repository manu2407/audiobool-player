/// Scan progress state emitted during folder scanning.
class ScanStatus {
  final bool isScanning;
  final double progress; // 0.0 to 1.0
  final int scannedCount;
  final int totalCount;
  final String? currentPath;
  final String? errorMessage;

  const ScanStatus({
    required this.isScanning,
    this.progress = 0.0,
    this.scannedCount = 0,
    this.totalCount = 0,
    this.currentPath,
    this.errorMessage,
  });

  static const idle = ScanStatus(isScanning: false);

  ScanStatus copyWith({
    bool? isScanning,
    double? progress,
    int? scannedCount,
    int? totalCount,
    String? currentPath,
    String? errorMessage,
  }) {
    return ScanStatus(
      isScanning: isScanning ?? this.isScanning,
      progress: progress ?? this.progress,
      scannedCount: scannedCount ?? this.scannedCount,
      totalCount: totalCount ?? this.totalCount,
      currentPath: currentPath ?? this.currentPath,
      errorMessage: errorMessage ?? this.errorMessage,
    );
  }
}
