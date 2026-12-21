# SPEC 03 — Core Offline Sync (`core-offline-sync`)

> **Status:** Draft
> **Depends on:** Ninguna
> **Date:** 2026-12-20
> **Objective:** Proveer un módulo agnóstico de sincronización offline-first basado en el patrón *Transactional Outbox* con idempotencia, reintentos con *backoff* exponencial, resolución determinista de conflictos y dos transportes intercambiables (`LocalMeshTransport` para red local LAN/Hotspot sin internet con cálculo de `host_time_offset_ms` y `RemoteApiTransport` para nube).

---

## 1. Objetivo

Definir el contrato lógico, el modelo de datos canónico (`OutboxEvent`, `SyncCursor`, `PeerNode`, `SyncBatch`, `SyncConflict`), los puertos desacoplados y los algoritmos deterministas para encolar mutaciones locales, detectar duplicados por clave de idempotencia, calcular el desfase de reloj (`host_time_offset_ms`) respecto al nodo maestro o servidor, resolver conflictos de concurrencia y sincronizar por lotes mediante dos transportes intercambiables (`LocalMeshTransport` y `RemoteApiTransport`) operando con conectividad nula o intermitente.

---

## 2. Alcance y Fuera de alcance (`Out of Scope`)

### En alcance (`In`)

- **Patrón Outbox (`OutboxEvent`):**
  - Encolado local de mutaciones con estado explícito (`PENDING`, `IN_FLIGHT`, `SYNCED`, `FAILED`, `CONFLICT`, `DEAD_LETTER`).
  - Clave de idempotencia única (`idempotency_key`) para garantizar entrega *at-least-once* con procesamiento *effectively-once*.
  - Ordenamiento causal preservando `sequence_number` local y `client_timestamp_utc`.
- **Transporte Dual intercambiable (`SyncTransport`):**
  - `LocalMeshTransport`: intercambio de eventos en red local LAN/Hotspot sin internet entre un nodo `HOST` (maestro) y nodos `PEER` (clientes) con descubrimiento por servicio local (mDNS/NSD) y canal bidireccional persistente (WebSockets).
  - `RemoteApiTransport`: envío (`push`) y descarga incremental (`pull`) por lotes contra un endpoint REST/HTTPS usando el contrato estándar `ApiResponse<T>`.
- **Calibración de reloj (`host_time_offset_ms`):**
  - Estimación determinista del desfase entre el reloj local del cliente y el reloj del nodo `HOST` o servidor remoto usando intercambio de marcas de tiempo (`t1, t2, t3, t4`).
  - Cálculo de `effective_timestamp_utc = client_timestamp_utc + host_time_offset_ms` para ordenar eventos y evaluar conflictos sin depender de NTP externo.
- **Reintentos y resiliencia:**
  - Política de *backoff* exponencial con *jitter* acotado y límite máximo de intentos (`max_retries`).
  - Transición automática a `DEAD_LETTER` al agotar reintentos o ante errores no recuperables (`NON_RETRYABLE`).
- **Sincronización incremental (`SyncCursor`):**
  - Descarga (`pull`) a partir de un cursor opaco (`last_cursor`) por transporte/nodo para evitar retransmitir histórico completo.
- **Resolución determinista de conflictos:**
  - Estrategias configurables por tipo de entidad: `SERVER_WINS`, `CLIENT_WINS`, `LAST_WRITE_WINS` (usando `effective_timestamp_utc` y desempate lexicográfico por `device_id`) y `MANUAL_REVIEW` (emite `SyncConflict`).
- **Operación offline-first:**
  - El encolado y la lectura del estado local nunca bloquean la UI ni dependen de disponibilidad de red.

### Fuera de alcance (`Out of Scope`)

- Scripts DDL, migraciones SQL o motor concreto de base de datos (pertenecen a `04-core-database` o al proyecto consumidor).
- Emisión, validación o rotación de tokens de autenticación JWT/OAuth2 (pertenecen a `01-core-identity-auth`; aquí solo se inyectan encabezados opacos vía puerto `AuthContextProvider`).
- Lógica, entidades o reglas de conflicto propias de un rubro de negocio específico.
- Pantallas de estado de sincronización, indicadores visuales, banners o notificaciones push al usuario.
- Sincronización CRDT multi-maestro en malla arbitraria (solo topología estrella `PEER ↔ HOST` en `LocalMeshTransport` y `NODE ↔ CLOUD` en `RemoteApiTransport`).
- Transferencia de archivos binarios pesados (imágenes, videos, PDFs); los eventos transportan únicamente cargas JSON estructuradas.
- Cifrado de extremo a extremo a nivel de aplicación más allá del transporte seguro (TLS/WSS) o token de emparejamiento de red local.

