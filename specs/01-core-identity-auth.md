# SPEC 01 — Core Identity & Auth (`core-identity-auth`)

> **Status:** Draft
> **Depends on:** Ninguna
> **Date:** 2026-12-17
> **Objective:** Proveer un contrato agnóstico y offline-first de autenticación híbrida, autorización RBAC con alcance, gestión auditable de sesiones y turnos por dispositivo, bitácora inmutable encadenada criptográficamente y registro versionado de consentimientos conforme a la Ley N.º 29733.

---

## 1. Objetivo

Proveer un contrato agnóstico y offline-first de autenticación híbrida (credenciales locales + tokens federados con caché firmada), autorización RBAC granular con alcance opcional (`tenant_id` / `scope_id`), sesiones y turnos operativos auditables (`AuthSession` y `WorkShift`), bitácora inmutable con *hash chain* (`AuditEntry`) y gestión versionada de consentimientos de datos personales (`ConsentRecord`, Ley N.º 29733).

---

## 2. Alcance y Fuera de alcance (`Out of Scope`)

### En alcance (`In`)

- **Autenticación híbrida (online y offline):**
  - Autenticación con credenciales locales (identificador + secreto/PIN).
  - Validación de tokens federados (JWT/OAuth2/OIDC) online y validación offline mediante caché criptográficamente firmada (`OfflineCredentialCache`).
  - Control de vigencia offline con TTL configurable, validación de reloj monotónico / desplazamiento máximo (`clock_skew`) y revocación diferida al reconectar.
- **Autorización RBAC granular con alcance:**
  - Evaluación determinista de permisos `recurso:acción` derivados de asignaciones de roles con alcance opcional (`tenant_id`, `scope_id`).
- **Sesiones y turnos operativos separados:**
  - `AuthSession` para el ciclo de vida de identidad y tokens.
  - `WorkShift` para el ciclo de vida de turnos operativos en dispositivos compartidos o personales, con exclusividad por dispositivo y cierre forzado auditado (`shift:force_close`).
- **Bitácora inmutable (`AuditEntry`):**
  - Registro *append-only* con encadenamiento criptográfico (`prev_hash` / `entry_hash`), actor, dispositivo/IP, `payload_before` y `payload_after`.
  - Redacción obligatoria de campos sensibles antes del cálculo de hash.
  - Pseudonimización mediante `subject_id` (cero PII crudo en el log) para compatibilidad con derechos ARCO sin romper la cadena de hashes.
- **Consentimiento de datos personales (Ley N.º 29733):**
  - Registro versionado e inmutable de otorgamiento y revocación de consentimientos por titular (`subject_id`), finalidad y versión de política.
- **Puertos desacoplados:**
  - Contratos abstractos (`IdentityStorePort`, `AuditSinkPort`, `FederatedAuthPort`, `ClockPort`, `CryptoPort`, `EventPublisherPort`) sin dependencia directa de otras specs del core.

### Fuera de alcance (`Out of Scope`)

- Lógica de negocio de rubros específicos o catálogos de roles/permisos propios de una industria.
- Flujos de MFA (TOTP, SMS, WebAuthn) y autenticación biométrica nativa (quedan para una spec futura si se requieren).
- Pantallas de login, componentes visuales, manejo de navegación o UI de consentimiento.
- Implementación concreta de motores de base de datos, DDL SQL ANSI o migraciones (pertenece a `04-core-database`).
- Transporte de red, colas Outbox, sincronización LAN Mesh o API remota (pertenece a `03-core-offline-sync`).
- Gestión administrativa de usuarios (ABM de perfiles, recuperación de contraseña por correo/SMS, envío de notificaciones).
- Almacenamiento de datos personales identificables (PII) en texto plano dentro de la bitácora de auditoría.

---

## 3. Modelo de Datos Canónico y Puertos

> **Convenciones:** Todos los tipos son neutros (`string`, `uuid`, `int32`, `int64`, `decimal`, `boolean`, `timestamp_utc`, `bytes`, `enum`, `json`, `list<T>`). Los campos marcados con `?` son nulables. Los identificadores temporales usan UTC (ISO-8601) complementados con lecturas monotónicas en milisegundos (`int64`).

