# ARCHITECTURE — Estándares de Arquitectura y Código (`core`)

> **Propósito:** Definir la arquitectura base, principios de ingeniería (Clean Code, SOLID), nomenclaturas y contratos transversales que **todo proyecto** debe seguir al implementar cualquiera de las especificaciones de `specs/NN-*.md`.

---

## 1. Arquitectura Base (Clean Architecture + Puertos y Adaptadores)

Todo módulo o aplicación construida a partir de `core` se organiza en capas con **regla de dependencia hacia adentro**: el dominio nunca depende de frameworks, librerías de red, base de datos ni interfaz de usuario.

```text
  [ Presentación / API / UI ]  --->  [ Aplicación / Servicios ]  --->  [ Dominio (Entidades + Puertos) ]
                                                                                ^
  [ Infraestructura / Data ]   -------------------------------------------------+
  (BD, HTTP, Redis, Keystore, Hardware — implementa los Puertos del Dominio)
```

### Responsabilidad de cada capa

| Capa | Qué contiene | Qué tiene PROHIBIDO |
| :--- | :--- | :--- |
| **Dominio (`domain`)** | Entidades, enumeraciones, errores de dominio y **puertos** (interfaces de repositorios y servicios externos). | Importar frameworks UI, clientes HTTP, ORMs, constantes de pantalla o strings de presentación. |
| **Aplicación (`service` / `application`)** | Casos de uso y reglas de negocio deterministas que coordinan entidades y puertos. | Acceder directamente a SQL, HTTP, Redis o widgets sin pasar por un puerto. |
| **Infraestructura (`data` / `infrastructure` / `repository`)** | Adaptadores concretos: JPA/SQLite, Dio/HTTP, Redis, Keystore, envío de email/SMS, sensores/hardware. | Contener reglas de negocio o decisiones de autorización. |
| **Presentación (`controller` / `presentation`)** | Endpoints REST (`Controller`), filtros/handlers HTTP o pantallas/widgets y controladores de estado. | Contener lógica de negocio, cálculos complejos o acceso directo a BD. |

---

## 2. Principios de Clean Code y SOLID (Obligatorios)

1. **Regla de Atomización y Métodos Concisos:**
   - **Métodos ≤ 30 líneas:** Si un método supera ~30 líneas o hace más de una cosa, se divide en helpers con nombres claros.
   - **Archivos modulares (~100–150 líneas en UI / widgets y servicios atomizados):** Evitar clases "dios" (*God classes*). Extraer helpers especializados cuando un archivo crece.
2. **SOLID aplicado de forma práctica:**
   - **S (Responsabilidad Única):** Un servicio, controlador o widget tiene una sola razón para cambiar.
   - **O (Abierto/Cerrado):** Nuevos proveedores (ej. Redis vs Memoria, SQL Server vs PostgreSQL, SMTP vs SMS) se agregan creando un nuevo adaptador, sin modificar el servicio.
   - **L (Sustitución de Liskov):** Cualquier implementación de un puerto (incluyendo mocks en memoria para tests) debe respetar exactamente el mismo contrato.
   - **I (Segregación de Interfaces):** Puertos pequeños y enfocados (`TokenBlacklist`, `RateLimiter`, `PasswordHasher`), nunca una sola interfaz gigante.
   - **D (Inversión de Dependencias):** Los servicios dependen de interfaces/puertos inyectados por constructor, nunca de implementaciones concretas instanciadas con `new`.
3. **Cero Datos Ficticios y Cero Código Muerto:**
   - Prohibido inventar datos *mock* en producción o mostrar información no respaldada por el modelo real.
   - No dejar código comentado, imports sin usar ni `TODO` sin ticket o decisión documentada.
4. **DRY con criterio:**
   - Extraer componentes y utilidades reutilizables cuando se repiten en 2 o más lugares, sin crear abstracciones prematuras.
5. **Documentación en Código Público:**
   - Todas las clases y métodos públicos de librerías o módulos del core llevan documentación en español (Javadoc, DartDoc, KDoc o XML Docs) explicando propósito, parámetros, retorno y errores posibles.

---

## 3. Contrato Estándar de API REST (`ApiResponse<T>`)

Todos los backends (Spring Boot, .NET, NestJS) deben envolver sus respuestas HTTP con el mismo formato JSON (omitiendo campos nulos):

```json
{
  "timestamp": "2026-12-20T17:00:00Z",
  "status": 200,
  "message": "Operación exitosa",
  "data": { }
}
```

