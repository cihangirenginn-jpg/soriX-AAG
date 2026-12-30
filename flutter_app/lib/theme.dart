import 'package:flutter/material.dart';

/// Pine green ground, one warm accent. The accent only marks what is live or can be pressed.
class SorixColors extends ThemeExtension<SorixColors> {
  final Color stage;
  final Color onStage;
  final Color onStageMuted;
  final Color live;
  final Color good;
  final Color warn;

  const SorixColors({
    required this.stage,
    required this.onStage,
    required this.onStageMuted,
    required this.live,
    required this.good,
    required this.warn,
  });

  static const light = SorixColors(
    stage: Color(0xFF0E3A33),
    onStage: Color(0xFFEEF5EF),
    onStageMuted: Color(0xFFA9C6BC),
    live: Color(0xFFFFB066),
    good: Color(0xFF14785F),
    warn: Color(0xFFB4530A),
  );

  static const dark = SorixColors(
    stage: Color(0xFF0E3A33),
    onStage: Color(0xFFEEF5EF),
    onStageMuted: Color(0xFFA9C6BC),
    live: Color(0xFFFFB066),
    good: Color(0xFF6FD6A8),
    warn: Color(0xFFFFB066),
  );

  static SorixColors of(BuildContext context) =>
      Theme.of(context).extension<SorixColors>() ?? dark;

  @override
  SorixColors copyWith() => this;

  @override
  SorixColors lerp(SorixColors? other, double t) =>
      t < 0.5 ? this : other ?? this;
}

/// Uses the font of the phone, so nothing has to be fetched from the internet.
ThemeData sorixTheme(Brightness brightness) {
  final dark = brightness == Brightness.dark;
  final ground = dark ? const Color(0xFF0B1F1C) : const Color(0xFFF1F5F0);
  final raised = dark ? const Color(0xFF14302B) : Colors.white;
  final line = dark ? const Color(0xFF24483F) : const Color(0xFFD3DFD7);
  final ink = dark ? const Color(0xFFEEF5EF) : const Color(0xFF0B1F1C);
  final muted = dark ? const Color(0xFFA9C6BC) : const Color(0xFF4C675F);
  final accent = dark ? const Color(0xFFFFB066) : const Color(0xFF0E5A4C);
  final onAccent = dark ? const Color(0xFF2A1500) : Colors.white;
  final scheme = ColorScheme(
    brightness: brightness,
    primary: accent,
    onPrimary: onAccent,
    secondary: accent,
    onSecondary: onAccent,
    surface: ground,
    onSurface: ink,
    onSurfaceVariant: muted,
    surfaceContainerLowest: ground,
    surfaceContainerLow: raised,
    surfaceContainer: raised,
    surfaceContainerHigh: raised,
    surfaceContainerHighest: raised,
    outline: line,
    outlineVariant: line,
    error: dark ? const Color(0xFFFF9C8A) : const Color(0xFFB3261E),
    onError: dark ? const Color(0xFF3A0A02) : Colors.white,
  );
  final field = OutlineInputBorder(
    borderRadius: BorderRadius.circular(28),
    borderSide: BorderSide(color: line),
  );
  return ThemeData(
    useMaterial3: true,
    colorScheme: scheme,
    scaffoldBackgroundColor: ground,
    extensions: [dark ? SorixColors.dark : SorixColors.light],
    appBarTheme: AppBarTheme(
      backgroundColor: ground,
      foregroundColor: ink,
      elevation: 0,
      scrolledUnderElevation: 0,
    ),
    inputDecorationTheme: InputDecorationTheme(
      filled: true,
      fillColor: raised,
      contentPadding: const EdgeInsets.symmetric(horizontal: 20, vertical: 16),
      border: field,
      enabledBorder: field,
      focusedBorder:
          field.copyWith(borderSide: BorderSide(color: accent, width: 2)),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        foregroundColor: ink,
        side: BorderSide(color: line),
        minimumSize: const Size(0, 48),
      ),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(minimumSize: const Size(0, 48)),
    ),
    dividerTheme: DividerThemeData(color: line, space: 1),
    snackBarTheme: const SnackBarThemeData(behavior: SnackBarBehavior.floating),
  );
}