### 3.1 Enumeraciones

```text
enum ActorStatus        = ACTIVE | LOCKED | DISABLED | ANONYMIZED
enum AuthMethod         = LOCAL_PASSWORD | LOCAL_PIN | FEDERATED_TOKEN | OFFLINE_CACHE
enum SessionStatus      = ACTIVE | EXPIRED | REVOKED | PENDING_REMOTE_REVOCATION
enum ShiftStatus        = OPEN | CLOSED | FORCE_CLOSED
enum AuditOutcome       = SUCCESS | DENIED | FAILURE
enum ConsentAction      = GRANTED | REVOKED
enum AuthErrorCode      = INVALID_CREDENTIALS | ACTOR_LOCKED | ACTOR_DISABLED |
                          TOKEN_INVALID | TOKEN_EXPIRED | OFFLINE_CACHE_EXPIRED |
                          OFFLINE_CACHE_TAMPERED | CLOCK_SKEW_DETECTED |
                          PERMISSION_DENIED | SHIFT_ALREADY_OPEN | SHIFT_NOT_FOUND |
                          AUDIT_CHAIN_BROKEN | CONSENT_POLICY_NOT_FOUND
```

### 3.2 Entidades Canónicas

```text
entity Actor {
  actor_id:              uuid
  subject_id:            uuid          // Identificador pseudonimizado para auditoría y ARCO
  identifier:            string        // Único por tenant (ej. username o código)
  tenant_id:             uuid?         // Nulo si es actor global
  status:                ActorStatus
  password_hash:         string?       // Hash derivado (salted KDF), nunca texto plano
  pin_hash:              string?       // Hash derivado para desbloqueo/turno rápido
  failed_attempts:       int32
  locked_until_utc:      timestamp_utc?
  updated_at_utc:        timestamp_utc
}

entity Role {
  role_id:               uuid
  code:                  string        // Único por tenant (ej. "operator", "supervisor")
  tenant_id:             uuid?
  permissions:           list<string>  // Formato estricto "recurso:acción" (ej. "shift:force_close")
}

entity RoleAssignment {
  assignment_id:         uuid
  actor_id:              uuid
  role_id:               uuid
  tenant_id:             uuid?         // Nulo = alcance global
  scope_id:              uuid?         // Nulo = todo el tenant; valor = sede/unidad/área genérica
  valid_from_utc:        timestamp_utc
  valid_until_utc:       timestamp_utc?
}

entity OfflineCredentialCache {
  cache_id:              uuid
  actor_id:              uuid
  device_id:             string
  tenant_id:             uuid?
  claims_json:           json          // Roles, scopes y atributos mínimos no sensibles
  issued_at_utc:         timestamp_utc
  expires_at_utc:        timestamp_utc
  issued_monotonic_ms:   int64
  max_offline_ttl_ms:    int64
  signature:             bytes         // Firma/MAC sobre el payload canónico + device_id
}

entity AuthSession {
  session_id:            uuid
  actor_id:              uuid
  subject_id:            uuid
  device_id:             string
  tenant_id:             uuid?
  auth_method:           AuthMethod
  status:                SessionStatus
  issued_at_utc:         timestamp_utc
  expires_at_utc:        timestamp_utc
  last_monotonic_ms:     int64
  revoked_at_utc:        timestamp_utc?
  revocation_reason:     string?
}

entity WorkShift {
  shift_id:              uuid
  session_id:            uuid
  actor_id:              uuid
  subject_id:            uuid
  device_id:             string
  tenant_id:             uuid?
  scope_id:              uuid?
  status:                ShiftStatus
  opened_at_utc:         timestamp_utc
  opened_monotonic_ms:   int64
  closed_at_utc:         timestamp_utc?
  closed_by_actor_id:    uuid?         // Distinto a actor_id solo en FORCE_CLOSED
  close_reason:          string?
  opening_metadata:      json?         // Metadatos genéricos sin lógica de rubro
  closing_metadata:      json?
}

entity AuditEntry {
  entry_id:              uuid
  sequence_number:       int64         // Monotónico estrictamente creciente por stream (device_id o nodo)
  stream_id:             string        // Identificador del nodo/dispositivo emisor
  occurred_at_utc:       timestamp_utc
  monotonic_ms:          int64
  actor_subject_id:      uuid?         // Pseudonimizado; nulo solo en eventos de sistema
  device_id:             string
  ip_address:            string?       // Nulo en modo offline sin interfaz de red
  tenant_id:             uuid?
  scope_id:              uuid?
  action:                string        // Formato "recurso:acción"
  target_type:           string        // Tipo de entidad afectada
  target_id:             string        // Identificador pseudonimizado o UUID del recurso
  outcome:               AuditOutcome
  payload_before:        json?         // Redactado (sin secretos ni PII crudo)
  payload_after:         json?         // Redactado (sin secretos ni PII crudo)
  prev_hash:             string        // Hexadecimal; "GENESIS" para sequence_number = 1
  entry_hash:            string        // Hash criptográfico canónico del registro + prev_hash
}

entity ConsentRecord {
  consent_id:            uuid
  subject_id:            uuid          // Titular pseudonimizado
  tenant_id:             uuid?
  purpose_code:          string        // Ej. "IDENTITY_VERIFICATION", "OPERATIONAL_AUDIT"
  policy_version:        string        // Versión semántica o identificador de texto legal
  policy_content_hash:   string        // Hash del texto exacto aceptado/revocado
  action:                ConsentAction
  occurred_at_utc:       timestamp_utc
  evidence_channel:      string        // Ej. "LOCAL_DEVICE", "WEB_PORTAL"
  device_id:             string
  recorded_by_subject_id: uuid?        // Si lo registró un operador con asistencia
  metadata:              json?
}
```