---

## 3. Modelo de Datos Canónico y Puertos

> **Convenciones:** Se usan únicamente tipos neutros (`string`, `uuid`, `int32`, `int64`, `decimal`, `boolean`, `timestamp_utc`, `enum`, `json`, `list<T>`, `map<K,V>`). Los campos con `?` son opcionales/nulables.

### 3.1 Enumeraciones

```text
enum OutboxStatus          = PENDING | IN_FLIGHT | SYNCED | FAILED | CONFLICT | DEAD_LETTER
enum SyncOperation         = INSERT | UPDATE | DELETE | COMMAND
enum TransportKind         = LOCAL_MESH | REMOTE_API
enum MeshRole              = HOST | PEER | STANDALONE
enum AckStatus             = ACCEPTED | DUPLICATE | CONFLICT | REJECTED_RETRYABLE | REJECTED_PERMANENT
enum ConflictResolution    = SERVER_WINS | CLIENT_WINS | LAST_WRITE_WINS | MANUAL_REVIEW
enum SyncErrorCode         = NETWORK_UNAVAILABLE |
                             TIMEOUT |
                             AUTH_REQUIRED |
                             PAYLOAD_TOO_LARGE |
                             INVALID_ENVELOPE |
                             DUPLICATE_EVENT |
                             VERSION_CONFLICT |
                             HOST_NOT_FOUND |
                             PROTOCOL_MISMATCH |
                             MAX_RETRIES_EXCEEDED |
                             STORAGE_ERROR
```

### 3.2 Entidades y DTOs Canónicos

```text
entity OutboxEvent {
  event_id:                 uuid            // Identificador único global del evento
  idempotency_key:          string          // Clave única determinista para deduplicación
  entity_type:              string          // Tipo lógico de agregado (ej. "record", "entry")
  entity_id:                string          // Identificador lógico de la entidad afectada
  operation:                SyncOperation
  payload:                  json            // Estado o comando estructurado (sin binarios pesados)
  schema_version:           int32           // Versión del esquema del payload (>= 1)
  device_id:                string          // Identificador estable del nodo emisor
  sequence_number:          int64           // Secuencia monotónica local por device_id
  client_timestamp_utc:     timestamp_utc   // Marca local al crear el evento
  host_time_offset_ms:      int64           // Desfase estimado al momento de emisión (0 si desconocido)
  effective_timestamp_utc:  timestamp_utc   // client_timestamp_utc + host_time_offset_ms
  status:                   OutboxStatus
  retry_count:              int32           // Inicia en 0
  max_retries:              int32           // Por defecto según SyncConfig
  next_retry_at_utc:        timestamp_utc?  // Nulo cuando no está programado reintento
  last_error_code:          SyncErrorCode?
  last_error_message:       string?
  synced_at_utc:            timestamp_utc?
  created_at_utc:           timestamp_utc
  updated_at_utc:           timestamp_utc
}

entity SyncCursor {
  transport:                TransportKind
  remote_node_id:           string          // ID del host local o identificador del backend remoto
  last_cursor:              string?         // Token/cursor opaco emitido por el receptor
  host_time_offset_ms:      int64           // Último desfase de reloj medido
  offset_measured_at_utc:   timestamp_utc?
  last_synced_at_utc:       timestamp_utc?
}

entity SyncConflict {
  id:                       uuid
  event_id:                 uuid
  entity_type:              string
  entity_id:                string
  local_payload:            json
  remote_payload:           json
  local_effective_at_utc:   timestamp_utc
  remote_effective_at_utc:  timestamp_utc
  resolution_applied:       ConflictResolution?
  resolved_at_utc:          timestamp_utc?
  created_at_utc:           timestamp_utc
}

dto PeerNode {
  node_id:                  string
  role:                     MeshRole
  host:                     string          // Dirección IP o hostname local
  port:                     int32
  service_name:             string          // Nombre publicado en mDNS/NSD
  protocol_version:         int32           // Versión del contrato de sincronización
  last_seen_at_utc:         timestamp_utc
}

dto SyncConfig {
  batch_size:               int32           // Por defecto: 50 (rango 1..500)
  max_retries:              int32           // Por defecto: 8
  base_backoff_ms:          int64           // Por defecto: 10000 (10 s)
  max_backoff_ms:           int64           // Por defecto: 18000000 (5 h)
  jitter_ratio:             decimal         // Por defecto: 0.2 (0.0..0.5)
  max_payload_bytes:        int32           // Por defecto: 262144 (256 KiB)
  in_flight_lease_ms:       int64           // Por defecto: 60000 (60 s para recuperar huérfanos)
  clock_sync_max_age_ms:    int64           // Por defecto: 300000 (5 min)
  max_pull_pages:           int32           // Por defecto: 20 (límite de páginas por ciclo pull)
  default_conflict_policy:  ConflictResolution  // Por defecto: LAST_WRITE_WINS
  entity_conflict_policies: map<string, ConflictResolution>
  protocol_version:         int32           // Por defecto: 1
}

dto ClockSyncSample {
  t1_client_send_ms:        int64           // Epoch ms del cliente al enviar ping
  t2_host_receive_ms:       int64           // Epoch ms del host al recibir ping
  t3_host_send_ms:          int64           // Epoch ms del host al responder pong
  t4_client_receive_ms:     int64           // Epoch ms del cliente al recibir pong
}

dto EventAck {
  event_id:                 uuid
  status:                   AckStatus
  server_timestamp_utc:     timestamp_utc?
  remote_payload:           json?           // Presente cuando status = CONFLICT
  error_code:               SyncErrorCode?
  error_message:            string?
}

dto SyncBatchRequest {
  protocol_version:         int32
  source_device_id:         string
  sent_at_utc:              timestamp_utc
  events:                   list<OutboxEvent>
}

dto SyncBatchResponse {
  protocol_version:         int32
  server_timestamp_utc:     timestamp_utc
  acks:                     list<EventAck>
}

dto PullRequest {
  protocol_version:         int32
  device_id:                string
  cursor:                   string?
  limit:                    int32
}

dto PullResponse {
  protocol_version:         int32
  server_timestamp_utc:     timestamp_utc
  events:                   list<OutboxEvent>
  next_cursor:              string?
  has_more:                 boolean
}

dto SyncCycleResult {
  transport:                TransportKind
  pushed_count:             int32
  accepted_count:           int32
  duplicate_count:          int32
  conflict_count:           int32
  failed_count:             int32
  dead_letter_count:        int32
  pulled_count:             int32
  host_time_offset_ms:      int64
}
```

