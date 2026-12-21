# SPEC 00 — Core Common (`core-common`)

> **Status:** Approved
> **Depends on:** Ninguna
> **Date:** 2026-12-20
> **Objective:** Proveer las primitivas compartidas y puertos transversales del core (`Result<T, E>`, `ApiResponse<T>`, `Clock`, `IdGenerator` basado en UUIDv7, `HashService`, `Base64Codec`, `RandomProvider` y `QrCodeGenerator`) para reutilizarse en los módulos `01` al `08` sin duplicar adaptadores.

---

## 1. Objetivo

Centralizar en un único módulo base sin dependencias externas (`core-common`) los tipos de resultado, envoltorios de respuesta y puertos utilitarios compartidos por todos los módulos del core (`01` a `08`), estandarizando **`UUID` (preferiblemente UUIDv7 — RFC 9562)** como tipo único de identificador en todo el ecosistema.

---

## 2. Alcance y Fuera de alcance (`Out of Scope`)

### En alcance (`In`)

- **Tipo de resultado determinista (`Result<T, E>`):** representación explícita de éxito (`Ok`) o error tipado (`Err`) para evitar excepciones silenciosas en reglas de dominio.
- **Envoltorio HTTP estándar (`ApiResponse<T>`):** contrato uniforme (`timestamp`, `status`, `message`, `data`) alineado con `ARCHITECTURE.md`.
- **Estándar único de identificadores (`IdGenerator`):** generación de `uuid` offline sin colisiones, priorizando **UUIDv7** (ordenable cronológicamente, amigable con índices B-Tree).
- **Reloj determinista (`Clock`):** acceso desacoplado a fecha/hora UTC (`now_utc`, `now_epoch_ms`, `today_iso`) para pruebas reproducibles.
- **Utilidades criptográficas y de codificación base:** `HashService` (`SHA-256` en hexadecimal minúsculas), `Base64Codec` y `RandomProvider`.
- **Generación de QR offline (`QrCodeGenerator`):** compartido entre `05-core-docs-hardware` y `08-core-reports`.

### Fuera de alcance (`Out of Scope`)

- Lógica de negocio de cualquier módulo (`01`..`08`) o de un rubro específico.
- Cifrado asimétrico, JWT, hashing de contraseñas (`PasswordHasher` pertenece a `01-core-identity-auth`) o firmas PAdES (`05-core-docs-hardware`).
- Acceso a base de datos, red o interfaz de usuario.

---

## 3. Modelo de Datos Canónico y Puertos

> **Convenciones:** Tipos neutros únicamente (`string`, `uuid`, `int32`, `int64`, `decimal`, `boolean`, `timestamp_utc`, `bytes`, `enum`, `json`).

### 3.1 Enumeraciones y Tipos Base

```text
enum CommonErrorCode = INVALID_UUID | INVALID_BASE64 | QR_GENERATION_FAILED | INTERNAL_ERROR

union Result<T, E> {
  Ok(value: T)
  Err(code: E, message: string?)
}

dto ApiResponse<T> {
  timestamp:  timestamp_utc
  status:     int32           // Código HTTP (200, 201, 400, 401, 403, 404, 409, 429, 500)
  message:    string
  data:       T?              // Omitido en JSON si es nulo
}
```

### 3.2 Puertos Compartidos

```text
port Clock {
  now_utc():                                      timestamp_utc
  now_epoch_ms():                                 int64
  today_iso():                                    string          // "YYYY-MM-DD" en UTC
}

port IdGenerator {
  // Genera UUID estándar de 36 caracteres (preferiblemente UUIDv7 - RFC 9562).
  new_uuid():                                     uuid
}

port HashService {
  sha256_hex(data: bytes):                        string          // 64 chars hex en minúsculas
  sha256_hex_text(text: string):                  string          // UTF-8 -> 64 chars hex en minúsculas
}

port Base64Codec {
  encode(data: bytes):                            string          // Sin prefijo "data:...;base64,"
  decode(encoded: string):                        Result<bytes, CommonErrorCode>
}

port RandomProvider {
  next_decimal_0_1():                             decimal         // Rango [0.0, 1.0)
}

port QrCodeGenerator {
  // Genera imagen PNG 100% offline a partir de texto o URL.
  generate_png(content: string, size_px: int32):  Result<bytes, CommonErrorCode>
}
```

---

## 4. Reglas de Negocio, Algoritmos Deterministas y Notas de Plataforma

### 4.1 Estándar Único de Identificadores (`UUID`)

1. Todas las entidades primarias del core (`01`..`08`) usan **`uuid`** como tipo de ID único, permitiendo generación 100% offline en múltiples dispositivos sin colisiones.
2. **Preferencia por UUIDv7 (RFC 9562):**
   - Los primeros 48 bits codifican el timestamp Unix en milisegundos, lo que hace que los IDs sean ordenables cronológicamente y evita la fragmentación de índices B-Tree en PostgreSQL, SQL Server, Oracle, MySQL y SQLite.
   - Si un entorno aún no dispone de generador UUIDv7, puede usar UUIDv4 respetando el mismo formato canónico de 36 caracteres en minúsculas (`xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx`).

### 4.2 Reglas de `HashService`, `Base64Codec` y `QrCodeGenerator`

1. `HashService` siempre devuelve exactamente 64 caracteres hexadecimales en **minúsculas** (`^[0-9a-f]{64}$`) y codifica texto como `UTF-8` antes de calcular el hash.
2. `Base64Codec.encode` devuelve Base64 estándar sin saltos de línea ni encabezados `data:...;base64,`. `decode` valida formato y devuelve `INVALID_BASE64` ante cadenas corruptas.
3. `QrCodeGenerator.generate_png` exige `content` no vacío y `size_px >= 64`; opera 100% offline y devuelve bytes `PNG` válidos o `QR_GENERATION_FAILED`.