### 3.3 Puertos (Contratos de Entrada / Salida)

```text
port ClockPort {
  now_utc():             timestamp_utc
  monotonic_ms():        int64
}

port CryptoPort {
  hash_secret(plain: string):                                    string
  verify_secret(plain: string, hashed: string):                  boolean
  sha256_hex(data: bytes):                                       string
  sign_hmac(key_id: string, payload: bytes):                     bytes
  verify_hmac(key_id: string, payload: bytes, sig: bytes):       boolean
  canonical_json_bytes(value: json):                             bytes
}

port IdentityStorePort {
  find_actor_by_identifier(identifier: string, tenant_id: uuid?): Actor?
  find_actor_by_id(actor_id: uuid):                               Actor?
  save_actor(actor: Actor):                                       void
  find_role_assignments(actor_id: uuid):                          list<RoleAssignment>
  find_roles_by_ids(role_ids: list<uuid>):                        list<Role>
  save_offline_cache(cache: OfflineCredentialCache):              void
  find_offline_cache(actor_id: uuid, device_id: string):          OfflineCredentialCache?
  delete_offline_cache(actor_id: uuid, device_id: string):        void
  save_session(session: AuthSession):                             void
  find_session(session_id: uuid):                                 AuthSession?
  find_active_shift_by_device(device_id: string):                 WorkShift?
  find_shift(shift_id: uuid):                                     WorkShift?
  save_shift(shift: WorkShift):                                   void
  append_consent(record: ConsentRecord):                          void
  find_consents_by_subject(subject_id: uuid, purpose_code: string?): list<ConsentRecord>
}

port FederatedAuthPort {
  verify_token(raw_token: string): Result<FederatedClaims, AuthErrorCode>
  check_remote_revocation(session_id: uuid): Result<boolean, AuthErrorCode>
}

port AuditSinkPort {
  get_last_entry(stream_id: string):                              AuditEntry?
  append_entry(entry: AuditEntry):                                void
  list_entries(stream_id: string, from_seq: int64, to_seq: int64): list<AuditEntry>
}

port EventPublisherPort {
  // Emite eventos agnósticos (ej. "auth.session.revoked", "shift.closed", "consent.recorded")
  // para que módulos externos (como 03-core-offline-sync) los persistan o sincronicen.
  publish(event_type: string, aggregate_id: uuid, payload: json): void
}
```

