# SPEC 01 — Core Identity & Auth (`core-identity-auth`)

> **Status:** Draft
> **Depends on:** Ninguna
> **Date:** 2026-12-20
> **Objective:** Proveer un módulo agnóstico de autenticación con Access/Refresh Tokens, lista negra con TTL, control de intentos, roles y permisos (RBAC), turnos por dispositivo, bitácora de solo inserción y registro de consentimiento (Ley N.º 29733), operable tanto online como offline.

---

## 1. Objetivo

Definir el contrato lógico y las reglas de negocio del módulo de identidad y seguridad del core: inicio de sesión (`login`), renovación de sesión (`refresh`), cierre de sesión con lista negra (`logout`), consulta del usuario actual (`me`), control de acceso por roles/permisos (`RBAC`), turnos por dispositivo (`Shift`), bitácora de auditoría de solo inserción (`AuditLog`) y consentimiento versionado de datos personales (`UserConsent`, Ley N.º 29733).

---

## 2. Alcance y Fuera de alcance (`Out of Scope`)

### En alcance (`In`)

- **Autenticación con tokens:**
  - `login`: validar `username` (o `email`) y contraseña (o PIN en modo offline) y devolver `access_token` + `refresh_token`.
  - `refresh`: emitir un nuevo `access_token` a partir de un `refresh_token` vigente.
  - `logout`: revocar el `access_token` en una lista negra con TTL (tiempo restante de vida) y eliminar los `refresh_token` del usuario.
  - `me`: obtener el perfil básico, roles y permisos del usuario autenticado.
- **Protección contra fuerza bruta:**
  - Límite de intentos por IP (`RateLimiter`) en `login`.
- **Roles y permisos (RBAC simple):**
  - Asignar roles a usuarios (con `scope_id` opcional para sedes o unidades) y verificar permisos con formato `recurso:acción` (ej. `users:read`, `shift:force_close`).
- **Turnos por dispositivo (`Shift`):**
  - Abrir y cerrar un turno asociado a un usuario y un dispositivo, con regla de un solo turno abierto por dispositivo.
- **Bitácora de auditoría (`AuditLog`):**
  - Registro de solo inserción (*append-only*) con quién ejecutó la acción, desde qué dispositivo/IP y el estado antes/después (`data_before` / `data_after`), ocultando contraseñas y tokens.
- **Consentimiento de datos personales (Ley N.º 29733):**
  - Registro histórico de aceptación o revocación por finalidad y versión de política (`UserConsent`).
- **Operación offline:**
  - Validación de login contra la copia local del usuario (contraseña o PIN) y evaluación de roles locales cuando no hay internet.

### Fuera de alcance (`Out of Scope`)

- Pantallas de login, formularios o componentes de interfaz de usuario.
- Lógica o roles propios de un rubro específico.
- Autenticación de dos factores (MFA/TOTP/SMS) y biometría nativa.
- Recuperación de contraseña por correo/SMS y gestión administrativa completa (ABM) de usuarios.
- Scripts DDL específicos de cada motor de base de datos (pertenecen a `04-core-database` o al proyecto consumidor).
- Transporte de sincronización entre nodos o hacia la nube (pertenece a `03-core-offline-sync`).
- Criptografía avanzada de auditoría (*hash chain*, firmas de reloj monotónico o pseudonimización ARCO automática); si un proyecto la requiere, se agrega en una spec futura.

---

## 3. Modelo de Datos Canónico y Puertos

> **Convenciones:** Se usan únicamente tipos neutros (`string`, `uuid`, `int32`, `int64`, `boolean`, `timestamp_utc`, `enum`, `json`, `list<T>`). Los campos con `?` son opcionales/nulables.

### 3.1 Enumeraciones

```text
enum ShiftStatus    = OPEN | CLOSED | FORCE_CLOSED
enum AuthErrorCode  = INVALID_CREDENTIALS | USER_INACTIVE | RATE_LIMIT_EXCEEDED |
                      TOKEN_INVALID | TOKEN_EXPIRED | TOKEN_BLACKLISTED |
                      REFRESH_TOKEN_NOT_FOUND | REFRESH_TOKEN_EXPIRED |
                      UNAUTHORIZED | FORBIDDEN |
                      SHIFT_ALREADY_OPEN | SHIFT_NOT_FOUND
```

### 3.2 Entidades Canónicas

