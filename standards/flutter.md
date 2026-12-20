# Estándar de Stack — Flutter / Dart Multiplataforma

> **Referencia real:** Basado en la arquitectura de `uecesar/ue_tv` (`FLUTTER_APP_ARCHITECTURE_SPEC.md` y `ARCHITECTURE_IMPROVEMENTS_PLAN.md`).

---

## 1. Estructura de Carpetas (Clean Architecture)

```text
lib/
├── core/
│   ├── constants/           # Breakpoints (AppDimensions), textos y configuración
│   ├── network/             # Cliente HTTP (Dio + InterceptorsWrapper), manejo de errores de red
│   ├── theme/               # AppTheme (Material 3, modo claro/oscuro)
│   └── utils/               # Helpers puros reutilizables (formateadores, filtros)
├── domain/
│   ├── entities/            # Entidades puras (inmutables, CERO imports de Flutter/UI/core)
│   └── repositories/        # Contratos abstractos (Puertos)
├── data/
│   ├── datasources/         # Fuentes locales (SQLite/SharedPreferences/SecureStorage) y remotas
│   ├── models/              # DTOs con fromJson / toJson y mapeo a entidades
│   └── repositories/        # Implementaciones de los contratos de domain/
└── presentation/
    ├── controllers/         # Controladores Riverpod (Notifier / AsyncNotifier)
    ├── router/              # GoRouter (StatefulShellRoute.indexedStack + RouteArgs tipados)
    ├── pages/
    │   └── <feature>/
    │       ├── <feature>_page.dart
    │       └── widgets/     # Widgets atomizados exclusivos de la pantalla
    ├── widgets/             # Componentes compartidos reutilizables (AppDialog, botones, etc.)
    └── utils/               # ResponsiveLayout y helpers de presentación
```

## 2. Reglas de Código y Atomización

- **Atomización estricta:** ~100 líneas objetivo por archivo de widget y **≤ 30 líneas por método**.
- **Desacoplamiento de `domain/`:** Ninguna entidad o repositorio en `domain/` puede importar `package:flutter/...`, `dio`, ni constantes de presentación.
- **Gestión de estado con Riverpod (`Notifier` / `AsyncNotifier`):**
  - Usar `ref.watch` dentro de `build()` (o `ref.watch(provider.select(...))` para escuchar solo un campo específico sin sobre-reconstruir) y reservar `ref.read(provider.notifier)` únicamente para eventos/mutaciones.
  - Evitar `setState` para lógica de negocio o carga de datos; reservar `setState` / `ValueListenableBuilder` solo para estado estrictamente efímero de UI (ej. arrastrar un slider, foco local de un widget).
- **Navegación tipada con `GoRouter`:**
  - Usar `StatefulShellRoute.indexedStack` para destinos principales que deban preservar estado y scroll.
  - Pasar argumentos complejos mediante clases tipadas (`*RouteArgs`), nunca `Map<String, dynamic>` sin tipar.
- **Diseño Responsivo (Material 3 Window Size Classes):**
  - Breakpoints estándar: `compact (< 600 dp)`, `medium (600–839 dp)`, `expanded (840–1199 dp)`, `large (>= 1200 dp)`.
  - Usar `MediaQuery.sizeOf(context)` para decisiones de pantalla y `LayoutBuilder` en componentes reutilizables.
- **Cero datos ficticios:** No renderizar etiquetas, estados o botones que no estén respaldados por datos reales del modelo.

## 3. Almacenamiento Seguro y Offline-First

- **Tokens y secretos:** `flutter_secure_storage` (respaldado por Keystore en Android y Keychain en iOS).
- **Biometría local:** `local_auth` para desbloqueo local sin enviar datos biométricos al servidor.
- **Datos estructurados offline:** SQLite (`sqflite` / `drift`) con sincronización diferida según `03-core-offline-sync`.
- **Calidad:** `flutter analyze` sin advertencias y tests unitarios sobre `domain/` y `controllers/`.
