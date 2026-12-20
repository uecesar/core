# Core

Fuente Única de Verdad del **Composable Core (`core`)**: especificaciones lógicas, modelos de datos canónicos, puertos y reglas deterministas agnósticas al lenguaje y framework.

Consulta [AGENTS.md](./AGENTS.md) para las reglas de diseño y el flujo Spec-Driven (`/spec` y `/spec-impl`), y [ARCHITECTURE.md](./ARCHITECTURE.md) para la arquitectura base, Clean Code, SOLID y guías por stack (`standards/`).

## Estructura

```text
.
├── AGENTS.md              # Instrucciones maestras y reglas del core
├── ARCHITECTURE.md        # Arquitectura transversal, Clean Code, SOLID y convenciones
├── standards/             # Guías por stack (Spring Boot, Flutter, Kotlin, BD, React/.NET)
├── .antigravity/skills/   # Skills de Spec-Driven Development
├── specs/                 # Especificaciones numeradas (01..08)
└── README.md
```

## Estado de Especificaciones

| ID | Módulo | Archivo | Estado |
| :--- | :--- | :--- | :--- |
| `01` | `core-identity-auth` | `specs/01-core-identity-auth.md` | Draft |
| `02` | `core-capture` | `specs/02-core-capture.md` | Pendiente |
| `03` | `core-offline-sync` | `specs/03-core-offline-sync.md` | Pendiente |
| `04` | `core-database` | `specs/04-core-database.md` | Pendiente |
| `05` | `core-docs-hardware` | `specs/05-core-docs-hardware.md` | Pendiente |
| `06` | `core-billing-payments` | `specs/06-core-billing-payments.md` | Pendiente |
| `07` | `core-geo` | `specs/07-core-geo.md` | Pendiente |
| `08` | `core-reports` | `specs/08-core-reports.md` | Pendiente |
