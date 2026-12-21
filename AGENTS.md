# Core — Blueprint Maestro (Agnóstico al Lenguaje)

> **Propósito:** Este repositorio es un **Monorepo** y la **Fuente Única de Verdad** del *Composable Core* (`core`). En `specs/` se diseñan, refinan y versionan las **especificaciones lógicas, contratos de datos, puertos y reglas deterministas** 100% agnósticas al lenguaje; cada carpeta `core-*` en la raíz aloja una implementación independiente por stack.

---

## 1. Filosofía y Reglas Innegociables para Antigravity

Al generar especificaciones (`/spec`) o implementar módulos (`/spec-impl`) a partir de este repositorio, sigue estrictamente estas reglas:

1. **Agnóstico al Lenguaje y Stack:**
   - Nunca menciones frameworks ni librerías concretas dentro de las reglas de negocio ni en los modelos canónicos.
   - Usa **tipos neutros**: `string`, `uuid`, `int32`, `int64`, `decimal`, `boolean`, `timestamp_utc`, `bytes`, `enum`, `json`.
   - Un mismo módulo especificado aquí debe poder implementarse indistintamente en:
     - **Mobile:** Kotlin (Android Nativo), Swift (iOS Nativo), Flutter (Dart) o React Native.
     - **Web:** Next.js, React o Flutter Web.
     - **Backend:** Spring Boot (Java), NestJS (TypeScript) o .NET (C#).
     - **Base de Datos:** PostgreSQL/PostGIS, SQL Server, MySQL, Oracle o SQLite.

2. **Cero Lógica de Rubro en el Core (Composable Core):**
   - Prohibido escribir condicionales por tipo de negocio o términos como *"hotel"*, *"huésped"*, *"municipalidad"*, *"canasta"*, *"colegiado"* o *"arquitecto"* dentro de las specs del core.
   - El core solo conoce abstracciones universales (ej. `ScannedIdentity`, `OutboxEvent`, `LedgerEntry`, `DocumentRecord`, `GeoStop`, `ExportTable`).

3. **Offline-First por Defecto:**
   - Todo módulo operativo debe asumir conectividad intermitente o nula, persistencia local inmediata y sincronización diferida o en red local (LAN Mesh).

4. **Costo Operativo $0 en Primitivas Geoespaciales:**
   - Ningún módulo del core debe obligar al uso de APIs cloud de cobro por petición para mapas o búsquedas básicas.

5. **Flujo de Trabajo Spec-Driven (`Klerith/fernando-skills`):**
   - **Obligatorio leer la skill antes de actuar:** `.antigravity/skills/spec/SKILL.md` (para `/spec`) y `.antigravity/skills/spec-impl/SKILL.md` (para `/spec-impl`), registrados también mediante `.agents/skills.json`.
   - **Fase `/spec`:** Describe el problema (no la solución), haz preguntas aclaratorias antes de escribir nada, refina en 2–3 iteraciones y guarda en `specs/NN-slug.md` con estado `Draft`. **Solo el humano cambia el estado a `Approved`.**
   - **Fase `/spec-impl`:** Valida que la spec esté en `Approved` antes de escribir código, respeta `specs/.spec-config.yml` (`AutoCreateBranch`, `AutoCommitSteps`), muestra el resumen previo (objetivo, alcance, plan y criterios) antes del Paso 1 y aplica obligatoriamente las reglas de `ARCHITECTURE.md` y `standards/<stack>.md`. Implementa **paso a paso con pausas** (30–50 líneas por paso) y cierra verificando el checklist de criterios uno por uno antes de que el humano cambie el estado a `Implemented`. Si algo cambia a mitad de camino, se detiene la implementación, se actualiza primero la spec y luego se continúa.

---

## 2. Estructura del Repositorio

```text
core/
├── .gitignore                       # Reglas multi-stack (Java/Gradle, Flutter, Kotlin/Android, Node/.NET, IDEs, macOS)
├── AGENTS.md                        # Este archivo (instrucciones maestras para Antigravity)
├── ARCHITECTURE.md                  # Arquitectura base, Clean Code, SOLID, API y nomenclaturas
├── .antigravity/skills/             # Skills instaladas de Klerith/fernando-skills
├── standards/                       # Guías concretas por tecnología/stack
│   ├── spring-boot.md               # Java 21+ / Spring Boot (ref. authentication-backend)
│   ├── flutter.md                   # Flutter / Dart (ref. ue_tv)
│   ├── kotlin-android.md            # Kotlin / Android Nativo (offline-first)
│   ├── databases.md                 # SQL Server, PostgreSQL y SQLite
│   └── secondary-stacks.md          # React / Next.js y .NET (C#)
├── specs/                           # Blueprints numerados secuencialmente (100% agnósticos al lenguaje)
│   ├── 00-core-common.md            # Primitivas compartidas (Result, ApiResponse, Clock, UUIDv7, Hash, QR)
│   ├── 01-core-identity-auth.md     # RBAC, turnos, JWT/OAuth2, auditoría inmutable, Ley N.º 29733
│   ├── 02-core-capture.md           # Extractor universal de identidad (MRZ TD1/TD3 + PDF417 + QR)
│   ├── 03-core-offline-sync.md      # Patrón Outbox + Transporte Dual (LAN Mesh + Cloud API)
│   ├── 04-core-database.md          # Esquema lógico ANSI, outbox_events, importador CSV/XLSX
│   ├── 05-core-docs-hardware.md     # PDF+QR/CUV, Firma Digital (Ley N.º 27269), ESC/POS, SignaturePad
│   ├── 06-core-billing-payments.md  # Libro mayor genérico + adaptadores Perú (RENIEC, SUNAT, OSE, pasarelas)
│   ├── 07-core-geo.md               # Primitivas espaciales, secuencias direccionales (GTFS), FTS5/PMTiles
│   └── 08-core-reports.md           # Exportación tabular local/remota (XLSX, CSV, PDF con imágenes)
├── core-spring-boot/                # Proyecto independiente: Java 21+ / Spring Boot
├── core-flutter/                    # Proyecto independiente: Dart / Flutter
├── core-kotlin/                     # Proyecto independiente: Kotlin / Android Nativo
└── README.md
```

### Reglas de Monorepo

- **`specs/` es 100% agnóstico:** Prohibido incluir código, dependencias o detalles de un stack específico dentro de `specs/`.
- **Aislamiento entre proyectos `core-*`:** Cada carpeta `core-*` es un proyecto independiente que puede abrirse, compilarse, probarse y revisarse por separado, con su propia configuración de build y sus propios `README.md` y `AGENTS.md` apuntando a `../ARCHITECTURE.md`, `../standards/<stack>.md` y `../specs/`.
- **Sin acoplamiento cruzado:** Ningún proyecto `core-*` debe importar archivos ni código de otro `core-*`.

---

## 3. Catálogo de Módulos Base (Contexto de Referencia)

| ID | Módulo | Alcance Agnóstico | Notas de Adaptación / Plataforma |
| :--- | :--- | :--- | :--- |
| `00` | `core-common` | Primitivas compartidas: `Result<T, E>`, `ApiResponse<T>`, `Clock`, `IdGenerator` (UUIDv7), `HashService`, `Base64Codec`, `RandomProvider` y `QrCodeGenerator` offline. | Módulo base sin dependencias de negocio; reutilizado por `01`..`08` para evitar duplicación. |
| `01` | `core-identity-auth` | Autenticación, RBAC granular, sesiones/turnos, bitácora inmutable (usuario, IP/dispositivo, payload antes/después) y consentimiento de datos personales (Ley N.º 29733). | Compatible con JWT/OAuth2 en nube y roles locales por dispositivo/turno en offline. |
| `02` | `core-capture` | Lectura de documentos de identidad: MRZ (TD1/TD2/TD3) con validación de dígitos de control (*check digits*), código de barras PDF417 (DNI azul/amarillo) y QR. Salida única: `ScannedIdentity`. | En Android/iOS usa cámara en tiempo real + ML Kit/Vision; desacoplado de cualquier UI. |
| `03` | `core-offline-sync` | Patrón Outbox + dos transportes intercambiables: `LocalMeshTransport` (red local LAN/Hotspot sin internet con WebSockets + mDNS/NSD y cálculo de `hostTimeOffsetMs`) y `RemoteApiTransport` (nube). | En Android requiere `MulticastLock` y servicio en primer plano para el nodo maestro (Ktor CIO embebido). |
| `04` | `core-database` | Esquema relacional lógico ANSI (entidades base, tabla genérica `outbox_events` e importador dinámico de CSV/XLSX a tablas locales). | Implementable en SQLite/Room, PostgreSQL, SQL Server, MySQL u Oracle. |
| `05` | `core-docs-hardware` | Generador de PDFs con plantilla + QR dinámico + CUV, interfaz de Firma Digital (Ley N.º 27269), captura de firma táctil (`SignaturePad` a bytes/Base64) y cola de impresión térmica ESC/POS (58/80 mm). | Bluetooth Clásico (SPP/RFCOMM), USB OTG/Serial o SDK nativo POS en móvil. |
| `06` | `core-billing-payments` | Libro mayor genérico (cargos, abonos, estados de cuenta) y contratos *Adapter* para Perú: consulta DNI (RENIEC), RUC (SUNAT), facturación electrónica (OSE/PSE) y pasarelas (Culqi, Niubiz, Yape/Plin). | Permite intercambiar proveedor sin tocar la lógica de negocio. |
| `07` | `core-geo` | Primitivas espaciales (puntos, polilíneas, búsqueda por radio con *bounding box* + Haversine), secuencias direccionales estrictas (`stop_sequence` ida/vuelta compatibles con GTFS) y búsqueda híbrida local (FTS5) + fallback externo (Photon / Geocoder nativo). | En backend usa PostGIS/Spatial; en móvil SQLite + FTS5 + PMTiles/MapLibre GL. |
| `08` | `core-reports` | Motor de exportación local y remota a `.xlsx`, `.csv` y `.pdf` con soporte para incrustar imágenes/firmas y códigos QR sin conexión a internet. | Útil para liquidaciones, padrones, registros contables y constancias. |

---

## 4. Plantilla Obligatoria para cada `specs/NN-modulo.md`

Cada especificación debe contener exactamente estas **6 secciones**:

1. **Objetivo en una oración** (con estado: `Draft` | `Approved`).
2. **Alcance explícito y Fuera de alcance (`Out of Scope`)** (qué resuelve y qué tiene prohibido conocer).
3. **Modelo de Datos Canónico** (entidades, campos, tipos neutros y nulabilidad) + **Puertos** (contratos de entrada/salida en pseudocódigo).
4. **Reglas de Negocio y Algoritmos Deterministas** (paso a paso, validaciones, manejo de errores, resolución de conflictos) + **Notas de Plataforma** (solo al traducir a un stack específico).
5. **Plan de Implementación Ordenado** (pasos secuenciales cortos de 30–50 líneas que dejen el módulo en estado funcional).
6. **Criterios de Aceptación Verificables** (checklist booleano Sí/No) + **Decisiones Tomadas y Descartadas** (con razón breve).

---

## 5. Blindaje Legal y Propiedad Intelectual (Referencia para Licitaciones)

- Todo módulo derivado de estas specs debe declararse en la **Matriz de Licenciamiento** de contratos institucionales como un *framework/core preexistente* y versionado (bajo licencia permisiva como MIT o Apache 2.0) sobre el cual se construye el desarrollo a medida del cliente.
- Las dependencias externas elegidas al implementar cada módulo deben ser LTS y pasar auditoría SCA (sin vulnerabilidades críticas/altas en CVE/NVD).

---

## 6. Arranque Rápido en Local

```bash
# 1. Clonar las skills de Spec-Driven Development
git clone https://github.com/Klerith/fernando-skills ~/.fernando-skills

# 2. Crear repositorio e instalar skills para Antigravity
mkdir -p core/specs && cd core
~/.fernando-skills/scripts/install-to-agent.sh antigravity

# 3. Guardar este archivo como AGENTS.md en la raíz y hacer commit inicial
git init
git add AGENTS.md .antigravity/
git commit -m "chore: init core with spec-driven instructions"
```

---

## 7. Primer Prompt Sugerido para Antigravity

> *"Lee `AGENTS.md` y usa el flujo `/spec` para ayudarme a redactar `specs/02-core-capture.md` (Extractor Universal de Identidad: MRZ TD1/TD3 con dígitos de control + PDF417 + QR). Hazme las preguntas aclaratorias necesarias antes de generar el borrador en estado `Draft`."*