### 3.3 Puertos (Interfaces desacopladas)

```text
port OutboxStore {
  enqueue(event: OutboxEvent):                                        Result<OutboxEvent, SyncErrorCode>
  claim_pending_batch(limit: int32, now_utc: timestamp_utc,
                      lease_ms: int64):                               list<OutboxEvent>
  mark_synced(event_id: uuid, synced_at_utc: timestamp_utc):          void
  mark_retryable_failure(event_id: uuid, error_code: SyncErrorCode,
                         message: string?, next_retry_at_utc: timestamp_utc,
                         retry_count: int32):                         void
  mark_dead_letter(event_id: uuid, error_code: SyncErrorCode,
                   message: string?):                                 void
  mark_conflict(conflict: SyncConflict):                              void
  release_in_flight(event_ids: list<uuid>):                           void   // Devuelve IN_FLIGHT -> PENDING sin incrementar retry_count
  recover_expired_in_flight(now_utc: timestamp_utc,
                            lease_ms: int64):                         int32
  next_sequence_number(device_id: string):                            int64
}

port SyncCursorStore {
  get(transport: TransportKind, remote_node_id: string):              SyncCursor?
  save(cursor: SyncCursor):                                           void
}

port SyncTransport {
  kind():                                                             TransportKind
  is_available():                                                     boolean
  measure_clock_offset():                                             Result<ClockSyncSample, SyncErrorCode>
  push(request: SyncBatchRequest):                                    Result<SyncBatchResponse, SyncErrorCode>
  pull(request: PullRequest):                                         Result<PullResponse, SyncErrorCode>
}

port LocalPeerDiscovery {
  start_advertising(node: PeerNode):                                  Result<void, SyncErrorCode>
  stop_advertising():                                                 void
  discover_hosts(service_type: string, timeout_ms: int64):            Result<list<PeerNode>, SyncErrorCode>
}

port AuthContextProvider {
  // Provee metadatos opacos (ej. token Bearer o token de red local) sin acoplar a core-identity-auth.
  authorization_header(transport: TransportKind):                     string?
}

port RemoteEventApplier {
  // Aplica localmente un evento recibido por pull o resuelve conflicto en el almacenamiento de dominio.
  apply(event: OutboxEvent):                                          Result<AckStatus, SyncErrorCode>
}

port Clock {
  now_utc():                                                          timestamp_utc
  now_epoch_ms():                                                     int64
}

port IdGenerator {
  new_uuid():                                                         uuid
}

port RandomProvider {
  next_decimal_0_1():                                                 decimal   // Rango [0.0, 1.0)
}
```

