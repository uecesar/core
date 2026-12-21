# SPEC 04 — Core Database (`core-database`)

> **Status:** Draft
> **Depends on:** `01-core-identity-auth`, `03-core-offline-sync`
> **Date:** 2026-12-20
> **Objective:** Proveer el esquema lógico ANSI agnóstico al motor de base de datos, las tablas base del core (incluyendo `outbox_events`, `sync_cursors`, `sync_conflicts`, `schema_migrations` y entidades de solo inserción), la matriz de equivalencia de tipos, los puertos de repositorio/transacción y el importador determinista de archivos CSV/XLSX hacia tablas locales o staging.

---

## 1. Objetivo

Definir el esquema relacional lógico ANSI, las convenciones de nomenclatura e indexación, las reglas de migración versionada inmutable, los puertos de persistencia/transacción y el flujo determinista de importación tabular (`CSV`/`XLSX`) del `core`, de modo que el mismo modelo pueda implementarse indistintamente en SQLite (offline), PostgreSQL, SQL Server, MySQL u Oracle sin acoplar la lógica de negocio a un motor o ORM específico.

---

## 2. Alcance y Fuera de alcance (`Out of Scope`)

### En alcance (`In`)

- **Esquema lógico ANSI de tablas base del core:**
  - Sincronización (`03-core-offline-sync`): `outbox_events`, `sync_cursors`, `sync_conflicts`.
  - Identidad y auditoría (`01-core-identity-auth`): referencias lógicas e invariantes para `auth_users`, `auth_refresh_tokens`, `auth_mfa_challenges`, `auth_password_recovery_tokens`, `auth_roles`, `auth_user_roles`, `auth_shifts`, `auth_audit_logs` y `auth_user_consents`.
  - Control de versiones de esquema: `core_schema_migrations`.
  - Staging de importación tabular: `core_import_jobs`, `core_import_rows`.
- **Matriz de equivalencia de tipos neutros** para PostgreSQL, SQL Server, SQLite, MySQL y Oracle (alineada con `standards/databases.md`).
- **Reglas de integridad y auditoría:**
  - Claves primarias, claves foráneas, índices únicos y no únicos explícitos (`pk_`, `fk_`, `ix_`, `ux_`).
  - Garantía de *append-only* (solo inserción) para tablas de bitácora y consentimientos.
  - Ejecución atómica de escritura de negocio + inserción en `outbox_events` dentro de la misma transacción (`UnitOfWork`).
- **Importador determinista de CSV/XLSX:**
  - Detección de encabezados, mapeo por columnas (`ImportColumnMapping`), validación tipada fila por fila, manejo de duplicados (`SKIP` | `OVERWRITE` | `REJECT`), modo *dry-run* y reporte de errores por número de fila (`ImportError`).
- **Política de migraciones versionadas inmutables:**
  - Convención `V<version>__<descripcion>.sql`, registro de `checksum_sha256` y verificación de inmutabilidad.

### Fuera de alcance (`Out of Scope`)

- Scripts DDL ejecutables específicos de un único proveedor acoplados a extensiones propietarias (se generan en cada proyecto consumidor o en `scripts/sql/`).
- Entidades de negocio propias de un rubro específico.
- Consultas geoespaciales, índices espaciales (`PostGIS`, `R-Tree`) o búsqueda de texto completo `FTS5` (pertenecen a `07-core-geo`).
- Motor de exportación a `.xlsx`/`.csv`/`.pdf` (pertenece a `08-core-reports`).
- Replicación física de base de datos, *sharding*, particionamiento avanzado o respaldo en nube gestionada.
- Interfaces de usuario para mapeo visual de columnas o pantallas de carga de archivos.

---

## 3. Modelo de Datos Canónico y Puertos

> **Convenciones:** Se usan únicamente tipos neutros (`string`, `uuid`, `int32`, `int64`, `decimal`, `boolean`, `timestamp_utc`, `enum`, `json`, `bytes`, `list<T>`, `map<K,V>`). Los campos con `?` son opcionales/nulables. Todas las fechas se almacenan en **UTC**.

### 3.1 Enumeraciones

