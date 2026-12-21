# core-spring-boot

Implementación independiente del **Composable Core (`core`)** para **Java 21+ / Spring Boot (3.x – 4.x)**.

Este proyecto puede abrirse, compilarse, probarse y revisarse por separado del resto del Monorepo.

## Referencias Obligatorias

- [../AGENTS.md](../AGENTS.md) — Reglas maestras y flujo Spec-Driven (`/spec` y `/spec-impl`).
- [../ARCHITECTURE.md](../ARCHITECTURE.md) — Arquitectura base, Clean Code, SOLID y convenciones.
- [../standards/spring-boot.md](../standards/spring-boot.md) — Estándar específico de Java 21+ / Spring Boot.
- [../specs/](../specs/) — Fuente Única de Verdad (especificaciones agnósticas).

## Estructura Prevista

```text
core-spring-boot/
├── AGENTS.md        # Reglas locales del stack
├── README.md        # Este archivo
└── core-common/     # Primer módulo a implementar (spec 00-core-common)
```

> **Estado:** Estructura base lista. Sin código de negocio todavía. Próximo paso: aprobar e implementar `00-core-common` siguiendo el flujo `/spec-impl`.
