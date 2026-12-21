# SPEC 01 — Core Identity & Auth (`core-identity-auth`)

> **Status:** Draft
> **Depends on:** Ninguna
> **Date:** 2026-12-20
> **Objective:** Proveer un módulo agnóstico de autenticación con Access/Refresh Tokens, lista negra con TTL, control de intentos, MFA opcional, biometría nativa local, recuperación de contraseña por email/SMS, roles y permisos (RBAC), turnos por dispositivo, bitácora de solo inserción y registro de consentimiento (Ley N.º 29733), operable online y offline.

---

## 1. Objetivo

Definir el contrato lógico y las reglas de negocio del módulo de identidad y seguridad del core: inicio de sesión (`login`), segundo factor opcional (`MFA`), desbloqueo biométrico local en móvil, recuperación de contraseña por email/SMS, renovación de sesión (`refresh`), cierre de sesión con lista negra (`logout`), consulta del usuario actual (`me`), control de acceso por roles/permisos (`RBAC`), turnos por dispositivo (`Shift`), bitácora de auditoría de solo inserción (`AuditLog`) y consentimiento versionado de datos personales (`UserConsent`, Ley N.º 29733).

---

## 2. Alcance y Fuera de alcance (`Out of Scope`)

### En alcance (`In`)

- **Autenticación con tokens:**
  - `login`: validar `username` (o `email`) y contraseña (o PIN en modo offline) y devolver `access_token` + `refresh_token` (o solicitar MFA si el usuario lo tiene activo).
  - `refresh`: emitir un nuevo `access_token` a partir de un `refresh_token` vigente.
  - `logout`: revocar el `access_token` en una lista negra con TTL (tiempo restante de vida) y eliminar los `refresh_token` del usuario.
  - `me`: obtener el perfil básico, roles y permisos del usuario autenticado.
- **MFA (Segundo factor opcional por usuario):**
  - Verificación con código OTP de 6 dígitos mediante app autenticadora (`TOTP`) o enviado por `EMAIL` / `SMS`.
- **Biometría nativa (desbloqueo local):**
  - Uso de huella/rostro del dispositivo para desbloquear el `refresh_token` o la sesión guardada localmente, sin enviar datos biométricos al servidor.
- **Recuperación de contraseña por email/SMS:**
  - Flujo de 2 pasos: solicitar código temporal con expiración (ej. 15 min) y confirmar código + nueva contraseña (cerrando sesiones previas).
- **Protección contra fuerza bruta:**
  - Límite de intentos por IP (`RateLimiter`) en `login` y en solicitud de recuperación de contraseña.
- **Roles y permisos (RBAC simple):**
  - Asignar roles a usuarios (con `scope_id` opcional para sedes o unidades) y verificar permisos con formato `recurso:acción` (ej. `users:read`, `shift:force_close`).
- **Turnos por dispositivo (`Shift`):**
  - Abrir y cerrar un turno asociado a un usuario y un dispositivo, con regla de un solo turno abierto por dispositivo.
- **Bitácora de auditoría (`AuditLog`):**
  - Registro de solo inserción (*append-only*) con quién ejecutó la acción, desde qué dispositivo/IP y el estado antes/después (`data_before` / `data_after`), ocultando contraseñas, códigos y tokens.
- **Consentimiento de datos personales (Ley N.º 29733):**
  - Registro histórico de aceptación o revocación por finalidad y versión de política (`UserConsent`).
- **Operación offline:**
  - Validación de login contra la copia local del usuario (contraseña, PIN o biometría local) y evaluación de roles locales cuando no hay internet.

### Fuera de alcance (`Out of Scope`)

- Pantallas de login, formularios, QR visuales o componentes de interfaz de usuario.
- Lógica o roles propios de un rubro específico.
- Proveedores concretos de envío de correo o SMS (se abstraen mediante el puerto `NotificationSender`).
- Autenticación biométrica verificada en servidor con llaves públicas (Passkeys / WebAuthn).
- Gestión administrativa completa (ABM) de usuarios.
- Scripts DDL específicos de cada motor de base de datos (pertenecen a `04-core-database` o al proyecto consumidor).
- Transporte de sincronización entre nodos o hacia la nube (pertenece a `03-core-offline-sync`).
- Criptografía avanzada de auditoría (*hash chain*, firmas de reloj monotónico o pseudonimización ARCO automática).