```text
enum DatabaseEngine      = SQLITE | POSTGRESQL | SQLSERVER | MYSQL | ORACLE
enum ColumnDataType      = STRING | INT32 | INT64 | DECIMAL | BOOLEAN | UUID | TIMESTAMP_UTC | JSON
enum ImportFormat        = CSV | XLSX
enum ImportDuplicateMode = SKIP | OVERWRITE | REJECT
enum ImportJobStatus     = PENDING | VALIDATING | COMPLETED | COMPLETED_WITH_ERRORS | FAILED
enum ImportRowStatus     = VALID | IMPORTED | SKIPPED | INVALID
enum DbErrorCode         = CONNECTION_FAILED |
                           UNIQUE_VIOLATION |
                           FOREIGN_KEY_VIOLATION |
                           NOT_FOUND |
                           TRANSACTION_CONFLICT |
                           MIGRATION_CHECKSUM_MISMATCH |
                           INVALID_IMPORT_FORMAT |
                           MISSING_REQUIRED_COLUMN |
                           INVALID_CELL_TYPE |
                           ROW_LIMIT_EXCEEDED |
                           STORAGE_ERROR
```

### 3.2 Tablas Lógicas ANSI del Core

#### `outbox_events` (contrato físico de `03-core-offline-sync`)

| Columna | Tipo Neutro | Nulable | Restricción / Índice |
| :--- | :--- | :--- | :--- |
| `event_id` | `uuid` | No | `PK` |
| `idempotency_key` | `string` | No | `UX` (`ux_outbox_events_idempotency_key`) |
| `entity_type` | `string` | No | `IX` compuesto con `entity_id` |
| `entity_id` | `string` | No | |
| `operation` | `string` | No | `INSERT \| UPDATE \| DELETE \| COMMAND` |
| `payload` | `json` | No | |
| `schema_version` | `int32` | No | Default `1` |
| `device_id` | `string` | No | `IX` compuesto con `sequence_number` |
| `sequence_number` | `int64` | No | `UX` (`ux_outbox_events_device_seq`) |
| `client_timestamp_utc` | `timestamp_utc` | No | |
| `host_time_offset_ms` | `int64` | No | Default `0` |
| `effective_timestamp_utc` | `timestamp_utc` | No | |
| `status` | `string` | No | `IX` (`ix_outbox_events_status_retry`) |
| `retry_count` | `int32` | No | Default `0` |
| `max_retries` | `int32` | No | |
| `next_retry_at_utc` | `timestamp_utc` | Sí | Parte de `ix_outbox_events_status_retry` |
| `last_error_code` | `string` | Sí | |
| `last_error_message` | `string` | Sí | |
| `synced_at_utc` | `timestamp_utc` | Sí | |
| `created_at_utc` | `timestamp_utc` | No | |
| `updated_at_utc` | `timestamp_utc` | No | |

#### `sync_cursors`

| Columna | Tipo Neutro | Nulable | Restricción / Índice |
| :--- | :--- | :--- | :--- |
| `transport` | `string` | No | `PK` compuesto (`transport`, `remote_node_id`) |
| `remote_node_id` | `string` | No | `PK` compuesto |
| `last_cursor` | `string` | Sí | |
| `host_time_offset_ms` | `int64` | No | Default `0` |
| `offset_measured_at_utc` | `timestamp_utc` | Sí | |
| `last_synced_at_utc` | `timestamp_utc` | Sí | |

#### `sync_conflicts`

| Columna | Tipo Neutro | Nulable | Restricción / Índice |
| :--- | :--- | :--- | :--- |
| `id` | `uuid` | No | `PK` |
| `event_id` | `uuid` | No | `FK` → `outbox_events.event_id`, `IX` |
| `entity_type` | `string` | No | `IX` compuesto con `entity_id` |
| `entity_id` | `string` | No | |
| `local_payload` | `json` | No | |
| `remote_payload` | `json` | No | |
| `local_effective_at_utc` | `timestamp_utc` | No | |
| `remote_effective_at_utc` | `timestamp_utc` | No | |
| `resolution_applied` | `string` | Sí | |
| `resolved_at_utc` | `timestamp_utc` | Sí | |
| `created_at_utc` | `timestamp_utc` | No | |

#### `core_schema_migrations`