---

## 4. Reglas de Negocio, Algoritmos Deterministas y Notas de Plataforma

### 4.1 Encolado Local e Idempotencia

1. Validar que el tamaño serializado de `payload` no supere `config.max_payload_bytes`; si lo supera, devolver `PAYLOAD_TOO_LARGE`.
2. Generar `event_id = IdGenerator.new_uuid()` y obtener `sequence_number = OutboxStore.next_sequence_number(device_id)`.
3. Construir `idempotency_key` determinista si no fue provista: `<device_id>:<entity_type>:<entity_id>:<sequence_number>`.
4. Recuperar el último `host_time_offset_ms` del `SyncCursor` activo (o `0` si no existe medición previa) y calcular:
   - `effective_timestamp_utc = client_timestamp_utc + host_time_offset_ms`.
5. Persistir con `status = PENDING`, `retry_count = 0`, `max_retries = config.max_retries`.
6. **Regla de deduplicación en el receptor:** si el receptor ya procesó `event_id` o `idempotency_key`, debe responder `AckStatus.DUPLICATE` **sin volver a aplicar el efecto**, permitiendo que el emisor marque el evento como `SYNCED`.

### 4.2 Máquina de Estados de `OutboxEvent`

```text
PENDING  ──(claim_pending_batch)──> IN_FLIGHT
IN_FLIGHT ──(ACCEPTED | DUPLICATE)──> SYNCED
IN_FLIGHT ──(CONFLICT sin auto-resolución)──> CONFLICT
IN_FLIGHT ──(REJECTED_PERMANENT | retry_count >= max_retries)──> DEAD_LETTER
IN_FLIGHT ──(REJECTED_RETRYABLE | error de red y retry_count < max_retries)──> FAILED
FAILED   ──(now_utc >= next_retry_at_utc)──> IN_FLIGHT
IN_FLIGHT ──(lease vencido sin confirmación)──> PENDING
```

- Al iniciar un ciclo de sincronización, siempre ejecutar `recover_expired_in_flight(now_utc, config.in_flight_lease_ms)` para recuperar eventos que quedaron colgados por cierre abrupto de la aplicación o pérdida súbita de red.

### 4.3 Cálculo de `host_time_offset_ms` (Estimación estilo NTP)

1. El cliente registra `t1 = Clock.now_epoch_ms()` y envía una trama `PING`.
2. El nodo `HOST` o servidor registra `t2` al recibir y `t3` justo antes de responder `PONG(t2, t3)`.
3. El cliente registra `t4 = Clock.now_epoch_ms()` al recibir `PONG`.
4. Fórmulas deterministas:
   - `round_trip_ms = (t4 - t1) - (t3 - t2)`
   - `host_time_offset_ms = ((t2 - t1) + (t3 - t4)) / 2` (división entera redondeada al entero más cercano).
5. **Validación:** si `round_trip_ms < 0`, descartar la muestra y conservar el offset anterior.
6. Guardar el nuevo `host_time_offset_ms` y `offset_measured_at_utc` en `SyncCursor`.
7. Solo recalibrar si el cursor no tiene medición o si `now_utc - offset_measured_at_utc > config.clock_sync_max_age_ms`.

### 4.4 Backoff Exponencial con Jitter

Dado `attempt = retry_count + 1` (base 1):
1. `raw_delay = min(config.max_backoff_ms, config.base_backoff_ms * (2 ^ (attempt - 1)))`.
2. `jitter_span = raw_delay * config.jitter_ratio`.
3. `jitter_offset = (RandomProvider.next_decimal_0_1() * 2 - 1) * jitter_span`.
4. `delay_ms = clamp(round(raw_delay + jitter_offset), config.base_backoff_ms, config.max_backoff_ms)`.
5. `next_retry_at_utc = now_utc + delay_ms`.

### 4.5 Ciclo de Sincronización (`run_sync_cycle`)

