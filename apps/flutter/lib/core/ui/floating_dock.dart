import 'dart:ui';
import 'package:flutter/material.dart';
import '../theme/theme_controller.dart';

class DockDestination {
  final IconData icon;
  final IconData selectedIcon;
  final String label;

  const DockDestination({
    required this.icon,
    required this.selectedIcon,
    required this.label,
  });
}

/// Floating translucent bottom navigation dock with live theme palette integration.
class FloatingDockNav extends StatelessWidget {
  final int selectedIndex;
  final ValueChanged<int> onDestinationSelected;
  final List<DockDestination> destinations;

  const FloatingDockNav({
    super.key,
    required this.selectedIndex,
    required this.onDestinationSelected,
    required this.destinations,
  });

  @override
  Widget build(BuildContext context) {
    final palette = ThemeController.instance.palette;

    return SafeArea(
      top: false,
      child: Padding(
        padding: const EdgeInsets.symmetric(
          horizontal: 24.0,
          vertical: 12.0,
        ),
        child: ClipRRect(
          borderRadius: BorderRadius.circular(100.0),
          child: BackdropFilter(
            filter: ImageFilter.blur(sigmaX: 10, sigmaY: 10),
            child: Container(
              height: 64.0,
              padding: const EdgeInsets.symmetric(horizontal: 16.0),
              decoration: BoxDecoration(
                color: palette.bgGlass,
                borderRadius: BorderRadius.circular(100.0),
                border: Border.all(
                  color: const Color(0x14FFFFFF),
                  width: 1,
                ),
                boxShadow: const [
                  BoxShadow(
                    color: Colors.black26,
                    blurRadius: 16,
                    offset: Offset(0, 4),
                  ),
                ],
              ),
              child: Row(
                mainAxisAlignment: MainAxisAlignment.spaceAround,
                children: List.generate(destinations.length, (index) {
                  final destination = destinations[index];
                  final isSelected = index == selectedIndex;

                  return InkWell(
                    onTap: () => onDestinationSelected(index),
                    borderRadius: BorderRadius.circular(100.0),
                    child: AnimatedContainer(
                      duration: const Duration(milliseconds: 200),
                      padding: const EdgeInsets.symmetric(
                        horizontal: 16.0,
                        vertical: 10.0,
                      ),
                      decoration: isSelected
                          ? BoxDecoration(
                              color: palette.accentPrimary,
                              borderRadius: BorderRadius.circular(100.0),
                            )
                          : null,
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Icon(
                            isSelected
                                ? destination.selectedIcon
                                : destination.icon,
                            color: isSelected
                                ? Colors.white
                                : palette.textSecondary,
                            size: 22,
                          ),
                          if (isSelected) ...[
                            const SizedBox(width: 8.0),
                            Text(
                              destination.label,
                              style: const TextStyle(
                                color: Colors.white,
                                fontSize: 13,
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                          ],
                        ],
                      ),
                    ),
                  );
                }),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