| Columna | Tipo Neutro | Nulable | Restricción / Índice |
| :--- | :--- | :--- | :--- |
| `version` | `string` | No | `PK` (ej. `"1"`, `"2.1"`) |
| `description` | `string` | No | |
| `script_name` | `string` | No | `UX` (`V1__init.sql`) |
| `checksum_sha256` | `string` | No | Hash de contenido para detectar alteraciones |
| `applied_at_utc` | `timestamp_utc` | No | |
| `execution_time_ms` | `int64` | No | |

#### `core_import_jobs` y `core_import_rows` (staging del importador)

```text
table core_import_jobs {
  id:                 uuid           // PK
  target_table:       string         // Nombre lógico de tabla destino
  format:             ImportFormat   // CSV | XLSX
  source_file_name:   string
  source_sha256:      string         // Para detectar re-importación accidental
  duplicate_mode:     ImportDuplicateMode
  dry_run:            boolean
  status:             ImportJobStatus
  total_rows:         int32
  valid_rows:         int32
  imported_rows:      int32
  skipped_rows:       int32
  invalid_rows:       int32
  created_by:         uuid?
  created_at_utc:     timestamp_utc
  completed_at_utc:   timestamp_utc?
}

table core_import_rows {
  id:                 uuid           // PK
  job_id:             uuid           // FK -> core_import_jobs.id, IX compuesto con row_number
  row_number:         int32          // Base 1 (excluye encabezado)
  status:             ImportRowStatus
  raw_data:           json           // Mapa columna -> valor textual original
  normalized_data:    json?          // Mapa columna -> valor ya tipado y normalizado
  error_code:         DbErrorCode?
  error_message:      string?
}
```

### 3.3 DTOs de Migración e Importación Tabular

```text
dto MigrationScript {
  version:            string          // Ej. "1", "2.1"
  description:        string
  script_name:        string          // Ej. "V1__init.sql"
  sql_content:        string
  checksum_sha256:    string
}

dto UpsertSummary {
  imported_rows:      int32
  skipped_rows:       int32
  rejected_rows:      int32
}

dto ImportColumnMapping {
  source_header:      string          // Nombre del encabezado en CSV/XLSX (sin sensibilidad a mayúsculas)
  target_column:      string          // Nombre snake_case de columna destino
  data_type:          ColumnDataType
  required:           boolean
  trim_whitespace:    boolean         // Por defecto: true
  default_value:      string?         // Valor usado si la celda está vacía y required = false
}

dto ImportConfig {
  format:             ImportFormat
  target_table:       string
  sheet_name:         string?         // Solo XLSX; si es nulo usa la primera hoja
  csv_delimiter:      string          // Por defecto: "," (soporta ";" y "\t")
  encoding:           string          // Por defecto: "UTF-8"
  duplicate_mode:     ImportDuplicateMode
  unique_key_columns: list<string>    // Columnas usadas para detectar duplicados
  max_rows:           int32           // Por defecto: 50000
  batch_size:         int32           // Por defecto: 500
  dry_run:            boolean         // Por defecto: false
  mappings:           list<ImportColumnMapping>
}

dto ImportError {
  row_number:         int32
  column_name:        string?
  error_code:         DbErrorCode
  message:            string
}

dto ImportResult {
  job_id:             uuid
  status:             ImportJobStatus
  total_rows:         int32
  valid_rows:         int32
  imported_rows:      int32
  skipped_rows:       int32
  invalid_rows:       int32
  errors:             list<ImportError>
}
```

### 3.4 Puertos (Interfaces desacopladas)

```text
port UnitOfWork {
  // Ejecuta una operación atómica; si retorna Err o lanza excepción, revierte todo.
  execute_in_transaction<T>(action: () -> Result<T, DbErrorCode>): Result<T, DbErrorCode>
}

port SchemaMigrationRunner {
  current_version():                                                string?
  applied_migrations():                                             list<string>
  verify_checksums(scripts: list<MigrationScript>):                 Result<void, DbErrorCode>
  apply_pending(scripts: list<MigrationScript>):                    Result<int32, DbErrorCode>
}

port TabularFileReader {
  // Lee filas crudas como mapas (header -> string?) en streaming para bajo consumo de memoria.
  read_rows(source: bytes, config: ImportConfig,
            on_row: (row_number: int32, cells: map<string, string?>) -> void):
      Result<int32, DbErrorCode>
}

port ImportRepository {
  save_job(job: core_import_jobs):                                  void
  save_rows_batch(rows: list<core_import_rows>):                    void
  upsert_target_batch(target_table: string,
                      rows: list<map<string, json?>>,
                      unique_key_columns: list<string>,
                      duplicate_mode: ImportDuplicateMode):
      Result<UpsertSummary, DbErrorCode>
}

port Clock {
  now_utc():                                                        timestamp_utc
}

port IdGenerator {
  new_uuid():                                                       uuid
}
```