1. Seleccionar el `SyncTransport` activo (prioridad configurable: `LOCAL_MESH` cuando está disponible en LAN/Hotspot, o `REMOTE_API` cuando hay conectividad externa).
2. Si `transport.is_available() == false`, devolver `NETWORK_UNAVAILABLE` sin modificar el estado de eventos `PENDING`.
3. Recuperar eventos huérfanos con `recover_expired_in_flight`.
4. Si la calibración de reloj expiró, ejecutar `measure_clock_offset()`; si falla, continuar usando el último offset conocido (o `0`).
5. **Fase `push`:**
   - Tomar hasta `config.batch_size` eventos con `claim_pending_batch`.
   - Enviar `SyncBatchRequest` con `protocol_version = config.protocol_version`.
   - Verificar compatibilidad de `protocol_version` en `SyncBatchResponse`; si no coincide, devolver `PROTOCOL_MISMATCH` y ejecutar `OutboxStore.release_in_flight(event_ids)` para devolver los eventos a `PENDING` sin incrementar `retry_count`.
   - Si el transporte devuelve `AUTH_REQUIRED`, ejecutar `OutboxStore.release_in_flight(event_ids)` y abortar el ciclo sin agotar reintentos.
   - Para cada `EventAck`:
     - `ACCEPTED` → `mark_synced`.
     - `DUPLICATE` → `mark_synced` (contabilizando en `duplicate_count`).
     - `CONFLICT` → aplicar política de resolución (sección 4.6).
     - `REJECTED_RETRYABLE` → incrementar `retry_count`; si alcanza `max_retries`, `mark_dead_letter`; en caso contrario, `mark_retryable_failure` con *backoff* exponencial.
     - `REJECTED_PERMANENT` → `mark_dead_letter`.
   - Si falla el transporte completo (timeout o desconexión), aplicar `mark_retryable_failure` a todos los eventos del lote.
6. **Fase `pull`:**
   - Leer `SyncCursor.last_cursor` para `(transport.kind(), remote_node_id)`.
   - Ejecutar `pull(PullRequest)` en bucle mientras `has_more == true` hasta un máximo de `config.max_pull_pages` páginas por ciclo.
   - Para cada evento remoto, invocar `RemoteEventApplier.apply(event)` de forma idempotente.
   - Persistir `next_cursor` solo después de aplicar exitosamente toda la página.

### 4.6 Resolución Determinista de Conflictos

Obtener la política para `event.entity_type` desde `config.entity_conflict_policies` (fallback: `config.default_conflict_policy`):

- **`SERVER_WINS`:** descartar la mutación local, marcar evento como `SYNCED`, aplicar `remote_payload` localmente y registrar `SyncConflict` con `resolution_applied = SERVER_WINS`.
- **`CLIENT_WINS`:** conservar la mutación local, re-encolar con versión actualizada (o bandera de sobrescritura) y registrar `SyncConflict` con `resolution_applied = CLIENT_WINS`.
- **`LAST_WRITE_WINS`:**
  - Comparar `local_effective_at_utc` vs `remote_effective_at_utc`.
  - Gana el mayor timestamp efectivo.
  - En empate exacto, desempate determinista por orden lexicográfico de `device_id` (el mayor `device_id` prevalece) para garantizar convergencia en todos los nodos.
- **`MANUAL_REVIEW`:** marcar el evento en estado `CONFLICT`, almacenar `SyncConflict` con `resolution_applied = null` y no volver a reintentarlo automáticamente hasta intervención externa.

### 4.7 Protocolo de Mensajería para `LocalMeshTransport`

Tramas JSON sobre canal bidireccional persistente (WebSocket):
- `{"type": "CLOCK_PING", "t1": <epoch_ms>}` → `{"type": "CLOCK_PONG", "t1": <epoch_ms>, "t2": <epoch_ms>, "t3": <epoch_ms>}`
- `{"type": "PUSH_BATCH", "request_id": "<uuid>", "body": <SyncBatchRequest>}` → `{"type": "PUSH_ACK", "request_id": "<uuid>", "body": <SyncBatchResponse>}`
- `{"type": "PULL_REQUEST", "request_id": "<uuid>", "body": <PullRequest>}` → `{"type": "PULL_RESPONSE", "request_id": "<uuid>", "body": <PullResponse>}`
- El campo `request_id` correlaciona cada petición con su respuesta en el mismo socket.
- Las tramas mantienen `ping/pong` periódico de transporte para detectar desconexiones silenciosas.

### 4.8 Contrato HTTP para `RemoteApiTransport`

