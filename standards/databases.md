# Estándar de Stack — Bases de Datos (SQL Server, PostgreSQL y SQLite)

> **Propósito:** Mantener consistencia entre los esquemas relacionales de todos los módulos del core, independientemente del motor usado en el proyecto.

---

## 1. Convenciones de Nomenclatura

- **Tablas:** `snake_case`, en plural o con prefijo de módulo claro (ej. `auth_usuarios`, `auth_refresh_tokens`, `auth_roles`, `auth_audit_logs`, `outbox_events`).
- **Columnas:** `snake_case` explícito (evitar abreviaturas crípticas).
- **Claves primarias:** `id` de tipo **`UUID` (preferiblemente UUIDv7 — RFC 9562, ordenable por tiempo)** en todo el core para garantizar generación offline sin colisiones y buen rendimiento en índices B-Tree. *(Solo en proyectos legados estrictamente centralizados sin modo offline se admite mantener `BIGINT` por compatibilidad hacia atrás).*
- **Claves foráneas:** `fk_<tabla>_<tabla_referenciada>` (ej. `fk_auth_refresh_tokens_usuario`).
- **Índices:** `ix_<tabla>_<columna(s)>` (ej. `ix_auth_usuarios_username`) y `ux_<tabla>_<columna(s)>` para únicos.
- **Fechas:** Siempre almacenadas en **UTC** (`created_at_utc` / `fecha_creacion`, `updated_at_utc` / `fecha_modificacion`).

## 2. Equivalencia de Tipos Neutros por Motor

| Tipo Neutro (`specs/`) | PostgreSQL | SQL Server | SQLite (Offline) |
| :--- | :--- | :--- | :--- |
| `uuid` | `UUID` | `UNIQUEIDENTIFIER` | `TEXT` (36 chars) |
| `string` | `VARCHAR(n)` / `TEXT` | `NVARCHAR(n)` | `TEXT` |
| `int32` | `INTEGER` | `INT` | `INTEGER` |
| `int64` | `BIGINT` | `BIGINT` | `INTEGER` |
| `decimal` | `NUMERIC(18,4)` | `DECIMAL(18,4)` | `TEXT` o `INTEGER` (centavos) |
| `boolean` | `BOOLEAN` | `BIT` | `INTEGER` (`0`/`1`) |
| `timestamp_utc` | `TIMESTAMPTZ` | `DATETIME2` | `TEXT` (ISO-8601 UTC) |
| `json` | `JSONB` | `NVARCHAR(MAX)` | `TEXT` |
| `bytes` | `BYTEA` | `VARBINARY(MAX)` | `BLOB` |

## 3. Migraciones y Versionado

- Todo cambio de esquema se entrega mediante scripts versionados inmutables (`V1__descripcion.sql`, `V2__descripcion.sql`, compatibles con Flyway/Liquibase o ejecución ordenada manual).
- Nunca modificar una migración ya aplicada en producción; crear una nueva versión.
- En módulos reutilizables (como `authentication-backend`), mantener scripts equivalentes por motor en `scripts/sql/` (`*_postgresql.sql`, `*_sqlserver.sql`, `*_mysql.sql`).

## 4. Integridad y Auditoría

- Tablas de bitácora (`AuditLog`) y consentimientos (`UserConsent`) son **solo inserción**: no deben tener borrado lógico ni `UPDATE` desde la aplicación.
- Toda tabla con consultas frecuentes por `user_id`, `token`, `device_id` o `status` debe incluir índice explícito.