---

## 4. Reglas de Negocio, Algoritmos Deterministas y Notas de Plataforma

### 4.1 Equivalencia de Tipos Neutros por Motor

| Tipo Neutro | PostgreSQL | SQL Server | SQLite (Offline) | MySQL 8+ | Oracle (19c / 23ai) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `uuid` | `UUID` | `UNIQUEIDENTIFIER` | `TEXT` (36 chars) | `CHAR(36)` | `RAW(16)` / `VARCHAR2(36)` |
| `string` | `VARCHAR(n)` / `TEXT` | `NVARCHAR(n)` | `TEXT` | `VARCHAR(n)` / `TEXT` | `VARCHAR2(n)` / `CLOB` |
| `int32` | `INTEGER` | `INT` | `INTEGER` | `INT` | `NUMBER(10)` |
| `int64` | `BIGINT` | `BIGINT` | `INTEGER` | `BIGINT` | `NUMBER(19)` |
| `decimal` | `NUMERIC(18,4)` | `DECIMAL(18,4)` | `TEXT` o `INTEGER` (centavos) | `DECIMAL(18,4)` | `NUMBER(18,4)` |
| `boolean` | `BOOLEAN` | `BIT` | `INTEGER` (`0`/`1`) | `TINYINT(1)` | `NUMBER(1)` / `BOOLEAN` (23ai) |
| `timestamp_utc` | `TIMESTAMPTZ` | `DATETIME2` | `TEXT` (ISO-8601 UTC) | `DATETIME(6)` | `TIMESTAMP WITH TIME ZONE` |
| `json` | `JSONB` | `NVARCHAR(MAX)` | `TEXT` | `JSON` | `JSON` (21c+) / `CLOB` |
| `bytes` | `BYTEA` | `VARBINARY(MAX)` | `BLOB` | `LONGBLOB` | `BLOB` |

### 4.2 Regla de Escritura Atómica (Transactional Outbox)

1. Toda mutación local de negocio que deba sincronizarse **debe** ejecutarse dentro de `UnitOfWork.execute_in_transaction(...)`.
2. Dentro de esa misma transacción se escriben:
   - La mutación en la tabla de negocio.
   - El registro correspondiente en `outbox_events` (con `status = PENDING`).
3. Si cualquiera de las dos operaciones falla, la transacción completa se revierte (*rollback*), garantizando que nunca exista un cambio de negocio sin su evento en `outbox_events` ni un evento huérfano sin cambio persistido.

### 4.3 Regla de Tablas de Solo Inserción (`append-only`)

- Las tablas de bitácora (`auth_audit_logs`) y consentimientos (`auth_user_consents`) definidas en `01-core-identity-auth` **solo permiten `INSERT` y `SELECT`** desde la capa de aplicación.
- Prohibido ejecutar `UPDATE`, `DELETE` o borrado lógico sobre ellas.
- Toda consulta frecuente por `user_id`, `device_id`, `status`, `token` o `idempotency_key` debe contar con índice explícito.

### 4.4 Reglas de Migraciones Versionadas Inmutables

1. Nomenclatura estricta: `V<version>__<descripcion>.sql` (prefijo `V`, versión numérica o separada por `_`, **doble guion bajo `__`**, descripción y extensión `.sql`).
2. Antes de aplicar migraciones pendientes, `verify_checksums` calcula `SHA-256` de cada script ya registrado en `core_schema_migrations`.
3. Si el `checksum_sha256` no coincide con el almacenado, abortar inmediatamente con `MIGRATION_CHECKSUM_MISMATCH` (nunca reescribir ni re-ejecutar un script ya aplicado).
4. Cada migración pendiente se ejecuta en orden ascendente de versión y se registra con su `execution_time_ms`.

### 4.5 Algoritmo Determinista de Importación Tabular (`CSV` / `XLSX`)