Envoltorio estándar según `ARCHITECTURE.md` (`ApiResponse<T>`):
- `POST /api/v1/sync/push` → recibe `SyncBatchRequest`, responde `ApiResponse<SyncBatchResponse>`.
- `GET /api/v1/sync/pull?device_id=<id>&cursor=<cursor>&limit=<n>` → responde `ApiResponse<PullResponse>`.
- `GET /api/v1/sync/clock` → responde `ApiResponse<{ server_timestamp_utc, t2_epoch_ms, t3_epoch_ms }>`.
- Mapeo HTTP: `401`/`403` → `AUTH_REQUIRED` (no incrementar `retry_count` por sesión vencida); `408`/`429`/`5xx` → `REJECTED_RETRYABLE`; `400`/`413`/`422` → `REJECTED_PERMANENT`.

### 4.9 Notas de Plataforma (Revisadas con Context7 MCP)

> **Nota:** Las siguientes decisiones técnicas fueron verificadas contra la documentación oficial vigente mediante Context7 MCP (`ktor-documentation`, `developer.android.com` y `androidx/work`).

- **Android (Kotlin Nativo) — Nodo maestro `LocalMeshTransport` (Ktor 3.x CIO):**
  - En Ktor 3.x, el plugin `WebSockets` usa `kotlin.time.Duration` (`15.seconds`) en lugar de `java.time.Duration` para `pingPeriod` y `timeout`:
    - `pingPeriod = 15.seconds`, `timeout = 15.seconds`, `masking = false`.
    - Configurar `maxFrameSize` acotado (por ejemplo `config.max_payload_bytes * 2`) en lugar de `Long.MAX_VALUE` para proteger memoria en dispositivos móviles.
  - **Foreground Service en Android 14–15+:**
    - Para el servidor local LAN Mesh (`LocalMeshTransport` en modo `HOST`), usar `android:foregroundServiceType="connectedDevice"` (con permiso `FOREGROUND_SERVICE_CONNECTED_DEVICE` más `CHANGE_WIFI_MULTICAST_STATE` / `CHANGE_NETWORK_STATE` / `CHANGE_WIFI_STATE`), **NO** `dataSync`.
    - *Motivo verificado en Android Docs:* en Android 15, los servicios `dataSync` tienen un límite acumulado de **6 horas por cada 24 horas** (`Service.onTimeout(int, int)`), lo que interrumpiría un turno completo de red local.
- **Android (Kotlin Nativo) — Descubrimiento mDNS/NSD (`NsdManager` + `MulticastLock`):**
  - El anuncio/descubrimiento en red local requiere el permiso `ACCESS_LOCAL_NETWORK` en versiones recientes de Android.
  - `WifiManager.MulticastLock` solo es estrictamente necesario cuando `SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) < 7` (en SDK extensions más recientes, el foreground ya no requiere el lock para mDNS). Liberar siempre el lock al detener el servicio.
  - En `TIRAMISU` SDK Extension `22+`, preferir `NsdManager.ServiceInfoCallback` sobre el flujo legado `DiscoveryListener` + `resolveService`; en versiones anteriores, envolver `unregisterService` / `stopServiceDiscovery` en `try/catch (IllegalArgumentException)`.
- **Android (Kotlin Nativo) — Sincronización diferida `RemoteApiTransport` (`WorkManager`):**
  - Usar `CoroutineWorker` con `Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()` y `setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)` (WorkManager acota el *backoff* entre `MIN_BACKOFF_MILLIS = 10s` y `MAX_BACKOFF_MILLIS = 5h`, coincidiendo exactamente con `base_backoff_ms` y `max_backoff_ms` de `SyncConfig`).
- **iOS (Swift):**
  - `Network.framework` (`NWListener` + `NWBrowser` con Bonjour `_coresync._tcp`) para `LocalMeshTransport` y `URLSessionWebSocketTask` / `URLSession` para transporte. Considerar el permiso `NSLocalNetworkUsageDescription` y `NSBonjourServices` en `Info.plist`.
- **Flutter / React Native:**
  - Mantener la máquina de estados del Outbox y la resolución de conflictos en lógica pura; encapsular mDNS/NSD, Foreground Service y `WorkManager` / `BGTaskScheduler` tras los puertos `LocalPeerDiscovery` y `SyncTransport`.
- **Backend (Spring Boot / NestJS / .NET):**
  - Implementar los endpoints `/api/v1/sync/push`, `/api/v1/sync/pull` y `/api/v1/sync/clock` con verificación estricta de `idempotency_key` en transacción única antes de confirmar `EventAck`.

---

## 5. Plan de Implementación Ordenado

