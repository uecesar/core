# AGENTS — `core-kotlin`

> **Proyecto independiente** dentro del Monorepo `core`. Implementación en **Kotlin / Android Nativo**.

## Fuente de Verdad (Obligatorio leer antes de implementar)

1. [../AGENTS.md](../AGENTS.md) — Reglas del core y flujo Spec-Driven (`/spec` y `/spec-impl`).
2. [../ARCHITECTURE.md](../ARCHITECTURE.md) — Clean Architecture, SOLID y convenciones.
3. [../standards/kotlin-android.md](../standards/kotlin-android.md) — MVVM, Coroutines/`Flow`, Room, DataStore cifrado y KDoc.
4. [../specs/](../specs/) — Solo implementar specs en estado **`Approved`**.

## Reglas Locales del Stack

- No modificar `../specs/` con detalles de Kotlin o Android; las specs permanecen 100% agnósticas.
- `domain/` puro (sin dependencias de Android/UI/Room); persistir offline primero y usar `Dispatchers.IO` para E/S.
- Métodos ≤ 30 líneas, Composables atomizados (~100 líneas) y KDoc en español en API pública.
- Mantener la configuración de build (Gradle), pruebas y módulos autocontenida dentro de `core-kotlin/`.
- Si un requisito cambia durante la implementación, detenerse, actualizar primero la spec en `../specs/` y luego continuar.
