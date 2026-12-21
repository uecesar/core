# Core

**Monorepo** y Fuente Única de Verdad del **Composable Core (`core`)**: `specs/` contiene especificaciones lógicas, modelos de datos canónicos, puertos y reglas deterministas **100% agnósticas al lenguaje y framework**, mientras que cada carpeta `core-*` aloja una implementación independiente por stack.

Consulta [AGENTS.md](./AGENTS.md) para las reglas de diseño y el flujo Spec-Driven (`/spec` y `/spec-impl`), y [ARCHITECTURE.md](./ARCHITECTURE.md) para la arquitectura base, Clean Code, SOLID y guías por stack (`standards/`).

## Estructura del Monorepo

```text
.
├── .gitignore             # Reglas multi-stack (Java/Gradle, Flutter, Kotlin/Android, Node/.NET, IDEs, macOS)
├── AGENTS.md              # Instrucciones maestras y reglas del core
├── ARCHITECTURE.md        # Arquitectura transversal, Clean Code, SOLID y convenciones
├── standards/             # Guías por stack (Spring Boot, Flutter, Kotlin, BD, React/.NET)
├── .antigravity/skills/   # Skills de Spec-Driven Development
├── specs/                 # Especificaciones numeradas (00..08), 100% agnósticas al lenguaje
├── core-spring-boot/      # Proyecto independiente: Java 21+ / Spring Boot
├── core-flutter/          # Proyecto independiente: Dart / Flutter
├── core-kotlin/           # Proyecto independiente: Kotlin / Android Nativo
└── README.md
```

## Implementaciones por Stack

Cada carpeta `core-*` es un proyecto independiente que puede abrirse, compilarse, probarse y revisarse por separado, con sus propios `README.md` y `AGENTS.md` referenciando `../ARCHITECTURE.md`, `../standards/<stack>.md` y `../specs/`.

| Carpeta | Stack | Guía de Estándar | Estado |
| :--- | :--- | :--- | :--- |
| [core-spring-boot/](./core-spring-boot/README.md) | Java 21+ / Spring Boot (3.x – 4.x) | [standards/spring-boot.md](./standards/spring-boot.md) | Estructura base |
| [core-flutter/](./core-flutter/README.md) | Dart / Flutter | [standards/flutter.md](./standards/flutter.md) | Estructura base |
| [core-kotlin/](./core-kotlin/README.md) | Kotlin / Android Nativo | [standards/kotlin-android.md](./standards/kotlin-android.md) | Estructura base |

## Estado de Especificaciones

| ID | Módulo | Archivo | Estado |
| :--- | :--- | :--- | :--- |
| `00` | `core-common` | `specs/00-core-common.md` | Draft |
| `01` | `core-identity-auth` | `specs/01-core-identity-auth.md` | Draft |
| `02` | `core-capture` | `specs/02-core-capture.md` | Draft |
| `03` | `core-offline-sync` | `specs/03-core-offline-sync.md` | Draft |
| `04` | `core-database` | `specs/04-core-database.md` | Draft |
| `05` | `core-docs-hardware` | `specs/05-core-docs-hardware.md` | Draft |
| `06` | `core-billing-payments` | `specs/06-core-billing-payments.md` | Draft |
| `07` | `core-geo` | `specs/07-core-geo.md` | Draft |
| `08` | `core-reports` | `specs/08-core-reports.md` | Draft |