---

## 3. Modelo de Datos Canónico y Puertos

> **Convenciones:** Se usan únicamente tipos neutros (`string`, `uuid`, `int32`, `int64`, `boolean`, `timestamp_utc`, `enum`, `json`, `list<T>`). Los campos con `?` son opcionales/nulables.

### 3.1 Enumeraciones

```text
enum ShiftStatus      = OPEN | CLOSED | FORCE_CLOSED
enum MfaChannel       = TOTP | EMAIL | SMS
enum RecoveryChannel  = EMAIL | SMS
enum AuthErrorCode    = INVALID_CREDENTIALS | USER_INACTIVE | RATE_LIMIT_EXCEEDED |
                        TOKEN_INVALID | TOKEN_EXPIRED | TOKEN_BLACKLISTED |
                        REFRESH_TOKEN_NOT_FOUND | REFRESH_TOKEN_EXPIRED |
                        MFA_REQUIRED | MFA_INVALID_CODE | MFA_EXPIRED_CODE |
                        BIOMETRIC_NOT_AVAILABLE | BIOMETRIC_FAILED |
                        RECOVERY_CODE_INVALID | RECOVERY_CODE_EXPIRED |
                        UNAUTHORIZED | FORBIDDEN |
                        SHIFT_ALREADY_OPEN | SHIFT_NOT_FOUND
```

### 3.2 Entidades Canónicas

