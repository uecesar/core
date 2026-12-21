# core-flutter

Implementación independiente del **Composable Core (`core`)** para **Dart / Flutter** multiplataforma.

Este proyecto puede abrirse, compilarse, probarse y revisarse por separado del resto del Monorepo.

## Referencias Obligatorias

- [../AGENTS.md](../AGENTS.md) — Reglas maestras y flujo Spec-Driven (`/spec` y `/spec-impl`).
- [../ARCHITECTURE.md](../ARCHITECTURE.md) — Arquitectura base, Clean Code, SOLID y convenciones.
- [../standards/flutter.md](../standards/flutter.md) — Estándar específico de Flutter / Dart.
- [../specs/](../specs/) — Fuente Única de Verdad (especificaciones agnósticas).

## Estructura Prevista

```text
core-flutter/
├── AGENTS.md                  # Reglas locales del stack
├── README.md                  # Este archivo
└── packages/
    └── core_common/           # Primer paquete a implementar (spec 00-core-common)
```

> **Estado:** Estructura base lista. Sin código de negocio todavía. Próximo paso: aprobar e implementar `00-core-common` siguiendo el flujo `/spec-impl`.