### 4.3 Notas de Plataforma (Revisadas con Context7 MCP)

> **Nota:** Las siguientes APIs de UUIDv7 (RFC 9562) fueron verificadas contra la documentación oficial vigente mediante Context7 MCP (`f4b6a3/uuid-creator`, `daegalus/dart-uuid` y `learn.microsoft.com/dotnet`).

- **Java 21+ / Spring Boot:** `core-common` como JAR ligero sin dependencia de Spring Web (salvo el DTO `ApiResponse`). UUIDv7 con `uuid-creator` (`UuidCreator.getTimeOrderedEpoch()`, contador monotónico dentro del mismo milisegundo y soporte de microsegundos en JDK 11+); SHA-256 con `MessageDigest`; Base64 con `java.util.Base64`; QR con ZXing.
- **Flutter / Dart:** paquete `core_common` puro en Dart (sin importar `flutter`). UUIDv7 con `uuid` (`const Uuid().v7()`, soportando `V7Options(time, randomBytes)` para pruebas deterministas; usa UTC por defecto y bits aleatorios dentro del mismo milisegundo); SHA-256 con `crypto`; Base64 con `dart:convert`; QR con `barcode` / `pdf`.
- **Kotlin / Android:** módulo Gradle puro Kotlin (`:core-common`). UUIDv7 con `uuid-creator` (`UuidCreator.getTimeOrderedEpoch()`); SHA-256 con `MessageDigest`; QR con ZXing `core`.
- **.NET 9+ (C#):** `Guid.CreateVersion7()` nativo (RFC 9562) y sobrecarga `Guid.CreateVersion7(DateTimeOffset)` para pruebas con `Clock`, `SHA256.HashData` y `Convert.ToBase64String`.
- **Pruebas unitarias:** incluir implementaciones deterministas en memoria (`FixedClock`, `SequentialIdGenerator`, `FixedRandomProvider`) reutilizables por todos los módulos `01`..`08`.

---

## 5. Plan de Implementación Ordenado

> **Regla obligatoria por paso (`/context7-mcp`):** Para cada paso de implementación, se debe analizar con `/context7-mcp` (verificando documentación oficial vigente de las librerías, frameworks, SDKs o APIs involucradas) y aplicar sus mejoras sugeridas antes de pasar al siguiente paso.

Cada paso ocupa entre 30 y 50 líneas y deja el módulo compilable y verificable:

1. **Tipos base:** Crear `CommonErrorCode`, `Result<T, E>` y `ApiResponse<T>` con constructores `success` / `error`.
2. **Puertos compartidos:** Definir `Clock`, `IdGenerator`, `HashService`, `Base64Codec`, `RandomProvider` y `QrCodeGenerator`.
3. **Adaptadores estándar de plataforma:** Implementar `SystemClock`, `UuidV7Generator`, `Sha256HashService`, `StdBase64Codec` y `SecureRandomProvider`.
4. **Adaptador `QrCodeGenerator` offline:** Implementar generación de `PNG` local con validación de `content` y `size_px >= 64`.
5. **Dobles deterministas para tests:** Implementar `FixedClock`, `SequentialIdGenerator`, `FixedRandomProvider` y `FakeQrCodeGenerator`.

---

## 6. Criterios de Aceptación Verificables y Decisiones

### 6.1 Criterios de Aceptación (Checklist Booleano)

- [ ] `IdGenerator.new_uuid()` genera identificadores válidos de 36 caracteres en formato UUID (UUIDv7 por defecto, ordenables por tiempo) sin requerir red ni base de datos.
- [ ] `HashService.sha256_hex_text("abc")` devuelve exactamente `"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"` (64 caracteres hex en minúsculas).
- [ ] `Base64Codec.encode` no incluye saltos de línea ni prefijo `data:...;base64,` y `decode` devuelve `INVALID_BASE64` ante entrada inválida.
- [ ] `QrCodeGenerator.generate_png` genera un PNG válido sin conexión a internet y falla con `QR_GENERATION_FAILED` si `content` está vacío o `size_px < 64`.
- [ ] `ApiResponse<T>` serializa `timestamp`, `status`, `message` y `data` (omitiendo `data` cuando es nulo).
- [ ] Los módulos `01`..`08` pueden consumir estos puertos sin duplicar implementaciones de `Clock`, `IdGenerator`, `HashService` ni `QrCodeGenerator`.

### 6.2 Decisiones Tomadas y Descartadas

- **Sí:** Crear `00-core-common` como base compartida sin dependencias de negocio. *Razón:* Evita duplicar `Clock`, `IdGenerator`, `HashService`, `Base64Codec` y `QrCodeGenerator` en 6+ módulos.
- **Sí:** Estandarizar `UUID` (preferiblemente UUIDv7) como tipo único de ID en todo el core. *Razón:* Habilita generación offline sin colisiones y mantiene buen rendimiento de índices B-Tree en todos los motores SQL.
- **No:** Mezclar `BIGINT` y `UUID` en el contrato del core. *Razón:* Genera inconsistencias al sincronizar offline y al cruzar entidades entre módulos.

### 6.3 Qué **NO** está en esta spec (Refuerzo)

- Lógica de autenticación, sincronización, facturación, geoespacial o reportes.
- Dependencias de UI, base de datos o red.