1. **Validación inicial:**
   - Verificar que `mappings` no esté vacío y que no haya `target_column` duplicados.
   - Leer encabezados mediante `TabularFileReader` (ignorando BOM UTF-8 y espacios externos, comparación sin sensibilidad a mayúsculas).
   - Si falta algún `source_header` de un mapeo con `required = true`, abortar con `MISSING_REQUIRED_COLUMN`.
2. **Validación y normalización fila por fila:**
   - Si el total de filas supera `config.max_rows`, abortar con `ROW_LIMIT_EXCEEDED`.
   - Para cada columna mapeada:
     - Aplicar `trim_whitespace` si está activo.
     - Si el valor está vacío/nulo: usar `default_value` si existe; si `required = true`, marcar fila como `INVALID` con `MISSING_REQUIRED_COLUMN`.
     - Convertir según `data_type` (`INT32`, `INT64`, `DECIMAL` aceptando `.` decimal invariante, `BOOLEAN` aceptando `true/false/1/0/si/no`, `UUID`, `TIMESTAMP_UTC` en ISO-8601, `JSON` válido). Si falla la conversión, marcar fila como `INVALID` con `INVALID_CELL_TYPE`.
3. **Resolución de duplicados (`unique_key_columns`):**
   - `SKIP`: conservar el registro existente y contabilizar la fila como `SKIPPED`.
   - `OVERWRITE`: actualizar el registro existente con los valores normalizados.
   - `REJECT`: marcar la fila como `INVALID` con `UNIQUE_VIOLATION` sin modificar el registro existente.
4. **Modo `dry_run` y carga por lotes:**
   - Si `config.dry_run == true`, registrar métricas y errores en `core_import_jobs` / `core_import_rows` sin escribir en `target_table`.
   - Si `config.dry_run == false`, aplicar `upsert_target_batch` en bloques de `config.batch_size` dentro de `UnitOfWork`.
5. **Estado final:**
   - `invalid_rows == 0` → `COMPLETED`.
   - `invalid_rows > 0` y (`valid_rows > 0` si `dry_run == true`, o `imported_rows > 0` o `skipped_rows > 0` si `dry_run == false`) → `COMPLETED_WITH_ERRORS`.
   - En cualquier otro caso (`invalid_rows > 0` sin filas válidas/procesadas) → `FAILED`.

### 4.6 Notas de Plataforma (Revisadas con Context7 MCP)

> **Nota:** Las siguientes decisiones técnicas fueron verificadas contra la documentación oficial vigente mediante Context7 MCP (`sqlite.org/docs`, `developer.android.com/training/data-storage/room` y `flywaydb.org`).

- **SQLite (Offline en Android / iOS / Desktop):**
  - Ejecutar **`PRAGMA foreign_keys = ON;`** al abrir **cada** conexión: SQLite mantiene desactivadas las claves foráneas por defecto y no persiste ese ajuste entre conexiones.
  - Activar **`PRAGMA journal_mode = WAL;`** (sí es persistente entre reaperturas) para permitir lecturas concurrentes mientras el proceso de sincronización escribe en `outbox_events`.
  - **`PRAGMA synchronous` en WAL:**
    - `NORMAL` (recomendado por defecto en WAL): seguro ante corrupción y durable frente a cierres inesperados de la aplicación, con mejor rendimiento móvil.
    - `FULL`: añade un `fsync` al archivo WAL por cada *commit*; usar únicamente cuando se exija durabilidad estricta ante pérdida súbita de energía.
  - Preferir `NUMERIC`/texto decimal exacto o enteros en centavos (`int64`) para valores monetarios; nunca usar coma flotante (`REAL`).
- **AndroidX Room (Kotlin Nativo):**
  - En Room 3 (`androidx.room3`), declarar `room3 { schemaDirectory("$projectDir/schemas") }` para exportar los esquemas JSON al compilar y versionarlos en Git.
  - `@AutoMigration` **requiere** `exportSchema = true` y los archivos JSON de ambas versiones; si coexiste una migración manual (`Migration(from, to)` con `override suspend fun migrate(connection: SQLiteConnection)` y `connection.executeSQL(...)`) para el mismo par de versiones, Room prioriza la manual.
  - En producción, nunca usar migraciones destructivas silenciosas sobre tablas con `outbox_events` pendientes.