```text
entity User {
  id:               uuid
  username:         string          // Único
  password_hash:    string          // Hash seguro, nunca texto plano
  pin_hash:         string?         // Opcional, para desbloqueo rápido en dispositivos offline
  email:            string?         // Único si está presente
  full_name:        string?
  is_active:        boolean
  created_at_utc:   timestamp_utc
  updated_at_utc:   timestamp_utc?
}

entity RefreshToken {
  id:               uuid
  user_id:          uuid
  token:            string          // Único (ej. UUID aleatorio)
  expires_at_utc:   timestamp_utc
  created_at_utc:   timestamp_utc
}

entity Role {
  id:               uuid
  code:             string          // Único (ej. "admin", "operator", "supervisor")
  permissions:      list<string>    // Formato "recurso:acción" (ej. "shift:open", "shift:force_close")
}

entity UserRole {
  id:               uuid
  user_id:          uuid
  role_id:          uuid
  scope_id:         uuid?           // Nulo = aplica a todo el sistema; valor = sede/unidad específica
}

entity Shift {
  id:                 uuid
  user_id:            uuid
  device_id:          string
  scope_id:           uuid?
  status:             ShiftStatus
  opened_at_utc:      timestamp_utc
  closed_at_utc:      timestamp_utc?
  closed_by_user_id:  uuid?         // Distinto a user_id solo cuando status = FORCE_CLOSED
  close_reason:       string?
}

entity AuditLog {
  id:               uuid
  user_id:          uuid?           // Nulo si es una acción del sistema
  username:         string?
  device_id:        string?
  ip_address:       string?
  action:           string          // Ej. "auth:login", "auth:logout", "shift:open", "consent:save"
  resource_type:    string          // Ej. "User", "Shift", "UserConsent"
  resource_id:      string?
  data_before:      json?           // Estado previo sin contraseñas ni tokens
  data_after:       json?           // Estado nuevo sin contraseñas ni tokens
  created_at_utc:   timestamp_utc
}

entity UserConsent {
  id:               uuid
  user_id:          uuid
  purpose:          string          // Ej. "DATA_PROCESSING", "IDENTITY_CAPTURE"
  policy_version:   string          // Ej. "v1.0"
  accepted:         boolean         // true = otorgado, false = revocado
  ip_address:       string?
  device_id:        string?
  created_at_utc:   timestamp_utc
}
```

### 3.3 Contratos de Respuesta (DTOs Canónicos)

```text
dto LoginResult {
  access_token:     string
  refresh_token:    string
  token_type:       string          // "Bearer"
  user_id:          uuid
  username:         string
  email:            string?
  roles:            list<string>
}

dto RefreshResult {
  access_token:     string
  refresh_token:    string
  token_type:       string          // "Bearer"
}

dto UserSummary {
  user_id:          uuid
  username:         string
  email:            string?
  full_name:        string?
  is_active:        boolean
  roles:            list<string>
  permissions:      list<string>
}
```

### 3.4 Puertos (Interfaces desacopladas)

```text
port PasswordHasher {
  hash(plain_text: string):                                 string
  matches(plain_text: string, hashed: string):              boolean
}

port TokenProvider {
  generate_access_token(user_id: uuid, username: string, roles: list<string>): string
  validate_access_token(token: string):                     Result<TokenClaims, AuthErrorCode>
  remaining_ttl_ms(token: string):                          int64
}

port TokenBlacklist {
  add(token: string, ttl_ms: int64):                        void
  is_blacklisted(token: string):                            boolean
}

port RateLimiter {
  allow_request(key: string):                               boolean  // key = IP o identificador
}

port UserRepository {
  find_by_username_or_email(identifier: string):            User?
  find_by_id(user_id: uuid):                                User?
}

port RefreshTokenRepository {
  find_by_token(token: string):                             RefreshToken?
  save(refresh_token: RefreshToken):                        void
  delete(refresh_token: RefreshToken):                      void
  delete_by_user_id(user_id: uuid):                         int32
}

port RoleRepository {
  find_roles_by_user_id(user_id: uuid, scope_id: uuid?):    list<Role>
}

port ShiftRepository {
  find_open_by_device(device_id: string):                   Shift?
  find_by_id(shift_id: uuid):                               Shift?
  save(shift: Shift):                                       void
}

port AuditLogRepository {
  insert(entry: AuditLog):                                  void     // Solo inserción
}

port ConsentRepository {
  insert(consent: UserConsent):                             void     // Solo inserción
  find_latest(user_id: uuid, purpose: string):              UserConsent?
}
```

---

## 4. Reglas de Negocio, Algoritmos Deterministas y Notas de Plataforma

### 4.1 Flujo de Login (`login`)