---

## 4. Reglas de Negocio, Algoritmos Deterministas y Notas de Plataforma

### 4.1 Reglas de Configuración Deterministas

- `max_failed_attempts`: `int32` (por defecto `5`).
- `lockout_duration_ms`: `int64` (por defecto `900000` = 15 minutos).
- `default_offline_ttl_ms`: `int64` (configurable; por defecto `86400000` = 24 horas, rango recomendado 24h–72h).
- `max_clock_skew_ms`: `int64` (por defecto `300000` = 5 minutos).
- `redacted_fields`: `list<string>` obligatorio por defecto: `["password", "password_hash", "pin", "pin_hash", "secret", "token", "access_token", "refresh_token", "authorization", "private_key"]` (extensible por configuración, nunca reducible por debajo de esta lista base).

### 4.2 Algoritmo de Validación de Reloj (Anti-Manipulación Offline)

Al validar una `AuthSession` o un `OfflineCredentialCache`:
1. Obtener `now_utc = ClockPort.now_utc()` y `now_mono = ClockPort.monotonic_ms()`.
2. Calcular el tiempo transcurrido monotónico: `elapsed_mono = now_mono - reference_monotonic_ms`.
3. Si `elapsed_mono < 0`: el dispositivo se reinició o el contador monotónico no es continuo; marcar advertencia y exigir que `now_utc >= issued_at_utc - max_clock_skew_ms`.
4. Si `elapsed_mono >= 0`: calcular `expected_utc = issued_at_utc + elapsed_mono`. Si `abs(now_utc - expected_utc) > max_clock_skew_ms`, rechazar con `CLOCK_SKEW_DETECTED` y registrar un `AuditEntry` con `outcome = DENIED`.
5. Verificar vigencia: rechazar con `OFFLINE_CACHE_EXPIRED` o `TOKEN_EXPIRED` si `elapsed_mono > max_offline_ttl_ms` o `now_utc > expires_at_utc`.

### 4.3 Algoritmo de Autenticación Híbrida y Revocación Diferida

1. **Credenciales locales (`LOCAL_PASSWORD` / `LOCAL_PIN`):**
   - Buscar `Actor` por `(identifier, tenant_id)`. Si no existe, fallar con `INVALID_CREDENTIALS` (sin revelar si el identificador existe).
   - Verificar `status == ACTIVE` y que `locked_until_utc` sea nulo o `< now_utc`. Si está bloqueado, fallar con `ACTOR_LOCKED`; si está `DISABLED` o `ANONYMIZED`, fallar con `ACTOR_DISABLED`.
   - Validar secreto mediante `CryptoPort.verify_secret`. Si falla: incrementar `failed_attempts`; si alcanza `max_failed_attempts`, fijar `locked_until_utc = now_utc + lockout_duration_ms` y `status = LOCKED`; auditar `auth:login` con `outcome = DENIED`.
   - Si valida: reiniciar `failed_attempts = 0`, crear `AuthSession`, actualizar/firmar `OfflineCredentialCache` para `device_id`, auditar `auth:login` (`SUCCESS`) y publicar evento `auth.session.created`.
2. **Token federado (`FEDERATED_TOKEN`) con fallback offline (`OFFLINE_CACHE`):**
   - Si hay conectividad, invocar `FederatedAuthPort.verify_token`. Si es válido, emitir `AuthSession` y refrescar `OfflineCredentialCache` firmado con `CryptoPort.sign_hmac`.
   - Si no hay conectividad, cargar `OfflineCredentialCache` por `(actor_id, device_id)`:
     - Verificar firma con `CryptoPort.verify_hmac` sobre `canonical_json_bytes(cache sin signature)`. Si falla, eliminar caché, auditar `auth:offline_verify` (`DENIED`) y devolver `OFFLINE_CACHE_TAMPERED`.
     - Ejecutar la validación de reloj y TTL (sección 4.2).
     - Si es válida, abrir `AuthSession` con `auth_method = OFFLINE_CACHE`.
