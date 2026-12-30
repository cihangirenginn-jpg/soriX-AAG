import 'package:flutter/material.dart';
import 'screens/assistant_screen.dart';
import 'theme.dart';

class SorixApp extends StatelessWidget {
  const SorixApp({super.key});

  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'soriX-AAG',
        debugShowCheckedModeBanner: false,
        theme: sorixTheme(Brightness.light),
        darkTheme: sorixTheme(Brightness.dark),
        home: const AssistantScreen(),
      );
}