Entrada: `(identifier, password, ip_address?, device_id?)`.
1. Consultar `RateLimiter.allow_request(ip_address)` (si aplica). Si devuelve `false`, rechazar con `RATE_LIMIT_EXCEEDED`.
2. Buscar usuario con `UserRepository.find_by_username_or_email(identifier)`. Si no existe, devolver `INVALID_CREDENTIALS`.
3. Verificar `user.is_active == true`. Si es `false`, devolver `USER_INACTIVE`.
4. Verificar `PasswordHasher.matches(password, user.password_hash)`. Si falla, registrar `AuditLog` (`action = "auth:login_failed"`) y devolver `INVALID_CREDENTIALS`.
5. Cargar roles del usuario con `RoleRepository.find_roles_by_user_id(user.id, null)`.
6. Generar `access_token` con `TokenProvider.generate_access_token(...)` y crear/reemplazar `RefreshToken` con `expires_at_utc = now_utc + refresh_expiration_ms`.
7. Registrar `AuditLog` (`action = "auth:login"`, sin incluir contraseña ni tokens) y devolver `LoginResult`.

### 4.2 Flujo de Renovación (`refresh`)

Entrada: `(refresh_token_string)`.
1. Buscar `RefreshToken` con `RefreshTokenRepository.find_by_token(refresh_token_string)`. Si no existe, devolver `REFRESH_TOKEN_NOT_FOUND`.
2. Si `refresh_token.expires_at_utc < now_utc`: eliminar el registro con `RefreshTokenRepository.delete(...)` y devolver `REFRESH_TOKEN_EXPIRED`.
3. Buscar el `User` asociado y verificar `user.is_active == true`.
4. Generar un nuevo `access_token` y devolver `RefreshResult`.

### 4.3 Flujo de Cierre de Sesión (`logout`)

Entrada: `(access_token, ip_address?, device_id?)`.
1. Validar formato del token y calcular su tiempo restante `ttl_ms = TokenProvider.remaining_ttl_ms(access_token)`.
2. Si `ttl_ms > 0`, agregarlo a `TokenBlacklist.add(access_token, ttl_ms)`.
3. Extraer `user_id` del token y ejecutar `RefreshTokenRepository.delete_by_user_id(user_id)` para impedir renovaciones posteriores.
4. Registrar `AuditLog` (`action = "auth:logout"`).

### 4.4 Validación de Peticiones y Usuario Actual (`me`)

1. Para cualquier operación protegida, verificar primero `TokenBlacklist.is_blacklisted(token)`. Si es `true`, rechazar con `TOKEN_BLACKLISTED` (HTTP 401).
2. Validar firma y expiración con `TokenProvider.validate_access_token(token)`. Si falla, devolver `TOKEN_INVALID` o `TOKEN_EXPIRED` (HTTP 401).
3. En `me`: cargar el `User` y sus `Role` actuales, y devolver `UserSummary` con la lista consolidada de roles y permisos.

### 4.5 Operación Offline

- Cuando el dispositivo no tiene conectividad con el servidor:
  - El login valida `password` (o `pin` contra `user.pin_hash`) usando el `UserRepository` local y `PasswordHasher`.
  - Los roles y permisos se leen del `RoleRepository` local.
  - Los registros de `Shift`, `AuditLog` y `UserConsent` se guardan localmente de inmediato para ser sincronizados posteriormente cuando exista conexión (vía `03-core-offline-sync`).

### 4.6 Reglas de Roles y Permisos (RBAC)

Entrada: `(user_id, required_permission, scope_id?)`.
1. Obtener roles asignados al usuario que apliquen al `scope_id` indicado (incluyendo asignaciones globales donde `UserRole.scope_id == null`).
2. Permitir el acceso si al menos un rol contiene `required_permission` exacto (ej. `"shift:open"`) o el comodín del mismo recurso (ej. `"shift:*"`).
3. Si no coincide, rechazar con `FORBIDDEN` (HTTP 403).

### 4.7 Reglas de Turnos por Dispositivo (`Shift`)

1. **Abrir turno (`open_shift`):**
   - Verificar que el usuario tenga permiso `shift:open`.
   - Consultar `ShiftRepository.find_open_by_device(device_id)`. Si ya existe un turno en estado `OPEN`, rechazar con `SHIFT_ALREADY_OPEN`.
   - Guardar nuevo `Shift` con `status = OPEN` y registrar `AuditLog` (`action = "shift:open"`).
2. **Cerrar turno propio (`close_shift`):**
   - Solo el `user_id` que abrió el turno puede cerrarlo normalmente.
   - Marcar `status = CLOSED`, `closed_at_utc = now_utc`, `closed_by_user_id = user_id` y registrar `AuditLog` (`action = "shift:close"`).