3. **Revocación diferida:**
   - Una revocación solicitada offline cambia `AuthSession.status` a `PENDING_REMOTE_REVOCATION`, borra `OfflineCredentialCache` local y publica `auth.session.revoked`.
   - Al reconectar, cualquier sesión local marcada como revocada remotamente pasa de inmediato a `REVOKED` y bloquea nuevas operaciones.

### 4.4 Algoritmo de Evaluación RBAC con Alcance

Entrada: `(actor_id, required_permission, target_tenant_id?, target_scope_id?)`.
1. Validar que `required_permission` cumpla el patrón `^[a-z0-9_]+:[a-z0-9_]+$` (o comodín de acción `recurso:*` solo si el rol lo posee explícitamente).
2. Cargar `RoleAssignment` del actor filtrando las vigentes: `valid_from_utc <= now_utc` y (`valid_until_utc == null` o `valid_until_utc > now_utc`).
3. Filtrar asignaciones compatibles con el alcance solicitado:
   - Una asignación con `tenant_id == null` aplica a cualquier tenant.
   - Una asignación con `tenant_id == target_tenant_id` aplica si `assignment.scope_id == null` o `assignment.scope_id == target_scope_id`.
   - Cualquier otra combinación se descarta.
4. Reunir todos los `permissions` de los `Role` correspondientes a las asignaciones válidas.
5. Conceder acceso únicamente si existe coincidencia exacta con `required_permission` o comodín `recurso:*` para el mismo recurso. En caso contrario devolver `PERMISSION_DENIED` y registrar `AuditEntry` con `outcome = DENIED`.

### 4.5 Reglas de Ciclo de Vida de `WorkShift` (Exclusividad por Dispositivo)

1. **Apertura (`open_shift`):**
   - Requiere una `AuthSession` en estado `ACTIVE` y permiso `shift:open` en el `(tenant_id, scope_id)` destino.
   - Consultar `IdentityStorePort.find_active_shift_by_device(device_id)`.
   - Si existe un `WorkShift` en estado `OPEN`: **bloquear** y devolver `SHIFT_ALREADY_OPEN` (incluyendo `shift_id` activo en el detalle del error).
   - Si no existe: crear `WorkShift` en estado `OPEN`, auditar `shift:open` (`SUCCESS`) y publicar `shift.opened`.
2. **Cierre normal (`close_shift`):**
   - Solo el mismo `actor_id` dueño del turno puede cerrarlo mediante `close_shift`.
   - Cambia `status` a `CLOSED`, registra `closed_at_utc`, `closed_by_actor_id = actor_id`, audita `shift:close` y publica `shift.closed`.
3. **Cierre forzado (`force_close_shift`):**
   - Permite cerrar un `WorkShift` abierto por otro actor (ej. relevo de emergencia o abandono de dispositivo) **únicamente** si el actor solicitante posee el permiso explícito `shift:force_close` en el mismo `(tenant_id, scope_id)` y provee `close_reason` no vacío.
   - Cambia `status` a `FORCE_CLOSED`, registra `closed_by_actor_id` del supervisor/autorizador, audita `shift:force_close` con `payload_before` y `payload_after` y publica `shift.force_closed`.

### 4.6 Algoritmo de Bitácora Inmutable (`AuditEntry`) y Redacción ARCO

1. **Redacción previa obligatoria (`redact_payload`):**
   - Recorrer recursivamente `payload_before` y `payload_after`.
   - Toda clave cuya forma normalizada (minúsculas) pertenezca a `redacted_fields` o contenga sufijos `_secret`, `_token`, `_password`, `_pin` se reemplaza por `"[REDACTED]"`.
   - Prohibido incluir nombres, documentos de identidad, correos o teléfonos crudos en el payload de auditoría; toda referencia a personas usa `subject_id`.