```text
entity User {
  id:                    uuid
  username:              string          // Único
  password_hash:         string          // Hash seguro, nunca texto plano
  pin_hash:              string?         // Opcional, para desbloqueo rápido en dispositivos offline
  email:                 string?         // Único si está presente
  phone:                 string?         // Opcional, para códigos OTP / recuperación por SMS
  full_name:             string?
  is_active:             boolean
  mfa_enabled:           boolean         // false por defecto
  mfa_channel:           MfaChannel?     // TOTP | EMAIL | SMS cuando mfa_enabled = true
  mfa_secret_encrypted:  string?         // Secreto TOTP cifrado (solo si mfa_channel = TOTP)
  created_at_utc:        timestamp_utc
  updated_at_utc:        timestamp_utc?
}

entity RefreshToken {
  id:               uuid
  user_id:          uuid
  token:            string          // Único (ej. UUID aleatorio)
  expires_at_utc:   timestamp_utc
  created_at_utc:   timestamp_utc
}

entity MfaChallenge {
  id:               uuid
  user_id:          uuid
  channel:          MfaChannel
  code_hash:        string?         // Hash del código de 6 dígitos (nulo si channel = TOTP)
  expires_at_utc:   timestamp_utc   // Por defecto: 5 minutos desde la creación
  attempts:         int32           // Máximo 5 intentos
  used:             boolean
  created_at_utc:   timestamp_utc
}

entity PasswordRecoveryToken {
  id:               uuid
  user_id:          uuid
  channel:          RecoveryChannel
  code_hash:        string          // Hash del código de 6 dígitos enviado por email/SMS
  expires_at_utc:   timestamp_utc   // Por defecto: 15 minutos desde la creación
  attempts:         int32           // Máximo 5 intentos
  used:             boolean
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
  action:           string          // Ej. "auth:login", "auth:mfa_verified", "auth:password_recovered"
  resource_type:    string          // Ej. "User", "Shift", "UserConsent"
  resource_id:      string?
  data_before:      json?           // Estado previo sin contraseñas, códigos ni tokens
  data_after:       json?           // Estado nuevo sin contraseñas, códigos ni tokens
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
  mfa_required:      boolean         // Si es true, los tokens van nulos hasta verificar MFA
  mfa_challenge_id:  uuid?
  mfa_channel:       MfaChannel?
  access_token:      string?
  refresh_token:     string?
  token_type:        string?         // "Bearer"
  user_id:           uuid
  username:          string
  email:             string?
  roles:             list<string>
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
  mfa_enabled:      boolean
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

port TotpVerifier {
  generate_secret():                                        string
  verify_code(secret: string, code: string):                boolean  // Código OTP de 6 dígitos
}

port NotificationSender {
  send_email(to: string, subject: string, body: string):    void
  send_sms(to: string, message: string):                    void
}

port LocalBiometricAuth {
  is_available():                                           boolean
  authenticate(reason: string):                             boolean
  save_protected_token(key: string, value: string):         void
  read_protected_token(key: string):                        string?
  delete_protected_token(key: string):                      void
}

port UserRepository {
  find_by_username_or_email(identifier: string):            User?
  find_by_id(user_id: uuid):                                User?
  save(user: User):                                         void
}

port RefreshTokenRepository {
  find_by_token(token: string):                             RefreshToken?
  save(refresh_token: RefreshToken):                        void
  delete(refresh_token: RefreshToken):                      void
  delete_by_user_id(user_id: uuid):                         int32
}

port MfaChallengeRepository {
  save(challenge: MfaChallenge):                            void
  find_by_id(challenge_id: uuid):                           MfaChallenge?
}

port PasswordRecoveryRepository {
  save(token: PasswordRecoveryToken):                       void
  find_latest_by_user(user_id: uuid):                       PasswordRecoveryToken?
  invalidate_by_user(user_id: uuid):                        void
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
5. **Si `user.mfa_enabled == true`:**
   - Crear un `MfaChallenge` con expiración de 5 minutos (`used = false`, `attempts = 0`).
   - Si `mfa_channel` es `EMAIL` o `SMS`: generar un código numérico aleatorio de 6 dígitos, guardar su hash en `code_hash` y enviarlo mediante `NotificationSender`.
   - Devolver `LoginResult` con `mfa_required = true`, `mfa_challenge_id` y `mfa_channel` (sin emitir `access_token` ni `refresh_token` todavía).
6. **Si `user.mfa_enabled == false`:**
   - Cargar roles con `RoleRepository.find_roles_by_user_id(user.id, null)`.
   - Generar `access_token` y crear/reemplazar `RefreshToken` (`expires_at_utc = now_utc + refresh_expiration_ms`).
   - Registrar `AuditLog` (`action = "auth:login"`) y devolver `LoginResult` con `mfa_required = false`.

### 4.2 Verificación y Activación de MFA (`verify_mfa`)

Entrada: `(challenge_id, code, ip_address?, device_id?)`.
1. Buscar `MfaChallenge` por `challenge_id`. Si no existe o `used == true`, devolver `MFA_INVALID_CODE`.
2. Si `challenge.expires_at_utc < now_utc` o `challenge.attempts >= 5`, devolver `MFA_EXPIRED_CODE`.
3. Validar el código de 6 dígitos:
   - Si `channel == TOTP`: usar `TotpVerifier.verify_code(user.mfa_secret_encrypted, code)`.
   - Si `channel == EMAIL | SMS`: usar `PasswordHasher.matches(code, challenge.code_hash)`.
4. Si el código es incorrecto: incrementar `challenge.attempts`, guardar y devolver `MFA_INVALID_CODE`.
5. Si es correcto: marcar `challenge.used = true`, emitir `access_token` + `refresh_token`, registrar `AuditLog` (`action = "auth:mfa_verified"`) y devolver `LoginResult`.
6. Para **activar MFA** en un usuario autenticado, primero debe validar un código de prueba antes de marcar `user.mfa_enabled = true`.

### 4.3 Biometría Nativa (Desbloqueo Local en Dispositivo)

1. **Activación:** Con sesión ya iniciada, verificar `LocalBiometricAuth.is_available()`. Si está disponible, pedir confirmación con `LocalBiometricAuth.authenticate(...)` y guardar el `refresh_token` (o marcador de sesión local) con `LocalBiometricAuth.save_protected_token(...)`.
2. **Desbloqueo:** Al volver a abrir la app, ejecutar `LocalBiometricAuth.authenticate(...)`.
   - Si falla o se cancela: devolver `BIOMETRIC_FAILED` (el usuario siempre puede caer al login normal con contraseña/PIN).
   - Si aprueba: leer el token protegido con `read_protected_token(...)` y ejecutar `refresh` (si hay internet) o reanudar la sesión local (si está offline).
3. **Al cerrar sesión (`logout`):** Eliminar siempre el token protegido con `LocalBiometricAuth.delete_protected_token(...)`.
4. **Regla de privacidad:** Ningún dato biométrico sale del dispositivo ni se almacena en el backend.

### 4.4 Recuperación de Contraseña por Email / SMS

1. **Paso 1 — Solicitar código (`request_password_recovery`):**
   - Entrada: `(identifier, channel, ip_address?)`.
   - Validar `RateLimiter.allow_request(ip_address)`. Si excede, devolver `RATE_LIMIT_EXCEEDED`.
   - Buscar usuario por `username` o `email`. Si existe y `is_active == true` (y tiene `email` o `phone` según `channel`):
     - Invalidar códigos previos con `PasswordRecoveryRepository.invalidate_by_user(user.id)`.
     - Generar código numérico de 6 dígitos con expiración de 15 minutos, guardar su `code_hash` en `PasswordRecoveryToken` y enviarlo con `NotificationSender`.
     - Registrar `AuditLog` (`action = "auth:password_recovery_requested"`).
   - Responder siempre de forma genérica (sin revelar si el usuario existe o no).
2. **Paso 2 — Confirmar y cambiar contraseña (`confirm_password_recovery`):**
   - Entrada: `(identifier, code, new_password, ip_address?)`.
   - Buscar usuario y su último `PasswordRecoveryToken`. Si no existe o `used == true`, devolver `RECOVERY_CODE_INVALID`.
   - Si `expires_at_utc < now_utc` o `attempts >= 5`, devolver `RECOVERY_CODE_EXPIRED`.
   - Verificar `PasswordHasher.matches(code, recovery_token.code_hash)`. Si falla, incrementar `attempts` y devolver `RECOVERY_CODE_INVALID`.
   - Si valida:
     - Actualizar `user.password_hash = PasswordHasher.hash(new_password)` y guardar `User`.
     - Marcar `recovery_token.used = true`.
     - Eliminar todos los `RefreshToken` del usuario (`delete_by_user_id`) para forzar cierre de sesiones previas.
     - Registrar `AuditLog` (`action = "auth:password_recovered"`).

### 4.5 Flujo de Renovación (`refresh`)

Entrada: `(refresh_token_string)`.
1. Buscar `RefreshToken` con `RefreshTokenRepository.find_by_token(refresh_token_string)`. Si no existe, devolver `REFRESH_TOKEN_NOT_FOUND`.
2. Si `refresh_token.expires_at_utc < now_utc`: eliminar el registro con `RefreshTokenRepository.delete(...)` y devolver `REFRESH_TOKEN_EXPIRED`.
3. Buscar el `User` asociado y verificar `user.is_active == true`.
4. Generar un nuevo `access_token` y devolver `RefreshResult`.

### 4.6 Flujo de Cierre de Sesión (`logout`)

Entrada: `(access_token, ip_address?, device_id?)`.
1. Validar formato del token y calcular su tiempo restante `ttl_ms = TokenProvider.remaining_ttl_ms(access_token)`.
2. Si `ttl_ms > 0`, agregarlo a `TokenBlacklist.add(access_token, ttl_ms)`.
3. Extraer `user_id` del token y ejecutar `RefreshTokenRepository.delete_by_user_id(user_id)`.
4. En clientes móviles con biometría activa, limpiar el token protegido local (`delete_protected_token`).
5. Registrar `AuditLog` (`action = "auth:logout"`).

### 4.7 Validación de Peticiones y Usuario Actual (`me`)

1. Verificar primero `TokenBlacklist.is_blacklisted(token)`. Si es `true`, rechazar con `TOKEN_BLACKLISTED` (HTTP 401).
2. Validar firma y expiración con `TokenProvider.validate_access_token(token)`. Si falla, devolver `TOKEN_INVALID` o `TOKEN_EXPIRED` (HTTP 401).
3. En `me`: cargar el `User` y sus `Role` actuales, y devolver `UserSummary`.

### 4.8 Operación Offline

- Cuando el dispositivo no tiene conectividad con el servidor:
  - El ingreso valida `password` o `pin` contra el `UserRepository` local, o desbloquea la sesión local mediante `LocalBiometricAuth`.
  - Los roles y permisos se leen del `RoleRepository` local.
  - Los registros de `Shift`, `AuditLog` y `UserConsent` se guardan localmente de inmediato para sincronizarse al recuperar conexión (vía `03-core-offline-sync`).

### 4.9 Reglas de Roles y Permisos (RBAC)

Entrada: `(user_id, required_permission, scope_id?)`.
1. Obtener roles asignados al usuario que apliquen al `scope_id` indicado (incluyendo asignaciones globales donde `UserRole.scope_id == null`).
2. Permitir el acceso si al menos un rol contiene `required_permission` exacto (ej. `"shift:open"`) o el comodín del mismo recurso (ej. `"shift:*"`).
3. Si no coincide, rechazar con `FORBIDDEN` (HTTP 403).

### 4.10 Reglas de Turnos por Dispositivo (`Shift`)

1. **Abrir turno (`open_shift`):** Verificar permiso `shift:open` y que no exista otro turno `OPEN` en el mismo `device_id` (si existe, devolver `SHIFT_ALREADY_OPEN`). Guardar `Shift` y registrar `AuditLog` (`action = "shift:open"`).
2. **Cerrar turno propio (`close_shift`):** Solo el `user_id` dueño del turno puede cerrarlo normalmente (`status = CLOSED`, `closed_by_user_id = user_id`).
3. **Cierre forzado (`force_close_shift`):** Solo un usuario con permiso `shift:force_close` y un `close_reason` no vacío puede cerrar el turno de otro usuario (`status = FORCE_CLOSED`), registrando `AuditLog` con `data_before` y `data_after`.

### 4.11 Reglas de Bitácora (`AuditLog`)

- `AuditLog` es **solo inserción**: no existen operaciones de actualización ni eliminación desde el módulo.
- Antes de guardar `data_before` y `data_after`, el servicio reemplaza automáticamente por `"[REDACTED]"` cualquier campo llamado `password`, `password_hash`, `new_password`, `pin`, `pin_hash`, `token`, `access_token`, `refresh_token`, `code`, `code_hash`, `mfa_secret_encrypted` o `secret`.

### 4.12 Reglas de Consentimiento (Ley N.º 29733)

- Cada aceptación o revocación inserta un nuevo registro en `UserConsent` (nunca se sobrescribe el anterior).
- Un consentimiento está vigente solo si `ConsentRepository.find_latest(user_id, purpose)` tiene `accepted == true` y `policy_version == required_policy_version`.
- Cada registro genera automáticamente un `AuditLog` (`action = "consent:save"`).

### 4.13 Notas de Plataforma (Referencia para implementación concreta)

- **Backend Java / Spring Boot (basado en `uecesar/authentication-backend`):**
  - `TokenProvider`: JWT HMAC512 (Auth0 Java JWT), claims `sub` (`username`), `userId` y `roles`.
  - `TokenBlacklist`: modo `AUTO` (Redis si existe `StringRedisTemplate`, si no memoria local con limpieza por TTL, o `NONE`).
  - `RateLimiter`: Bucket4j por IP en `login` y `password-recovery/request`.
  - `PasswordHasher`: BCrypt.
  - Endpoints estándar:
    - `POST /api/v1/auth/login`
    - `POST /api/v1/auth/mfa/verify`
    - `POST /api/v1/auth/refresh`
    - `POST /api/v1/auth/logout`
    - `GET /api/v1/auth/me`
    - `POST /api/v1/auth/password-recovery/request`
    - `POST /api/v1/auth/password-recovery/confirm`
  - Utilidades: `SecurityUtils` (`getCurrentUserId`, `getCurrentUsername`, `isAuthenticated`) y `AuditorAware<String>` para `@CreatedBy` / `@LastModifiedBy`.
- **Backend NestJS / .NET:** Mismo contrato de puertos y endpoints; `NotificationSender` conectado a SMTP/SendGrid (email) o Twilio/SNS (SMS).
- **Mobile (Kotlin / Swift / Flutter / React Native):** `LocalBiometricAuth` implementado con `BiometricPrompt` + Keystore en Android y `LocalAuthentication` + Keychain en iOS; copia local en SQLite para operar sin internet.

---

## 5. Plan de Implementación Ordenado

> **Regla obligatoria por paso (`/context7-mcp`):** Para cada paso de implementación, se debe analizar con `/context7-mcp` (verificando documentación oficial vigente de las librerías, frameworks, SDKs o APIs involucradas) y aplicar sus mejoras sugeridas antes de pasar al siguiente paso.

Cada paso ocupa entre 30 y 50 líneas y deja el módulo compilable y verificable:

1. **Modelos y errores base:** Crear `ShiftStatus`, `MfaChannel`, `RecoveryChannel`, `AuthErrorCode`, `User`, `RefreshToken`, `LoginResult`, `RefreshResult` y `UserSummary`.
2. **Modelos de MFA, recuperación y módulos complementarios:** Crear `MfaChallenge`, `PasswordRecoveryToken`, `Role`, `UserRole`, `Shift`, `AuditLog` y `UserConsent`.
3. **Puertos del módulo:** Definir `PasswordHasher`, `TokenProvider`, `TokenBlacklist`, `RateLimiter`, `TotpVerifier`, `NotificationSender`, `LocalBiometricAuth` y los repositorios.
4. **Servicio de bitácora (`AuditService`):** Implementar inserción en `AuditLogRepository` con limpieza automática de campos sensibles.
5. **Servicio de Refresh Tokens (`RefreshTokenService`):** Implementar creación/reemplazo, búsqueda, validación de expiración (eliminando si expiró) y borrado por `user_id`.
6. **Servicio de autenticación (`AuthService`):** Implementar `login` (con `RateLimiter` y desvío a MFA si `mfa_enabled = true`), `refresh`, `logout` y `me`.
7. **Servicio de MFA (`MfaService`):** Implementar generación de `MfaChallenge` (TOTP / email / SMS), `verify_mfa` con límite de intentos/expiración y activación de MFA.
8. **Servicio de recuperación de contraseña (`PasswordRecoveryService`):** Implementar `request_password_recovery` (con `RateLimiter` y respuesta genérica) y `confirm_password_recovery` (con cambio de hash y revocación de `RefreshToken`).
9. **Servicio de biometría local (`BiometricUnlockService`):** Implementar activación, desbloqueo del token protegido y limpieza al hacer `logout`.
10. **Evaluador RBAC (`PermissionService`):** Implementar `has_permission(user_id, permission, scope_id?)` con soporte de `recurso:acción` y `recurso:*`.
11. **Servicio de turnos (`ShiftService`):** Implementar `open_shift` (uno abierto por `device_id`), `close_shift` y `force_close_shift`.
12. **Servicio de consentimiento (`ConsentService`):** Implementar `record_consent` y `has_valid_consent(user_id, purpose, required_policy_version)` con registro en `AuditService`.
13. **Adaptadores de plataforma:** Conectar los puertos a la infraestructura real (JWT, Blacklist Redis/Memoria, RateLimiter, SMTP/SMS, BiometricPrompt/Keychain, BD y endpoints REST).

---

## 6. Criterios de Aceptación Verificables y Decisiones

### 6.1 Criterios de Aceptación (Checklist Booleano)

- [ ] `login` con `username` o `email` y contraseña válidos (sin MFA) devuelve `access_token`, `refresh_token` y roles, y crea un registro en `AuditLog`.
- [ ] `login` de un usuario con `mfa_enabled = true` devuelve `mfa_required = true` y `mfa_challenge_id` sin emitir tokens todavía.
- [ ] `verify_mfa` con código de 6 dígitos válido (TOTP o email/SMS) marca el challenge como usado, emite `access_token` + `refresh_token` y registra `AuditLog`; con código incorrecto incrementa intentos y falla con `MFA_INVALID_CODE`.
- [ ] Un `MfaChallenge` expirado o con 5 intentos fallidos devuelve `MFA_EXPIRED_CODE`.
- [ ] En móvil con biometría habilitada, `LocalBiometricAuth.authenticate` exitoso desbloquea el token guardado y permite renovar/reanudar sesión; al hacer `logout` el token protegido se elimina.
- [ ] `request_password_recovery` respeta `RateLimiter`, genera un código temporal de 15 minutos, lo envía por `NotificationSender` y devuelve una respuesta genérica sin revelar si el usuario existe.
- [ ] `confirm_password_recovery` con código válido actualiza `password_hash`, marca el código como usado, elimina todos los `RefreshToken` del usuario y registra `AuditLog`.
- [ ] `refresh` con un `refresh_token` expirado lo elimina de la BD y devuelve `REFRESH_TOKEN_EXPIRED`.
- [ ] `logout` agrega el `access_token` a `TokenBlacklist` por su TTL restante y elimina los `refresh_token` del usuario; reutilizar ese token falla con `TOKEN_BLACKLISTED`.
- [ ] `me` con un `access_token` válido devuelve `UserSummary` con roles y permisos vigentes.
- [ ] `PermissionService` permite acceso con permiso exacto o `recurso:*` (global o para el `scope_id` indicado) y devuelve `FORBIDDEN` en caso contrario.
- [ ] `open_shift` devuelve `SHIFT_ALREADY_OPEN` si ya existe un turno `OPEN` en el mismo `device_id`; `force_close_shift` exige permiso `shift:force_close` y `close_reason`.
- [ ] `AuditService` reemplaza por `"[REDACTED]"` cualquier campo sensible (`password`, `new_password`, `pin`, `token`, `code`, `mfa_secret_encrypted`, `secret`) antes de guardar.
- [ ] `ConsentService.has_valid_consent` devuelve `true` solo si el último registro del usuario para esa finalidad tiene `accepted = true` y coincide con `required_policy_version`.

### 6.2 Decisiones Tomadas y Descartadas

- **Sí:** Tomar como base `uecesar/authentication-backend` (`User`, `RefreshToken`, `TokenBlacklist`, `RateLimiter`, `login/refresh/logout/me`). *Razón:* Es claro, probado y fácil de implementar en cualquier stack.
- **Sí:** Incluir MFA opcional (OTP de 6 dígitos vía TOTP, email o SMS). *Razón:* Permite subir el nivel de seguridad por usuario sin obligarlo a todos.
- **Sí:** Biometría nativa solo como desbloqueo local en dispositivo. *Razón:* Simple, segura y sin almacenar datos biométricos en el servidor.
- **Sí:** Recuperación de contraseña en 2 pasos con código temporal y revocación de sesiones previas. *Razón:* Evita contraseñas temporales en texto plano y corta sesiones comprometidas.
- **No:** Passkeys / WebAuthn en servidor. *Razón:* Añade complejidad innecesaria frente al desbloqueo biométrico local.
- **No:** *Hash chain* criptográfico en `AuditLog` ni validación de *clock skew*. *Razón:* Complejidad innecesaria para la versión base del core.

### 6.3 Riesgos Identificados

| Riesgo | Mitigación |
| :--- | :--- |
| `TokenBlacklist` en memoria no comparte revocaciones entre múltiples instancias de backend. | Usar `TokenBlacklist` respaldado por Redis (o caché compartida) cuando haya más de una instancia. |
| Abuso de envío de correos/SMS en recuperación de contraseña o MFA. | Aplicar `RateLimiter` por IP y por usuario, más expiración corta (5 min MFA, 15 min recuperación) y límite de 5 intentos. |
| En modo offline, un usuario desactivado en el servidor podría seguir entrando localmente hasta sincronizar. | Sincronizar `is_active` y roles al reconectar (vía `03-core-offline-sync`) y usar expiraciones razonables en sesiones locales. |

### 6.4 Qué **NO** está en esta spec (Refuerzo)

- Pantallas o UI de autenticación, MFA o recuperación.
- Implementaciones concretas de envío de email/SMS (SMTP, SendGrid, Twilio, etc.).
- Passkeys / WebAuthn verificados en servidor.
- Hash chains criptográficos en auditoría ni validación de *clock skew*.
- DDL específico por motor de BD (`04-core-database`) ni transporte de sincronización (`03-core-offline-sync`).