> **Regla obligatoria por paso (`/context7-mcp`):** Para cada paso de implementación, se debe analizar con `/context7-mcp` (verificando documentación oficial vigente de las librerías, frameworks, SDKs o APIs involucradas) y aplicar sus mejoras sugeridas antes de pasar al siguiente paso.

Cada paso ocupa entre 30 y 50 líneas y deja el módulo compilable y verificable:

1. **Enumeraciones y modelos base:** Crear `OutboxStatus`, `SyncOperation`, `TransportKind`, `MeshRole`, `AckStatus`, `ConflictResolution`, `SyncErrorCode`, `OutboxEvent`, `SyncCursor`, `SyncConflict`, `PeerNode` y `SyncConfig`.
2. **DTOs de protocolo y resultados:** Crear `ClockSyncSample`, `EventAck`, `SyncBatchRequest`, `SyncBatchResponse`, `PullRequest`, `PullResponse` y `SyncCycleResult`.
3. **Puertos del módulo:** Definir `OutboxStore`, `SyncCursorStore`, `SyncTransport`, `LocalPeerDiscovery`, `AuthContextProvider`, `RemoteEventApplier`, `Clock`, `IdGenerator` y `RandomProvider`.
4. **Calculadores puros:** Implementar `ClockOffsetCalculator` (`round_trip_ms`, `host_time_offset_ms`, descarte de muestras inválidas) y `BackoffCalculator` (exponencial + *jitter* acotado).
5. **Resolutor de conflictos:** Implementar `ConflictResolver` (`SERVER_WINS`, `CLIENT_WINS`, `LAST_WRITE_WINS` con desempate por `device_id`, `MANUAL_REVIEW`).
6. **Servicio de encolado (`OutboxEnqueuer`):** Validar `max_payload_bytes`, asignar `event_id`, `sequence_number`, `idempotency_key` y `effective_timestamp_utc`.
7. **Orquestador `SyncEngine`:** Implementar `run_sync_cycle` con recuperación de huérfanos, calibración condicional de reloj, `push` por lotes con manejo de `EventAck` y `pull` incremental con persistencia de cursor.
8. **Implementaciones en memoria (tests):** Crear `InMemoryOutboxStore`, `InMemorySyncCursorStore` y `FakeSyncTransport` para probar toda la máquina de estados, idempotencia y conflictos sin red ni BD.
9. **Adaptador `RemoteApiTransport`:** Implementar cliente HTTP para `/api/v1/sync/push`, `/api/v1/sync/pull` y `/api/v1/sync/clock` respetando `ApiResponse<T>` y mapeo de códigos HTTP.
10. **Adaptadores `LocalMeshTransport` y `LocalPeerDiscovery`:** Implementar protocolo `CLOCK_PING`/`PUSH_BATCH`/`PULL_REQUEST` sobre WebSockets y descubrimiento local mDNS/NSD según las notas de plataforma.

---

## 6. Criterios de Aceptación Verificables y Decisiones

### 6.1 Criterios de Aceptación (Checklist Booleano)

- [ ] `OutboxEnqueuer` rechaza payloads que excedan `config.max_payload_bytes` con `PAYLOAD_TOO_LARGE` y genera `idempotency_key` única por `(device_id, entity_type, entity_id, sequence_number)`.
- [ ] El encolado local opera sin red y aplica el último `host_time_offset_ms` disponible para calcular `effective_timestamp_utc`.
- [ ] Al recibir un `EventAck` con estado `DUPLICATE`, el emisor marca el evento como `SYNCED` sin duplicar efectos ni contar como error.
- [ ] `recover_expired_in_flight` devuelve a `PENDING` todo evento cuyo tiempo en `IN_FLIGHT` supere `config.in_flight_lease_ms`.
- [ ] `ClockOffsetCalculator` calcula `host_time_offset_ms = ((t2 - t1) + (t3 - t4)) / 2` y descarta muestras con `round_trip_ms < 0`.
- [ ] `BackoffCalculator` produce retrasos estrictamente acotados entre `base_backoff_ms` y `max_backoff_ms`, con crecimiento exponencial y *jitter* dentro de `jitter_ratio`.
- [ ] Cuando un evento falla con `REJECTED_RETRYABLE` y alcanza `max_retries`, transita a `DEAD_LETTER`; con `REJECTED_PERMANENT`, transita a `DEAD_LETTER` de inmediato.
- [ ] `ConflictResolver` aplica `SERVER_WINS`, `CLIENT_WINS`, `LAST_WRITE_WINS` (usando `effective_timestamp_utc` y desempate lexicográfico por `device_id`) y `MANUAL_REVIEW` de forma determinista.
- [ ] `run_sync_cycle` persiste `SyncCursor.last_cursor` únicamente después de aplicar con éxito toda la página recibida en `pull`.
- [ ] Si el transporte responde con un `protocol_version` distinto al configurado, el ciclo aborta con `PROTOCOL_MISMATCH` y revierte los eventos `IN_FLIGHT` a `PENDING`.
- [ ] Un error HTTP `401`/`403` en `RemoteApiTransport` devuelve `AUTH_REQUIRED` sin agotar `retry_count` de los eventos.
- [ ] `LocalMeshTransport` y `RemoteApiTransport` implementan exactamente el mismo puerto `SyncTransport` y son intercambiables sin modificar `SyncEngine`.
- [ ] No existe ninguna referencia a términos de un rubro específico ni a frameworks concretos dentro de las secciones 1–3 y 4.1–4.8.