2. **Encadenamiento criptográfico (`append_audit`):**
   - Obtener `last = AuditSinkPort.get_last_entry(stream_id)`.
   - Si `last == null`: `sequence_number = 1`, `prev_hash = "GENESIS"`.
   - Si `last != null`: `sequence_number = last.sequence_number + 1`, `prev_hash = last.entry_hash`.
   - Construir el objeto canónico con todos los campos de `AuditEntry` excepto `entry_hash`.
   - Calcular `entry_hash = CryptoPort.sha256_hex(CryptoPort.canonical_json_bytes(canonical_entry))`.
   - Persistir mediante `AuditSinkPort.append_entry(entry)` (operación estrictamente *append-only*).
3. **Verificación de integridad (`verify_audit_chain`):**
   - Recorrer en orden ascendente `sequence_number` de `from_seq` a `to_seq`.
   - Verificar continuidad (`seq == prev_seq + 1`), coincidencia de `entry.prev_hash == previous.entry_hash` y recálculo exacto de `entry.entry_hash`.
   - Si cualquier eslabón falla, devolver `AUDIT_CHAIN_BROKEN` indicando el `sequence_number` comprometido.
4. **Compatibilidad con derechos ARCO (Ley N.º 29733):**
   - Ante una solicitud de supresión/cancelación, el sistema borra o anonimiza los datos personales en el almacén de perfiles y marca `Actor.status = ANONYMIZED`.
   - Los registros `AuditEntry` y `ConsentRecord` conservan únicamente `subject_id` (pseudonimizado), por lo que permanecen intactos sin exponer PII y sin invalidar el *hash chain*.

### 4.7 Reglas de Consentimiento Versionado (Ley N.º 29733)

- Todo consentimiento se registra como evento inmutable (`GRANTED` o `REVOKED`); nunca se sobrescribe un registro previo.
- Para consultar el estado vigente de un `(subject_id, purpose_code)`, el algoritmo toma el `ConsentRecord` más reciente por `occurred_at_utc` (desempate por orden de inserción):
  - Está vigente si y solo si el último registro es `GRANTED` y su `policy_version` coincide con la versión activa requerida.
- Si cambia la `policy_version` de una finalidad, el estado efectivo pasa a no vigente hasta registrar un nuevo `GRANTED` con el nuevo `policy_version` y `policy_content_hash`.
- Cada registro de consentimiento genera automáticamente un `AuditEntry` con acción `consent:grant` o `consent:revoke`.

### 4.8 Notas de Plataforma (Solo para traducción a stack concreto)

- **Mobile (Android / iOS / Flutter / React Native):** Almacenar la clave de firma de `OfflineCredentialCache` en almacenamiento seguro respaldado por hardware (Keystore / Keychain). Usar reloj monotónico del sistema (`elapsedRealtime` / `uptimeNanoseconds`) para `ClockPort.monotonic_ms()`.
- **Backend (Spring Boot / NestJS / .NET):** Usar KDF resistente a fuerza bruta (Argon2id o bcrypt con costo adecuado) en `CryptoPort.hash_secret`. Validar JWT/OIDC mediante JWKS cacheados con rotación automática en `FederatedAuthPort`.
- **Base de Datos (SQLite / PostgreSQL / SQL Server / MySQL / Oracle):** Proteger `audit_entries` con restricciones o permisos de solo inserción (`INSERT` sin `UPDATE`/`DELETE`) y llave única `(stream_id, sequence_number)`.

---

## 5. Plan de Implementación Ordenado

Cada paso produce entre 30 y 50 líneas de lógica ejecutable y deja el módulo compilable y verificable de forma independiente:

