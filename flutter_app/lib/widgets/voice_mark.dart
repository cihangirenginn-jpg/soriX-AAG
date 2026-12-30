import 'package:flutter/material.dart';

/// The soriX-AAG mark: sound bars that form an X. At [open] 0 the bars rest as a row of dots.
///
/// The Android icons are drawn from the same numbers.
class VoiceMark extends StatelessWidget {
  final double size;
  final double open;
  final Color color;
  final Color centre;

  const VoiceMark({
    super.key,
    required this.size,
    required this.color,
    required this.centre,
    this.open = 1,
  });

  @override
  Widget build(BuildContext context) => TweenAnimationBuilder<double>(
        tween: Tween(end: open),
        duration: MediaQuery.disableAnimationsOf(context)
            ? Duration.zero
            : const Duration(milliseconds: 450),
        curve: Curves.easeOutBack,
        builder: (_, value, __) => CustomPaint(
          size: Size.square(size),
          painter: _MarkPainter(value, color, centre),
        ),
      );
}

class _MarkPainter extends CustomPainter {
  // x, distance from the middle line, length
  static const _bars = [
    (14.0, 30.0, 20.0),
    (32.0, 16.0, 18.0),
    (50.0, 0.0, 16.0),
    (68.0, 16.0, 18.0),
    (86.0, 30.0, 20.0),
  ];
  static const _width = 11.0;

  final double open;
  final Color color;
  final Color centre;

  const _MarkPainter(this.open, this.color, this.centre);

  @override
  void paint(Canvas canvas, Size size) {
    canvas.scale(size.width / 100);
    for (final (x, distance, length) in _bars) {
      final paint = Paint()
        ..color = distance == 0 ? centre : color
        ..strokeWidth = _width
        ..strokeCap = StrokeCap.round;
      // A zero length line would not be drawn everywhere, so a trace remains.
      final half = ((length - _width) / 2 * open).clamp(0.05, 50.0);
      for (final side in distance == 0 ? const [0] : const [-1, 1]) {
        final y = 50 + side * distance * open;
        canvas.drawLine(Offset(x, y - half), Offset(x, y + half), paint);
      }
    }
  }

  @override
  bool shouldRepaint(_MarkPainter old) =>
      old.open != open || old.color != color || old.centre != centre;
}