### 6.2 Decisiones Tomadas y Descartadas

- **Sí:** Unificar `LocalMeshTransport` y `RemoteApiTransport` bajo un único puerto `SyncTransport`. *Razón:* Permite cambiar o combinar transporte LAN sin internet y nube sin tocar `SyncEngine` ni los adaptadores de dominio.
- **Sí:** Incluir calibración `host_time_offset_ms` en el propio protocolo de sincronización. *Razón:* En redes locales sin internet no hay acceso a servidores NTP; evita que un reloj desconfigurado rompa `LAST_WRITE_WINS`.
- **Sí:** En Android usar `foregroundServiceType="connectedDevice"` (en vez de `dataSync`) para el nodo maestro `LocalMeshTransport`. *Razón:* Verificado en Android 15 via Context7 MCP: `dataSync` tiene un límite de 6 h / 24 h que cortaría operaciones continuas en red local.
- **Sí:** Usar `kotlin.time.Duration` y `maxFrameSize` acotado en Ktor 3.x WebSockets. *Razón:* Verificado en la documentación oficial de Ktor 3.x via Context7 MCP (`java.time.Duration` fue reemplazado).
- **Sí:** Alinear `base_backoff_ms = 10s` y `max_backoff_ms = 5h` con los límites de `WorkManager`. *Razón:* Garantiza coherencia entre la política de dominio y la programación en segundo plano en Android.
- **No:** Implementar CRDTs o sincronización multi-maestro en malla arbitraria. *Razón:* Complejidad innecesaria para operaciones en estrella (`PEER ↔ HOST` y `NODE ↔ CLOUD`).
- **No:** Transportar archivos binarios grandes dentro de `OutboxEvent.payload`. *Razón:* Satura la cola local y las tramas WebSocket en redes LAN/móviles inestables.

### 6.3 Riesgos Identificados

| Riesgo | Mitigación |
| :--- | :--- |
| Eventos atrapados en `IN_FLIGHT` tras cierre abrupto o pérdida de batería. | Ejecutar `recover_expired_in_flight` al inicio de cada ciclo usando `in_flight_lease_ms`. |
| Desfase severo de reloj en dispositivos sin internet que altere `LAST_WRITE_WINS`. | Recalibrar `host_time_offset_ms` antes de sincronizar y desempatar determinísticamente por `device_id`. |
| Terminación del nodo maestro LAN en Android 15+ por límite de 6 horas. | Declarar `foregroundServiceType="connectedDevice"` en lugar de `dataSync` y adquirir `MulticastLock` solo cuando el SDK lo requiera (`TIRAMISU` extension `< 7`). |
| Tormenta de reintentos (*thundering herd*) cuando vuelve la conectividad. | Aplicar *backoff* exponencial con *jitter* aleatorio (`jitter_ratio = 0.2`) acotado entre `10 s` y `5 h`. |
| Duplicación de mutaciones al perderse el `EventAck` en tránsito. | Exigir `idempotency_key` única en el receptor y tratar `AckStatus.DUPLICATE` como éxito (`SYNCED`). |

### 6.4 Qué **NO** está en esta spec (Refuerzo)

- DDL SQL, migraciones o esquemas físicos de tablas (`04-core-database`).
- Flujo de login, renovación de tokens o permisos RBAC (`01-core-identity-auth`).
- Transferencia de imágenes, fotos, PDFs o blobs binarios.
- CRDTs o replicación peer-to-peer multi-maestro sin nodo coordinador.
- Componentes visuales o indicadores de progreso de sincronización.