1. **Definir enumeraciones y errores de dominio:** Crear los tipos `ActorStatus`, `AuthMethod`, `SessionStatus`, `ShiftStatus`, `AuditOutcome`, `ConsentAction` y `AuthErrorCode` más el tipo `Result<T, AuthErrorCode>`.
2. **Definir entidades canónicas:** Crear las estructuras inmutables `Actor`, `Role`, `RoleAssignment`, `OfflineCredentialCache`, `AuthSession`, `WorkShift`, `AuditEntry` y `ConsentRecord`.
3. **Declarar puertos (interfaces):** Crear los contratos `ClockPort`, `CryptoPort`, `IdentityStorePort`, `FederatedAuthPort`, `AuditSinkPort` y `EventPublisherPort`.
4. **Implementar adaptadores en memoria para pruebas:** Crear implementaciones *in-memory* deterministas de los puertos (incluyendo `FakeClock` manipulable para simular TTL y *clock skew*).
5. **Implementar redacción de payloads y cálculo de *hash chain*:** Construir `redact_payload` con la lista base de campos prohibidos y el cálculo determinista de `entry_hash` usando JSON canónico.
6. **Implementar servicio `AuditService`:** Agregar `append_audit` (encadenamiento por `stream_id`) y `verify_audit_chain` (detección de alteración o huecos de secuencia).
7. **Implementar validador de reloj y caché offline (`OfflineClockGuard`):** Implementar la detección de `CLOCK_SKEW_DETECTED`, expiración por `max_offline_ttl_ms` y verificación HMAC de `OfflineCredentialCache`.
8. **Implementar servicio `RbacEvaluator`:** Resolver vigencia temporal de `RoleAssignment`, jerarquía opcional `(tenant_id, scope_id)` y coincidencia `recurso:acción` / `recurso:*`.
9. **Implementar servicio `AuthService` (credenciales locales y bloqueo):** Implementar autenticación por password/PIN, contador de intentos fallidos, bloqueo temporal y creación de `AuthSession` + `OfflineCredentialCache`.
10. **Extender `AuthService` (token federado, fallback offline y revocación diferida):** Integrar `FederatedAuthPort`, emisión/validación de `OfflineCredentialCache` y transición `PENDING_REMOTE_REVOCATION` → `REVOKED`.
11. **Implementar servicio `WorkShiftService`:** Implementar `open_shift` (exclusividad por `device_id`), `close_shift` (solo dueño) y `force_close_shift` (validando permiso `shift:force_close` + motivo + auditoría).
12. **Implementar servicio `ConsentService`:** Implementar `record_consent` (`GRANTED`/`REVOKED`), consulta de vigencia por `(subject_id, purpose_code, required_policy_version)` y emisión de `AuditEntry`.

---

## 6. Criterios de Aceptación Verificables y Decisiones

### 6.1 Criterios de Aceptación (Checklist Booleano)

- [ ] Un actor con credenciales locales válidas obtiene una `AuthSession` activa, se genera su `OfflineCredentialCache` firmado y se registra un `AuditEntry` con `outcome = SUCCESS`.
- [ ] Al alcanzar `max_failed_attempts` intentos fallidos consecutivos, el actor pasa a `LOCKED` durante `lockout_duration_ms` y rechaza nuevos intentos con `ACTOR_LOCKED`.
- [ ] Sin conectividad, un actor con `OfflineCredentialCache` vigente y firma válida inicia sesión con `auth_method = OFFLINE_CACHE`.
- [ ] Si se altera un solo byte de `OfflineCredentialCache.claims_json`, la validación offline falla con `OFFLINE_CACHE_TAMPERED`, elimina la caché local y audita el evento como `DENIED`.
- [ ] Si el reloj del sistema se atrasa o adelanta más de `max_clock_skew_ms` respecto al reloj monotónico, la validación offline falla con `CLOCK_SKEW_DETECTED`.
- [ ] Si transcurre más tiempo que `max_offline_ttl_ms`, la validación offline falla con `OFFLINE_CACHE_EXPIRED`.
- [ ] Una revocación ejecutada offline marca la sesión como `PENDING_REMOTE_REVOCATION`, elimina la caché local y emite el evento `auth.session.revoked`.
- [ ] `RbacEvaluator` concede acceso cuando existe una asignación vigente para el `(tenant_id, scope_id)` solicitado (o un alcance padre) y devuelve `PERMISSION_DENIED` si la asignación expiró o corresponde a otro `scope_id`.
- [ ] `open_shift` falla con `SHIFT_ALREADY_OPEN` si ya existe un `WorkShift` en estado `OPEN` para el mismo `device_id`.
- [ ] `force_close_shift` cierra un turno abierto de otro actor únicamente si el solicitante tiene `shift:force_close` y provee `close_reason`, dejando `status = FORCE_CLOSED` y `AuditEntry` con `payload_before` y `payload_after`.
- [ ] `AuditService.append_audit` redacta cualquier clave sensible (`password`, `token`, `pin`, `secret`, etc.) antes de calcular `entry_hash`.
- [ ] `AuditService.verify_audit_chain` devuelve éxito sobre una cadena íntegra y devuelve `AUDIT_CHAIN_BROKEN` con el `sequence_number` exacto si se modifica o elimina cualquier registro intermedio.
- [ ] Anonimizar un `Actor` (`status = ANONYMIZED`) no modifica ningún `AuditEntry` ni rompe `verify_audit_chain`, y ningún `AuditEntry` contiene PII crudo.
- [ ] `ConsentService` considera vigente un consentimiento solo cuando el último registro del `(subject_id, purpose_code)` es `GRANTED` y coincide con la `policy_version` requerida; una revocación o cambio de versión invalida la vigencia sin sobrescribir el historial.

