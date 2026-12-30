import 'dart:io';
import 'package:flutter_test/flutter_test.dart';

void main() {
  // The rule comes from AGENTS.md: plain ASCII hyphens only.
  test('no em or en dashes in our text files', () {
    final dash = RegExp('[\u2013\u2014]');
    const kinds = [
      '.md',
      '.dart',
      '.kt',
      '.sh',
      '.gradle',
      '.xml',
      '.yaml',
      '.svg'
    ];
    const skip = ['build', '.dart_tool', '.gradle', '.git', 'assets'];
    final found = <String>[];
    void walk(Directory dir) {
      for (final entry in dir.listSync(followLinks: false)) {
        final name = entry.uri.pathSegments.lastWhere((s) => s.isNotEmpty);
        if (entry is Directory) {
          if (!skip.contains(name)) walk(entry);
        } else if (entry is File && kinds.any(name.endsWith)) {
          if (dash.hasMatch(entry.readAsStringSync())) found.add(entry.path);
        }
      }
    }

    walk(Directory('..'));
    expect(found, isEmpty);
  });
}
