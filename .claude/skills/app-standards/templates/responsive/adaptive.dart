// Dependency-free adaptive tokens for Flutter (copy to lib/core/adaptive.dart). Run flutter analyze after copying.
import 'package:flutter/widgets.dart';

enum WidthClass { compact, medium, expanded, large, extraLarge }

class Adaptive {
  Adaptive(this.width, this.size);
  final WidthClass width;
  final Size size;

  static Adaptive of(BuildContext context) {
    final size = MediaQuery.sizeOf(context);
    final w = size.width; // logical px == dp
    final cls = w < 600
        ? WidthClass.compact
        : w < 840
            ? WidthClass.medium
            : w < 1200
                ? WidthClass.expanded
                : w < 1600
                    ? WidthClass.large
                    : WidthClass.extraLarge;
    return Adaptive(cls, size);
  }

  double get _k {
    switch (width) {
      case WidthClass.compact:
      case WidthClass.medium:
        return 1.0;
      case WidthClass.expanded:
        return 1.125;
      case WidthClass.large:
        return 1.25;
      case WidthClass.extraLarge:
        return 1.5;
    }
  }

  double space(int n) => 4.0 * n * _k;
  double text(double base) => (base * (width.index >= 2 ? 1.0 + 0.08 * (width.index - 1) : 1.0)).clamp(12.0, 200.0);
  double get padH => width == WidthClass.compact ? 16 : width == WidthClass.medium ? 24 : width == WidthClass.expanded ? 32 : 40;
  double? get contentMaxWidth {
    switch (width) {
      case WidthClass.compact:
        return null;
      case WidthClass.medium:
        return 640;
      case WidthClass.expanded:
        return 840;
      case WidthClass.large:
        return 1040;
      case WidthClass.extraLarge:
        return 1200;
    }
  }

  int columns([double minCard = 160]) => ((size.width - 2 * padH) / (minCard + 16)).floor().clamp(1, 8);
}
// Usage: final a = Adaptive.of(context); ConstrainedBox(constraints: BoxConstraints(maxWidth: a.contentMaxWidth ?? double.infinity), child: ...)
// TV: detect the leanback feature (platform channel / device_info_plus) and apply a 1.35 type scale + 48/27 safe margins.