### 6.2 Decisiones Tomadas y Descartadas

- **Sí:** Autenticación híbrida (credenciales locales + tokens federados con caché firmada). *Razón:* Permite operar en nube y en modo offline prolongado sin cambiar el contrato del core.
- **No:** Incluir MFA o biometría nativa en esta spec. *Razón:* Introduce flujos y hardware heterogéneos que merecen una spec dedicada.
- **Sí:** RBAC con alcance jerárquico opcional (`tenant_id` / `scope_id`) y permisos `recurso:acción`. *Razón:* Cubre escenarios mono-tenant y multi-sede sin acoplarse a ningún rubro.
- **No:** ABAC con motor de expresiones dinámicas. *Razón:* Sobreingeniería para el core base; dificulta la evaluación determinista offline.
- **Sí:** Separar `AuthSession` y `WorkShift`. *Razón:* En dispositivos compartidos la identidad autenticada y la responsabilidad operativa de un turno tienen ciclos de vida y auditorías distintas.
- **No:** Auto-cerrar turnos previos silenciosamente al abrir uno nuevo. *Razón:* Oculta traspasos irregulares; se exige cierre explícito o `shift:force_close` auditado.
- **Sí:** Bitácora *append-only* con *hash chain* + redacción previa + pseudonimización por `subject_id`. *Razón:* Garantiza no repudio e integridad criptográfica cumpliendo derechos ARCO (Ley N.º 29733) sin romper la cadena.
- **No:** Acoplar esta spec a `03-core-offline-sync` o `04-core-database`. *Razón:* Mantener puertos propios permite implementar y probar `01-core-identity-auth` de forma totalmente independiente.

### 6.3 Riesgos Identificados

| Riesgo | Mitigación |
| :--- | :--- |
| Reinicio del dispositivo resetea el contador monotónico offline. | Cuando `elapsed_mono < 0`, aplicar regla conservadora contra `issued_at_utc - max_clock_skew_ms` y exigir revalidación al reconectar. |
| Filtración de secretos o PII dentro de `opening_metadata` / `closing_metadata` en auditoría. | Aplicar `redact_payload` de forma obligatoria antes de serializar y hashear; prohibir PII crudo por contrato y validar en pruebas. |
| Desincronización de `sequence_number` si dos procesos locales escriben simultáneamente en el mismo `stream_id`. | El adaptador de `AuditSinkPort` debe serializar la escritura por `stream_id` con transacción atómica o bloqueo local. |

### 6.4 Qué **NO** está en esta spec (Refuerzo)

- Lógica de rubros específicos ni roles predefinidos de negocio.
- MFA, biometría nativa y pantallas de interfaz de usuario.
- DDL de bases de datos (`04-core-database`) y transporte de sincronización (`03-core-offline-sync`).
- Gestión de perfiles PII ni envío de correos/SMS de recuperación.