3. **Cierre forzado (`force_close_shift`):**
   - Permite a otro usuario cerrar un turno abierto en el dispositivo **solo** si posee el permiso `shift:force_close` e indica un `close_reason` no vacío.
   - Marcar `status = FORCE_CLOSED`, guardar `closed_by_user_id` y `close_reason`, y registrar `AuditLog` (`action = "shift:force_close"`) con `data_before` y `data_after`.

### 4.8 Reglas de Bitácora (`AuditLog`)

- `AuditLog` es **solo inserción**: no existen operaciones de actualización ni eliminación desde el módulo.
- Antes de guardar `data_before` y `data_after`, el servicio debe reemplazar automáticamente por `"[REDACTED]"` cualquier campo llamado `password`, `password_hash`, `pin`, `pin_hash`, `token`, `access_token`, `refresh_token` o `secret`.

### 4.9 Reglas de Consentimiento (Ley N.º 29733)

- Cada vez que un usuario acepta o revoca un consentimiento, se inserta un nuevo registro en `UserConsent` (nunca se sobrescribe el anterior).
- Para saber si un usuario tiene consentimiento vigente para una finalidad (`purpose`) y versión (`required_policy_version`):
  - Consultar `ConsentRepository.find_latest(user_id, purpose)`.
  - Es vigente solo si existe registro, `accepted == true` y `policy_version == required_policy_version`.
- Cada registro de consentimiento crea automáticamente un `AuditLog` (`action = "consent:save"`).

### 4.10 Notas de Plataforma (Referencia para implementación concreta)

