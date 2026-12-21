# AGENTS — `core-flutter`

> **Proyecto independiente** dentro del Monorepo `core`. Implementación en **Dart / Flutter**.

## Fuente de Verdad (Obligatorio leer antes de implementar)

1. [../AGENTS.md](../AGENTS.md) — Reglas del core y flujo Spec-Driven (`/spec` y `/spec-impl`).
2. [../ARCHITECTURE.md](../ARCHITECTURE.md) — Clean Architecture, SOLID y convenciones.
3. [../standards/flutter.md](../standards/flutter.md) — Capas `domain`/`data`/`presentation`, Riverpod, GoRouter y atomización.
4. [../specs/](../specs/) — Solo implementar specs en estado **`Approved`**.

## Reglas Locales del Stack

- No modificar `../specs/` con detalles de Dart o Flutter; las specs permanecen 100% agnósticas.
- `domain/` no puede importar `package:flutter/...`, `dio` ni constantes de presentación.
- Mantener archivos de widget ~100 líneas, métodos ≤ 30 líneas, `flutter analyze` limpio y DartDoc en español en API pública.
- Mantener la configuración de build (`pubspec.yaml`, análisis y tests) autocontenida dentro de `core-flutter/`.
- Si un requisito cambia durante la implementación, detenerse, actualizar primero la spec en `../specs/` y luego continuar.