- **PostgreSQL / SQL Server / MySQL con Flyway:**
  - Seguir estrictamente el patrón `V<version>__<descripcion>.sql` (con **doble guion bajo `__`**), `R__` para repetibles y `U<version>__` solo si se usan migraciones de reversión.
  - Activar **`validateMigrationNaming(true)`** en la configuración de Flyway para fallar rápido ante errores de nombre (como mayúsculas incorrectas o un solo guion bajo).
  - En PostgreSQL usar `JSONB` para `outbox_events.payload` y `TIMESTAMPTZ` para todas las marcas `*_utc`.
- **Flutter / React Native / Web:**
  - Encapsular SQLite/Drift o IndexedDB tras los puertos `UnitOfWork`, `SchemaMigrationRunner` e `ImportRepository`, manteniendo el validador CSV/XLSX como lógica pura verificable con tests unitarios.

---

## 5. Plan de Implementación Ordenado

> **Regla obligatoria por paso (`/context7-mcp`):** Para cada paso de implementación, se debe analizar con `/context7-mcp` (verificando documentación oficial vigente de las librerías, frameworks, SDKs o APIs involucradas) y aplicar sus mejoras sugeridas antes de pasar al siguiente paso.

Cada paso ocupa entre 30 y 50 líneas y deja el módulo compilable y verificable:

1. **Enumeraciones y DTOs base:** Crear `DatabaseEngine`, `ColumnDataType`, `ImportFormat`, `ImportDuplicateMode`, `ImportJobStatus`, `ImportRowStatus`, `DbErrorCode`, `ImportColumnMapping`, `ImportConfig`, `ImportError` e `ImportResult`.
2. **Puertos del módulo:** Definir `UnitOfWork`, `SchemaMigrationRunner`, `TabularFileReader`, `ImportRepository`, `Clock` e `IdGenerator`.
3. **Validador de nombres y checksums de migraciones:** Implementar verificación de patrón `V<version>__<descripcion>.sql` y comparación de `checksum_sha256` contra `core_schema_migrations`.
4. **Conversor y validador de celdas:** Implementar parseo determinista de `STRING`, `INT32`, `INT64`, `DECIMAL`, `BOOLEAN`, `UUID`, `TIMESTAMP_UTC` y `JSON` con reporte `INVALID_CELL_TYPE`.
5. **Servicio `TabularImportService`:** Orquestar lectura en streaming, validación de encabezados, `max_rows`, normalización fila por fila, modo `dry_run` y carga en bloques de `batch_size` dentro de `UnitOfWork`.
6. **Contratos de tablas ANSI de referencia:** Documentar los DDL base equivalentes (`outbox_events`, `sync_cursors`, `sync_conflicts`, `core_schema_migrations`, `core_import_jobs`, `core_import_rows`) respetando convenciones `pk_`, `fk_`, `ix_`, `ux_`.
7. **Implementaciones en memoria (tests):** Crear `InMemoryUnitOfWork`, `InMemoryTabularFileReader` e `InMemoryImportRepository` para probar validaciones, `dry_run` y políticas de duplicados sin BD real.
8. **Adaptador SQLite / Room:** Implementar apertura de conexión con `PRAGMA foreign_keys = ON`, `PRAGMA journal_mode = WAL`, `synchronous = NORMAL` y exportación de esquemas JSON.
9. **Adaptador PostgreSQL / SQL Server / MySQL:** Implementar `SchemaMigrationRunner` con validación de nomenclatura y `UnitOfWork` transaccional para servidor.
10. **Adaptador `TabularFileReader` (CSV/XLSX):** Implementar lectura en streaming de archivos UTF-8 (delimitadores `,`, `;`, `\t`) y hojas `.xlsx` sin cargar todo el archivo en memoria.

---

## 6. Criterios de Aceptación Verificables y Decisiones

### 6.1 Criterios de Aceptación (Checklist Booleano)

