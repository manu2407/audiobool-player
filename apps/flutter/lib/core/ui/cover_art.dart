import 'dart:io';

import 'package:flutter/material.dart';

/// Cover artwork thumbnail with decoded-size budgeting and a themed fallback.
/// Supports absolute file paths and Flutter asset paths (`assets/...` or
/// `asset:...`).
class CoverArt extends StatelessWidget {
  final String? path;
  final double width;
  final double height;
  final double borderRadius;
  final Color backgroundColor;
  final Color iconColor;
  final IconData icon;

  const CoverArt({
    super.key,
    required this.path,
    required this.width,
    required this.height,
    this.borderRadius = 8.0,
    this.backgroundColor = const Color(0xFF2A2F3E),
    this.iconColor = const Color(0xFF6E85B7),
    this.icon = Icons.menu_book_rounded,
  });

  @override
  Widget build(BuildContext context) {
    final Widget fallback = Container(
      color: backgroundColor,
      child: Center(child: Icon(icon, color: iconColor)),
    );

    Widget image = fallback;
    if (path != null) {
      final cacheWidth =
          (width * MediaQuery.devicePixelRatioOf(context)).round();
      if (path!.startsWith('asset:') || path!.startsWith('assets/')) {
        final assetName = path!.startsWith('asset:')
            ? path!.substring('asset:'.length)
            : path!;
        image = Image.asset(
          assetName,
          fit: BoxFit.cover,
          cacheWidth: cacheWidth,
          frameBuilder: (context, child, frame, wasSynchronouslyLoaded) {
            if (wasSynchronouslyLoaded || frame != null) return child;
            return fallback;
          },
          errorBuilder: (_, __, ___) => fallback,
        );
      } else {
        image = Image.file(
          File(path!),
          fit: BoxFit.cover,
          cacheWidth: cacheWidth,
          frameBuilder: (context, child, frame, wasSynchronouslyLoaded) {
            if (wasSynchronouslyLoaded || frame != null) return child;
            return fallback;
          },
          errorBuilder: (_, __, ___) => fallback,
        );
      }
    }

    return ClipRRect(
      borderRadius: BorderRadius.circular(borderRadius),
      child: SizedBox(
        width: width,
        height: height,
        child: image,
      ),
    );
  }
}