- **Backend Java / Spring Boot (basado en `uecesar/authentication-backend`):**
  - `TokenProvider`: JWT firmado con HMAC512 (Auth0 Java JWT), claims `sub` (`username`), `userId` y `roles`.
  - `TokenBlacklist`: modo `AUTO` (Redis si existe `StringRedisTemplate`, si no memoria local con limpieza por TTL, o `NONE`).
  - `RateLimiter`: Bucket4j por IP en `POST /api/v1/auth/login`.
  - `PasswordHasher`: BCrypt.
  - Endpoints estándar: `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, `POST /api/v1/auth/logout`, `GET /api/v1/auth/me`.
  - Utilidades: `SecurityUtils` (`getCurrentUserId`, `getCurrentUsername`, `isAuthenticated`) y `AuditorAware<String>` para `@CreatedBy` / `@LastModifiedBy`.
- **Backend NestJS / .NET:** Mismo contrato de puertos y endpoints; blacklist en Redis o caché en memoria; hashing con BCrypt/Argon2.
- **Mobile (Kotlin / Swift / Flutter / React Native):** Persistir tokens en almacenamiento seguro del dispositivo (Keystore / Keychain) y guardar copia local de `User`, `Role`, `Shift`, `AuditLog` y `UserConsent` en SQLite para operar sin internet.

---

## 5. Plan de Implementación Ordenado

Cada paso ocupa entre 30 y 50 líneas y deja el módulo compilable y verificable:

1. **Modelos y errores base:** Crear `ShiftStatus`, `AuthErrorCode`, `User`, `RefreshToken`, `LoginResult`, `RefreshResult` y `UserSummary`.
2. **Modelos complementarios:** Crear `Role`, `UserRole`, `Shift`, `AuditLog` y `UserConsent`.
3. **Puertos del módulo:** Definir las interfaces `PasswordHasher`, `TokenProvider`, `TokenBlacklist`, `RateLimiter` y los repositorios (`UserRepository`, `RefreshTokenRepository`, `RoleRepository`, `ShiftRepository`, `AuditLogRepository`, `ConsentRepository`).
4. **Servicio de bitácora (`AuditService`):** Implementar inserción en `AuditLogRepository` con limpieza automática de campos sensibles (`password`, `token`, `pin`, `secret`).
5. **Servicio de Refresh Tokens (`RefreshTokenService`):** Implementar creación/reemplazo, búsqueda, validación de expiración (eliminando si expiró) y borrado por `user_id`.
6. **Servicio de autenticación (`AuthService`):** Implementar `login` (con `RateLimiter`), `refresh`, `logout` (con `TokenBlacklist` + borrado de refresh tokens) y `me`.
7. **Evaluador RBAC (`PermissionService`):** Implementar `has_permission(user_id, permission, scope_id?)` con soporte de `recurso:acción` y `recurso:*`.
8. **Servicio de turnos (`ShiftService`):** Implementar `open_shift` (uno abierto por `device_id`), `close_shift` y `force_close_shift` (validando `shift:force_close` + `close_reason`).
9. **Servicio de consentimiento (`ConsentService`):** Implementar `record_consent` y `has_valid_consent(user_id, purpose, required_policy_version)` con registro en `AuditService`.
10. **Adaptadores de plataforma:** Conectar los puertos a la infraestructura real (JWT, Blacklist Redis/Memoria, RateLimiter, BD y endpoints REST o almacenamiento offline).

---

## 6. Criterios de Aceptación Verificables y Decisiones

### 6.1 Criterios de Aceptación (Checklist Booleano)

- [ ] `login` con `username` o `email` y contraseña válidos devuelve `access_token`, `refresh_token` y roles, y crea un registro en `AuditLog`.
- [ ] `login` con contraseña incorrecta o usuario con `is_active = false` devuelve `INVALID_CREDENTIALS` o `USER_INACTIVE` sin emitir tokens.
- [ ] Al superar el límite de intentos por IP en `login`, el módulo devuelve `RATE_LIMIT_EXCEEDED`.
- [ ] `refresh` con un `refresh_token` válido y vigente devuelve un nuevo `access_token`.
- [ ] `refresh` con un `refresh_token` expirado elimina ese token de la base de datos y devuelve `REFRESH_TOKEN_EXPIRED`.
- [ ] `logout` agrega el `access_token` a `TokenBlacklist` por su TTL restante y elimina los `refresh_token` del usuario; reutilizar ese `access_token` falla con `TOKEN_BLACKLISTED`.
- [ ] `me` con un `access_token` válido devuelve `UserSummary` con `user_id`, `username`, `email`, `full_name`, `is_active`, `roles` y `permissions`.
- [ ] `PermissionService` permite acceso si el usuario tiene un rol con el permiso exacto o `recurso:*` (global o para el `scope_id` indicado) y devuelve `FORBIDDEN` en caso contrario.
- [ ] `open_shift` devuelve `SHIFT_ALREADY_OPEN` si ya existe un turno `OPEN` en el mismo `device_id`.
- [ ] `force_close_shift` solo cierra un turno de otro usuario si el solicitante tiene `shift:force_close` y provee `close_reason`, marcándolo como `FORCE_CLOSED` y registrando `AuditLog`.
- [ ] `AuditService` reemplaza por `"[REDACTED]"` cualquier campo `password`, `pin`, `token` o `secret` dentro de `data_before` y `data_after`.
- [ ] `ConsentService.has_valid_consent` devuelve `true` solo si el último registro del usuario para esa finalidad tiene `accepted = true` y coincide con `required_policy_version`; al revocar o cambiar versión devuelve `false` sin borrar el historial.

### 6.2 Decisiones Tomadas y Descartadas

- **Sí:** Tomar como base el diseño probado de `uecesar/authentication-backend` (`User`, `RefreshToken`, `TokenBlacklist` con TTL, `RateLimiter`, `login/refresh/logout/me`). *Razón:* Es simple, claro, probado en producción y fácil de replicar en cualquier stack.
- **Sí:** Agregar RBAC simple (`Role` + `UserRole` con `scope_id` opcional), `Shift`, `AuditLog` de solo inserción y `UserConsent`. *Razón:* Cubre todos los requisitos de `AGENTS.md` manteniendo un modelo fácil de entender y mantener.
- **No:** Encadenamiento criptográfico (*hash chain*) en `AuditLog` ni validación de reloj monotónico (*clock skew*). *Razón:* Complejidad innecesaria para la versión base del core; puede agregarse en una spec dedicada si un proyecto lo exige.
- **No:** MFA ni biometría en esta spec. *Razón:* Requieren flujos y hardware específicos que deben especificarse por separado.

### 6.3 Riesgos Identificados

| Riesgo | Mitigación |
| :--- | :--- |
| Si la aplicación usa `TokenBlacklist` en memoria con múltiples instancias de backend, un logout en una instancia no se refleja en otra. | En despliegues con más de una instancia, configurar `TokenBlacklist` respaldado por Redis (o almacenamiento compartido). |
| En modo offline, un usuario revocado en el servidor podría seguir entrando localmente hasta que el dispositivo sincronice. | Sincronizar el campo `is_active` y los roles al reconectar (vía `03-core-offline-sync`) y configurar expiraciones razonables en sesiones locales. |

### 6.4 Qué **NO** está en esta spec (Refuerzo)

- Pantallas o UI de autenticación.
- MFA, biometría nativa o recuperación de contraseñas por email/SMS.
- Hash chains criptográficos en auditoría ni validación de *clock skew*.
- DDL específico por motor de BD (`04-core-database`) ni transporte de sincronización (`03-core-offline-sync`).