### Reglas HTTP
- **Versionado en URL:** `/api/v1/<recurso>` en minúsculas y kebab-case (ej. `/api/v1/auth/login`, `/api/v1/auth/password-recovery/request`).
- **Códigos de estado consistentes:**
  - `200 OK` / `201 Created`: operación exitosa.
  - `400 Bad Request`: error de validación de entrada.
  - `401 Unauthorized`: sin token, token inválido, expirado o en lista negra.
  - `403 Forbidden`: autenticado pero sin permiso RBAC suficiente.
  - `404 Not Found`: recurso inexistente.
  - `409 Conflict`: conflicto de estado (ej. `SHIFT_ALREADY_OPEN`).
  - `429 Too Many Requests`: límite de intentos superado (`RATE_LIMIT_EXCEEDED`).
  - `500 Internal Server Error`: error no controlado (nunca exponer *stack traces* al cliente).

---

## 4. Convenciones Generales de Nomenclatura

| Elemento | Convención | Ejemplo |
| :--- | :--- | :--- |
| Identificadores primarios (IDs) | `UUID` único en todo el core (preferiblemente **UUIDv7** ordenable — RFC 9562) | `019485a2-7c3b-7e10-8a1b-4f9e2d1c3b5a` |
| Primitivas compartidas | Centralizadas en `00-core-common` (`Clock`, `IdGenerator`, `HashService`, `QrCodeGenerator`, `Result`, `ApiResponse`) | `core-common` |
| Tablas y columnas BD | `snake_case`, prefijo de módulo | `auth_usuarios`, `auth_refresh_tokens`, `created_at_utc` |
| Claves foráneas e índices | `fk_<tabla>_<ref>` / `ix_<tabla>_<col>` | `fk_auth_refresh_tokens_usuario`, `ix_auth_usuarios_username` |
| Permisos RBAC | `recurso:acción` en minúsculas | `users:read`, `shift:open`, `shift:force_close` |
| Acciones de auditoría | `módulo:acción` en minúsculas | `auth:login`, `auth:logout`, `shift:force_close` |
| Variables de entorno / secretos | `UPPER_SNAKE_CASE` (nunca en Git) | `JWT_SECRET`, `DB_PASSWORD`, `REDIS_PASSWORD` |
| DTOs de entrada / salida | Sufijo `Request` / `Response` (o `Result`) | `LoginRequest`, `LoginResponse`, `UserSummaryResponse` |
| Ramas de Git | `spec-NN-slug` / `feat/...` / `fix/...` | `spec-01-core-identity-auth` |
| Commits | Conventional Commits | `feat(auth): add mfa challenge verification` |
| Versiones de librerías core | Semantic Versioning (`MAJOR.MINOR.PATCH`) | `1.0.0`, `1.1.0` |

---

## 5. Seguridad, Secretos y Dependencias

- **Cero secretos en el repositorio:** claves JWT, contraseñas de BD y tokens de proveedores se inyectan mediante HashiCorp Vault, variables de entorno o almacenamiento seguro del dispositivo (Keystore / Keychain).
- **Redacción en logs y auditoría:** nunca imprimir en logs ni guardar en `AuditLog` contraseñas, PINs, códigos OTP o tokens en texto plano.
- **Dependencias LTS y Auditoría SCA:** usar únicamente versiones LTS y verificar ausencia de vulnerabilidades críticas/altas antes de liberar una versión.

---

## 6. Estándar de Pruebas

- **Pruebas unitarias obligatorias** para cada regla de negocio de la spec usando implementaciones en memoria de los puertos (rápidas y sin requerir BD ni red).
- **Pruebas de integración** para los adaptadores críticos (repositorios SQL, filtros de seguridad HTTP, almacenamiento offline).
- Todo criterio de aceptación en `specs/NN-*.md` debe corresponder a al menos una prueba automatizada o verificación reproducible.

---

## 7. Guías Concretas por Stack (`standards/`)

Al implementar una spec en un proyecto real, aplica este documento **junto con** la guía de su tecnología:

- [standards/spring-boot.md](./standards/spring-boot.md) — Java 21+ / Spring Boot 3.x–4.x (referencia: `authentication-backend`).
- [standards/flutter.md](./standards/flutter.md) — Flutter / Dart multiplataforma (referencia: `ue_tv`).
- [standards/kotlin-android.md](./standards/kotlin-android.md) — Kotlin / Android Nativo (offline-first).
- [standards/databases.md](./standards/databases.md) — SQL Server, PostgreSQL y SQLite.
- [standards/secondary-stacks.md](./standards/secondary-stacks.md) — Referencia rápida para React/Next.js y .NET (C#).