- [ ] Todas las tablas base del core (`outbox_events`, `sync_cursors`, `sync_conflicts`, `core_schema_migrations`, `core_import_jobs`, `core_import_rows`) están definidas con tipos neutros, nulabilidad explícita e índices nombrados (`ix_`, `ux_`, `fk_`).
- [ ] `outbox_events` incluye restricción única sobre `idempotency_key` y sobre `(device_id, sequence_number)`, además del índice compuesto `(status, next_retry_at_utc)`.
- [ ] `UnitOfWork` revierte conjuntamente la mutación de negocio y el registro de `outbox_events` si cualquiera falla dentro de la transacción.
- [ ] `SchemaMigrationRunner` aborta con `MIGRATION_CHECKSUM_MISMATCH` si el `SHA-256` de un script ya aplicado cambia respecto a `core_schema_migrations`.
- [ ] `TabularImportService` rechaza archivos sin columnas obligatorias (`MISSING_REQUIRED_COLUMN`) o que excedan `max_rows` (`ROW_LIMIT_EXCEEDED`).
- [ ] El importador valida cada celda según `ColumnDataType` y registra los errores por `row_number` sin abortar el resto de filas válidas.
- [ ] Los modos de duplicado `SKIP`, `OVERWRITE` y `REJECT` producen exactamente los conteos `skipped_rows`, `imported_rows` e `invalid_rows` esperados.
- [ ] Con `dry_run = true`, el importador genera `ImportResult` y errores en staging sin escribir en `target_table`.
- [ ] Las tablas `auth_audit_logs` y `auth_user_consents` están marcadas como `append-only` (sin `UPDATE` ni `DELETE` desde la aplicación).
- [ ] No existe ninguna referencia a términos de un rubro específico ni a ORMs/frameworks concretos dentro de las secciones 1–3 y 4.1–4.5.

### 6.2 Decisiones Tomadas y Descartadas

- **Sí:** Usar `UUID` como clave primaria distribuida en `outbox_events` y `core_import_jobs` + secuencia `(device_id, sequence_number)` única. *Razón:* Permite generar IDs sin conexión en múltiples nodos sin colisiones.
- **Sí:** Exigir `PRAGMA foreign_keys = ON` en cada conexión SQLite y `journal_mode = WAL` con `synchronous = NORMAL`. *Razón:* Verificado en `sqlite.org` via Context7 MCP: `foreign_keys` viene apagado por defecto y `WAL + NORMAL` evita corrupción manteniendo buen rendimiento móvil.
- **Sí:** Activar `exportSchema = true` en Room 3 y `validateMigrationNaming(true)` en Flyway. *Razón:* Verificado via Context7 MCP: protege las migraciones automáticas y evita scripts mal nombrados en despliegue.
- **Sí:** Procesar importaciones CSV/XLSX en streaming por lotes (`batch_size = 500`) con modo `dry_run`. *Razón:* Evita picos de memoria en móvil y permite validar cargas masivas antes de persistirlas.
- **No:** Usar `REAL`/`FLOAT` para columnas monetarias o decimales exactos. *Razón:* Introduce errores binarios de redondeo incompatibles con registros contables.
- **No:** Permitir migraciones destructivas en dispositivos offline con eventos pendientes en `outbox_events`. *Razón:* Pérdida irreversible de datos aún no sincronizados.

### 6.3 Riesgos Identificados

| Riesgo | Mitigación |
| :--- | :--- |
| Claves foráneas ignoradas silenciosamente en SQLite. | Ejecutar `PRAGMA foreign_keys = ON;` en cada apertura de conexión. |
| Pérdida de datos por corte abrupto de energía en modo WAL `NORMAL`. | Documentar `synchronous = FULL` como opción para despliegues críticos de energía inestable. |
| Alteración accidental de un script de migración ya ejecutado en producción. | Validar `checksum_sha256` contra `core_schema_migrations` y activar `validateMigrationNaming(true)` en Flyway. |
| Sobrecarga de memoria al importar archivos `.xlsx` grandes en móvil. | Usar `TabularFileReader` en streaming, límite `max_rows` (50 000) y lotes de `batch_size = 500`. |
| Inconsistencia entre estado de negocio y `outbox_events`. | Exigir `UnitOfWork.execute_in_transaction` para ambas escrituras. |

### 6.4 Qué **NO** está en esta spec (Refuerzo)

- Primitivas espaciales, índices `R-Tree` o `FTS5` (`07-core-geo`).
- Motor de exportación a `.xlsx`, `.csv` o `.pdf` (`08-core-reports`).
- Transporte LAN/Cloud o máquina de estados de reintentos (`03-core-offline-sync`).
- Entidades de negocio propias de un rubro específico.
- Pantallas o asistentes visuales de importación.
