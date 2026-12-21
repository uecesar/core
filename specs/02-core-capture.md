# SPEC 02 — Core Capture (`core-capture`)

> **Status:** Draft
> **Depends on:** Ninguna
> **Date:** 2026-12-20
> **Objective:** Proveer un módulo agnóstico y offline-first para la captura, normalización, validación determinista y estabilización en tiempo real de datos de identidad provenientes de MRZ (TD1/TD2/TD3), PDF417 (DNI azul/amarillo/DNIe), QR estructurado y entrada manual de respaldo, emitiendo una única salida canónica `ScannedIdentity` sin almacenar imágenes.

---

## 1. Objetivo

Definir el contrato lógico, el modelo canónico `ScannedIdentity`, los puertos desacoplados de cámara/UI y los algoritmos deterministas para leer, normalizar, validar y estabilizar identificaciones desde códigos MRZ (`TD1`, `TD2`, `TD3`), `PDF417`, `QR` estructurado y captura `MANUAL`, operando completamente sin conexión a internet y sin incluir bytes de imagen en el resultado.

---

## 2. Alcance y Fuera de alcance (`Out of Scope`)

### En alcance (`In`)

- **MRZ (ICAO Doc 9303):**
  - Detección y parseo de formatos `TD1` (3 líneas × 30 caracteres), `TD2` (2 líneas × 36 caracteres) y `TD3` (2 líneas × 44 caracteres).
  - Normalización determinista de confusiones típicas de OCR (`O/Q/D ↔ 0`, `I/L ↔ 1`, `Z ↔ 2`, `S ↔ 5`, `B ↔ 8`, `G → 6`) según el tipo de campo (numérico, alfabético o alfanumérico).
  - Validación de dígitos de control (*check digits*) individuales y compuesto con algoritmo módulo 10 (pesos `7, 3, 1`).
  - Indicadores explícitos de integridad: `checksum_valid`, `was_auto_corrected` y detalle por campo (`checksum_details`).
- **PDF417:**
  - Parseo de cargas de códigos `PDF417` de documentos de identidad nacionales (incluyendo variantes de DNI azul, amarillo y DNIe) mediante estrategias deterministas de formato.
  - Extracción de número de documento, apellidos, nombres, fecha de nacimiento, sexo y país emisor cuando estén presentes.
- **QR estructurado:**
  - Parseo de cargas `QR` en formato JSON o pares clave-valor delimitados (`key=value`).
- **Entrada manual de respaldo (`MANUAL`):**
  - Normalización y validación básica de campos ingresados manualmente cuando no es posible leer el código.
- **Estabilización en streaming (`FrameStabilizer`):**
  - Regla determinista para lectura continua desde cámara que confirma el resultado únicamente tras `N` lecturas consistentes consecutivas (o al cumplir validación completa de *check digits* y confianza mínima).
- **Privacidad de payload:**
  - `ScannedIdentity` nunca incluye bytes de imagen ni recortes faciales/documentales.
  - Manejo configurable de `raw_payload` mediante `raw_payload_mode` (`OMIT` | `RAW` | `SHA256`).
- **Operación offline-first:**
  - Todo el parseo, normalización, validación y estabilización se ejecuta localmente sin llamadas de red.

### Fuera de alcance (`Out of Scope`)

- OCR de texto libre en el anverso o reverso del documento (zonas visuales fuera de MRZ/PDF417/QR).
- Captura, recorte, compresión o almacenamiento de fotografías del documento o del rostro (`bytes` de imagen).
- Reconocimiento facial, verificación de vida (*liveness*) o comparación biométrica.
- Consulta remota a padrones o servicios externos (ej. RENIEC / SUNAT; pertenecen a `06-core-billing-payments`).
- Interfaz de usuario de cámara, recuadros guía, sonidos, vibración o pantallas de confirmación.
- Persistencia en base de datos (`04-core-database`), sincronización (`03-core-offline-sync`) o registro de consentimiento (`01-core-identity-auth`).
- Lógica o validaciones propias de un rubro o negocio específico.

---

## 3. Modelo de Datos Canónico y Puertos

> **Convenciones:** Se usan únicamente tipos neutros (`string`, `uuid`, `int32`, `int64`, `decimal`, `boolean`, `timestamp_utc`, `enum`, `json`, `list<T>`, `map<K,V>`). Los campos con `?` son opcionales/nulables.

### 3.1 Enumeraciones

```text
enum CaptureSource       = MRZ_TD1 | MRZ_TD2 | MRZ_TD3 | PDF417 | QR | MANUAL
enum DocumentType        = NATIONAL_ID | PASSPORT | ALIEN_ID | TRAVEL_DOCUMENT | OTHER
enum DocumentSex         = M | F | X | UNSPECIFIED
enum RawPayloadMode      = OMIT | RAW | SHA256
enum CaptureErrorCode    = EMPTY_PAYLOAD |
                           UNSUPPORTED_FORMAT |
                           INVALID_MRZ_LENGTH |
                           INVALID_MRZ_CHARACTERS |
                           INVALID_PDF417_PAYLOAD |
                           INVALID_QR_PAYLOAD |
                           MISSING_REQUIRED_FIELD |
                           INVALID_DATE_FORMAT |
                           CHECKSUM_FAILED |
                           DOCUMENT_EXPIRED |
                           CAMERA_NOT_AVAILABLE
```

### 3.2 Entidades y DTOs Canónicos

```text
dto CaptureConfig {
  raw_payload_mode:               RawPayloadMode  // Por defecto: SHA256
  allow_expired_documents:        boolean         // Por defecto: true (marca is_expired = true)
  allow_ocr_autocorrection:       boolean         // Por defecto: true
  reject_on_invalid_checksum:     boolean         // Por defecto: false (emite checksum_valid = false)
  required_consecutive_matches:   int32           // Por defecto: 2 (mínimo 1)
  stabilization_window_ms:        int64           // Por defecto: 3000
  min_confidence:                 decimal         // Rango 0.0 a 1.0 (por defecto: 0.7)
}

dto ChecksumReport {
  document_number_valid:          boolean?        // Nulo si la fuente no tiene check digit
  birth_date_valid:               boolean?
  expiry_date_valid:              boolean?
  optional_data_valid:            boolean?
  composite_valid:                boolean?
  all_valid:                      boolean
}

dto ScannedIdentity {
  id:                             uuid            // Identificador único de la captura
  source:                         CaptureSource
  document_type:                  DocumentType
  document_number:                string          // Normalizado, en mayúsculas, sin espacios extremos
  issuing_country:                string?         // Código ISO 3166-1 alfa-3 (ej. "PER")
  nationality:                    string?         // Código ISO 3166-1 alfa-3
  last_name:                      string?         // Apellidos normalizados (sin '<')
  first_name:                     string?         // Nombres normalizados (sin '<')
  full_name:                      string          // Nombre completo concatenado y normalizado
  birth_date:                     string?         // Formato ISO "YYYY-MM-DD"
  expiry_date:                    string?         // Formato ISO "YYYY-MM-DD"
  sex:                            DocumentSex
  optional_data:                  string?         // Datos opcionales MRZ/PDF417 normalizados
  is_expired:                     boolean?        // Calculado contra reference_date si hay expiry_date
  checksum_valid:                 boolean         // true solo si todos los check digits aplicables validan
  checksum_report:                ChecksumReport?
  was_auto_corrected:             boolean         // true si se aplicó normalización OCR
  corrected_fields:               list<string>    // Nombres de campos corregidos (ej. ["birth_date"])
  confidence:                     decimal         // 0.0 a 1.0
  raw_payload:                    string?         // Omitido, texto crudo o hash SHA-256 según CaptureConfig
  captured_at_utc:                timestamp_utc
}

dto RawCaptureFrame {
  source_hint:                    CaptureSource?  // Nulo si el lector no distingue la variante
  payload:                        string          // Texto crudo de MRZ, PDF417, QR o captura manual
  confidence:                     decimal?        // Confianza reportada por el lector nativo (0.0 a 1.0)
  timestamp_utc:                  timestamp_utc
}

dto ManualIdentityInput {
  document_type:                  DocumentType
  document_number:                string
  issuing_country:                string?
  nationality:                    string?
  last_name:                      string?
  first_name:                     string?
  full_name:                      string?         // Requerido si last_name y first_name están vacíos
  birth_date:                     string?         // "YYYY-MM-DD"
  expiry_date:                    string?         // "YYYY-MM-DD"
  sex:                            DocumentSex?
}

dto StabilizationResult {
  is_stable:                      boolean
  matched_count:                  int32
  required_matches:               int32
  candidate:                      ScannedIdentity?
}
```

### 3.3 Puertos (Interfaces desacopladas)

```text
port CaptureParser {
  parse_raw(frame: RawCaptureFrame, config: CaptureConfig, reference_date: string):
      Result<ScannedIdentity, CaptureErrorCode>
  parse_manual(input: ManualIdentityInput, config: CaptureConfig, reference_date: string):
      Result<ScannedIdentity, CaptureErrorCode>
}

port PayloadHasher {
  sha256_hex(input: string):                                string
}

port IdGenerator {
  new_uuid():                                               uuid
}

port Clock {
  now_utc():                                                timestamp_utc
  today_iso():                                              string        // "YYYY-MM-DD"
}

port CaptureFrameSource {
  // Puerto implementado por la plataforma móvil/web (cámara + decodificador local).
  // Emite únicamente texto bruto (RawCaptureFrame), nunca imágenes.
  start_stream(on_frame: (frame: RawCaptureFrame) -> void): void
  stop_stream():                                            void
}
```

---

## 4. Reglas de Negocio, Algoritmos Deterministas y Notas de Plataforma

### 4.1 Algoritmo de Dígito de Control ICAO 9303 (`compute_check_digit`)

Entrada: `value: string`.
1. Pesos cíclicos: `[7, 3, 1]`.
2. Para cada carácter `c` en posición `i` (`0..len-1`):
   - Si `'0' <= c <= '9'`: `v = code(c) - code('0')` (`0..9`).
   - Si `'A' <= c <= 'Z'`: `v = code(c) - code('A') + 10` (`10..35`).
   - Si `c == '<'`: `v = 0`.
   - Cualquier otro carácter: inválido (`INVALID_MRZ_CHARACTERS`).
   - Acumular `sum = sum + v * weights[i mod 3]`.
3. Retornar `sum mod 10`.

### 4.2 Normalización OCR Determinista (solo si `allow_ocr_autocorrection == true`)

1. Limpiar espacios externos, saltos de línea `\r\n` → `\n`, pasar a mayúsculas y reemplazar espacios internos en líneas MRZ por `<`.
2. **Mapa numérico** (aplicado a fechas `YYMMDD` y posiciones de *check digits*):
   - `'O'`, `'Q'`, `'D'` → `'0'`
   - `'I'`, `'L'` → `'1'`
   - `'Z'` → `'2'`
   - `'S'` → `'5'`
   - `'G'` → `'6'`
   - `'B'` → `'8'`
3. **Mapa alfabético** (aplicado a país emisor, nacionalidad, nombres y sexo):
   - `'0'` → `'O'`
   - `'1'` → `'I'`
   - `'2'` → `'Z'`
   - `'5'` → `'S'`
   - `'8'` → `'B'`
4. **Campos alfanuméricos** (número de documento):
   - Solo si falla el *check digit* original, se permite probar la sustitución con el mapa numérico **únicamente** cuando el dígito de control resultante coincida exactamente con el *check digit* de la línea.
5. Toda sustitución efectiva agrega el nombre del campo a `corrected_fields` y establece `was_auto_corrected = true`.

### 4.3 Detección y Parseo de MRZ (`TD1`, `TD2`, `TD3`)

> **Convención de índices:** Todos los rangos `[inicio..fin]` en esta sección son **base 0 e inclusivos** (por ejemplo, `L1[5..29]` equivale a 25 caracteres desde el índice 5 hasta el 29).

1. Dividir `payload` por `\n`, descartar líneas vacías y verificar que todas las líneas sean de la misma longitud:
   - **3 líneas × 30 caracteres** → `MRZ_TD1`:
     - Línea 1: `[0..1]` tipo doc, `[2..4]` país emisor, `[5..13]` número doc, `[14]` check doc, `[15..29]` opcional 1.
     - Línea 2: `[0..5]` fecha nac (`YYMMDD`), `[6]` check nac, `[7]` sexo, `[8..13]` fecha venc (`YYMMDD`), `[14]` check venc, `[15..17]` nacionalidad, `[18..28]` opcional 2, `[29]` check compuesto sobre `L1[5..29] + L2[0..6] + L2[8..14] + L2[18..28]`.
     - Línea 3: `[0..29]` `APELLIDOS<<NOMBRES`.
   - **2 líneas × 36 caracteres** → `MRZ_TD2`:
     - Línea 1: `[0..1]` tipo doc, `[2..4]` país emisor, `[5..35]` `APELLIDOS<<NOMBRES`.
     - Línea 2: `[0..8]` número doc, `[9]` check doc, `[10..12]` nacionalidad, `[13..18]` fecha nac, `[19]` check nac, `[20]` sexo, `[21..26]` fecha venc, `[27]` check venc, `[28..34]` opcional, `[35]` check compuesto sobre `L2[0..9] + L2[13..19] + L2[21..34]`.
   - **2 líneas × 44 caracteres** → `MRZ_TD3`:
     - Línea 1: `[0..1]` tipo doc, `[2..4]` país emisor, `[5..43]` `APELLIDOS<<NOMBRES`.
     - Línea 2: `[0..8]` número doc, `[9]` check doc, `[10..12]` nacionalidad, `[13..18]` fecha nac, `[19]` check nac, `[20]` sexo, `[21..26]` fecha venc, `[27]` check venc, `[28..41]` número personal/opcional, `[42]` check opcional, `[43]` check compuesto sobre `L2[0..9] + L2[13..19] + L2[21..42]`.
   - Cualquier otra combinación → `INVALID_MRZ_LENGTH`.
2. **Mapeo de `DocumentType`:**
   - Si el primer carácter es `'P'` → `PASSPORT`.
   - Si empieza con `'I'` o `'ID'` → `NATIONAL_ID`.
   - Si empieza con `'A'` o `'C'` → `ALIEN_ID` / `TRAVEL_DOCUMENT`.
   - Si empieza con `'V'` (visas `MRVA` 2×44 o `MRVB` 2×36) → `TRAVEL_DOCUMENT`.
   - En otro caso → `OTHER`.
3. **Conversión de fechas `YYMMDD` → `YYYY-MM-DD`:**
   - Para `birth_date`: si `YY` es mayor que los dos últimos dígitos del año actual (`reference_date`), usar siglo `19xx`; si no, `20xx`.
   - Para `expiry_date`: usar siglo `20xx` (salvo que la diferencia con el año actual sea > 50 años, en cuyo caso ajustar al siglo correspondiente).
   - Validar que mes esté en `01..12` y día sea válido para ese mes/año. Si no, devolver `INVALID_DATE_FORMAT`.
4. **Limpieza de nombres:**
   - Separar por `<<` en `last_name` y `first_name`, reemplazar `<` restantes por espacio y colapsar espacios repetidos.
5. **Casos borde ICAO 9303 de *check digits*:**
   - **Número de documento largo en `TD1`:** Si `L1[14] == '<'`, el número continúa en `L1[15..29]` hasta el primer `<`; el carácter inmediatamente anterior a ese `<` es el *check digit* del número extendido, y se debe validar sobre `L1[5..13] + extensión_sin_check`.
   - **Campo opcional vacío en `TD3`:** Si `L2[28..41]` contiene únicamente `<`, el *check digit* `L2[42]` es válido tanto si es `<` como si es `'0'`.
6. **Manejo de error de checksum:**
   - Calcular `ChecksumReport`. Si `all_valid == false` y `config.reject_on_invalid_checksum == true`, devolver `CHECKSUM_FAILED`. En caso contrario, devolver `ScannedIdentity` con `checksum_valid = false`.

### 4.4 Parseo de PDF417 (DNI azul / amarillo / DNIe)

1. Verificar `payload` no vacío (`EMPTY_PAYLOAD`).
2. Intentar estrategias deterministas en orden:
   - **Estrategia estructurada con delimitadores** (`|` o `;` o `\n` con etiqueta conocida o campos ordenados): extraer documento (8 dígitos numéricos para DNI peruano), apellido paterno, apellido materno, nombres, fecha de nacimiento y sexo cuando estén presentes.
   - **Estrategia de longitud fija / segmentos ASCII** (compatibilidad con emisiones históricas de DNI azul/amarillo): identificar el segmento numérico de 8 dígitos y los bloques alfabéticos contiguos normalizando caracteres de relleno.
3. Si ninguna estrategia logra extraer un `document_number` válido, devolver `INVALID_PDF417_PAYLOAD`.
4. Asignar `source = PDF417`, `document_type = NATIONAL_ID`, `issuing_country = "PER"` cuando el patrón coincida con formato nacional peruano, `checksum_valid = true` (si pasa validación de estructura y longitud), `checksum_report = null` y `confidence = frame.confidence ?? 0.9`.

### 4.5 Parseo de QR Estructurado

1. Verificar `payload` no vacío (`EMPTY_PAYLOAD`).
2. Detectar formato:
   - **JSON:** si inicia con `{` y termina con `}`, deserializar claves conocidas (aceptando alias en minúsculas/snake_case: `document_number`/`doc`/`dni`, `first_name`/`nombres`, `last_name`/`apellidos`, `full_name`/`nombre`, `birth_date`/`fecha_nacimiento`, `expiry_date`/`fecha_vencimiento`, `issuing_country`/`pais`, `nationality`/`nacionalidad`, `sex`/`sexo`, `document_type`/`tipo_documento`).
   - **Pares clave-valor:** si contiene `=` y delimitador `;`, `&` o `\n`, mapear las mismas claves canónicas.
3. Exigir al menos `document_number` y (`full_name` o `last_name` o `first_name`). Si falta alguno, devolver `MISSING_REQUIRED_FIELD`.
4. Si el payload no es JSON ni pares clave-valor válidos, devolver `INVALID_QR_PAYLOAD`.
5. Asignar `source = QR`, `checksum_valid = true` (validación estructural), `checksum_report = null` y `confidence = frame.confidence ?? 0.95`.

### 4.6 Entrada Manual de Respaldo (`parse_manual`)

1. Limpiar espacios externos de todos los campos de texto y pasar códigos/números a mayúsculas.
2. Exigir `document_number` no vacío y (`full_name` no vacío o al menos uno de `last_name` / `first_name`). Si falta, devolver `MISSING_REQUIRED_FIELD`.
3. Validar formato `"YYYY-MM-DD"` en `birth_date` y `expiry_date` si están presentes (`INVALID_DATE_FORMAT`).
4. Calcular `is_expired` si `expiry_date` está presente; si `is_expired == true` y `config.allow_expired_documents == false`, devolver `DOCUMENT_EXPIRED`.
5. Asignar `source = MANUAL`, `checksum_valid = false`, `checksum_report = null`, `was_auto_corrected = false`, `confidence = 1.0` y `raw_payload = null`.

### 4.7 Aplicación de `raw_payload_mode` y Expiración

- `OMIT` → `raw_payload = null`.
- `RAW` → `raw_payload = frame.payload`.
- `SHA256` → `raw_payload = PayloadHasher.sha256_hex(frame.payload)`.
- Si `expiry_date != null`: `is_expired = (expiry_date < reference_date)`. Si `is_expired == true` y `config.allow_expired_documents == false`, rechazar con `DOCUMENT_EXPIRED`.

### 4.8 Regla de Estabilización en Streaming (`FrameStabilizer`)

1. Mantener en memoria la última lectura candidata (`last_candidate`), `matched_count` y `last_timestamp_utc`.
2. Al recibir un nuevo `RawCaptureFrame`:
   - Si `frame.timestamp_utc - last_timestamp_utc > config.stabilization_window_ms`, reiniciar el contador a `0`.
   - Parsear con `CaptureParser.parse_raw(...)`. Si falla, no incrementar el contador y devolver `is_stable = false`.
   - Si `candidate.confidence < config.min_confidence`, no incrementar y devolver `is_stable = false`.
   - **Vía rápida:** si la fuente es MRZ, `candidate.checksum_valid == true` y `candidate.was_auto_corrected == false`, se puede confirmar inmediatamente si `required_consecutive_matches <= 1` o tras `required_consecutive_matches` lecturas coincidentes.
   - Comparar clave de equivalencia `(source, document_number, birth_date, expiry_date)`:
     - Si coincide con `last_candidate`, incrementar `matched_count`.
     - Si no coincide, reemplazar `last_candidate = candidate` y fijar `matched_count = 1`.
   - Devolver `is_stable = (matched_count >= config.required_consecutive_matches)`.
3. Al confirmar (`is_stable == true`), el consumidor debe llamar a `reset()` y detener `CaptureFrameSource.stop_stream()`.

### 4.9 Notas de Plataforma (Referencia para implementación concreta)

- **Android (Kotlin Nativo):** `CaptureFrameSource` con CameraX (`ImageAnalysis` en hilo en segundo plano) + ML Kit **bundled** (estáticamente empaquetado en el APK para operación offline-first desde el primer arranque, API ≥ 23):
  - `com.google.mlkit:barcode-scanning:17.3.0` (~2.4 MB) para `PDF417` y `QR`.
  - `com.google.mlkit:text-recognition:16.0.1` (script latino) para `MRZ`.
  - Evitar variantes *unbundled/thin* vía Google Play Services porque requieren descarga previa con red.
- **iOS (Swift):** AVFoundation + Vision:
  - `VNRecognizeTextRequest` con `usesLanguageCorrection = false` (evita alteraciones de diccionario sobre cadenas MRZ y `<<<`) y `recognitionLevel = .accurate`.
  - `VNDetectBarcodesRequest` con `symbologies = [.pdf417, .qr]`.
  - Si se opta por ML Kit en iOS (`GoogleMLKit/TextRecognition` `8.0.0`), considerar que añade ~38 MB por script y requiere dispositivos de 64 bits.
- **Flutter / React Native:** Wrapper sobre los plugins nativos de cámara/escaneo que emitan únicamente `RawCaptureFrame` hacia el parser agnóstico.
- **Backend / Web:** Reutilizar `CaptureParser` directamente para validar payloads `MRZ`, `PDF417`, `QR` o `MANUAL` recibidos desde lectores USB HID o formularios.

---

## 5. Plan de Implementación Ordenado

> **Regla obligatoria por paso (`/context7-mcp`):** Para cada paso de implementación, se debe analizar con `/context7-mcp` (verificando documentación oficial vigente de las librerías, frameworks, SDKs o APIs involucradas) y aplicar sus mejoras sugeridas antes de pasar al siguiente paso.

Cada paso ocupa entre 30 y 50 líneas y deja el módulo compilable y verificable:

1. **Modelos y enumeraciones base:** Crear `CaptureSource`, `DocumentType`, `DocumentSex`, `RawPayloadMode`, `CaptureErrorCode`, `CaptureConfig`, `ChecksumReport`, `ScannedIdentity`, `RawCaptureFrame`, `ManualIdentityInput` y `StabilizationResult`.
2. **Puertos del módulo:** Definir `CaptureParser`, `PayloadHasher`, `IdGenerator`, `Clock` y `CaptureFrameSource`.
3. **Utilidades de normalización y fechas:** Implementar limpieza de texto/nombres, mapas de normalización OCR (numérico/alfabético), conversión de fechas `YYMMDD` → `YYYY-MM-DD` y validación de calendario.
4. **Calculador de *check digits* ICAO 9303:** Implementar `compute_check_digit` con pesos `7, 3, 1` módulo `10` y pruebas unitarias con vectores ICAO.
5. **Parser MRZ (`TD1` / `TD2` / `TD3`):** Implementar detección por longitud, extracción de campos, auto-corrección OCR opcional con reporte de `corrected_fields` y cálculo de `ChecksumReport`.
6. **Parser PDF417:** Implementar estrategias deterministas (delimitada y segmentos fijos para DNI azul/amarillo/DNIe).
7. **Parser QR estructurado:** Implementar decodificación de JSON y pares clave-valor con alias normalizados y validación de campos requeridos.
8. **Fachada `CaptureParserService`:** Unificar `parse_raw` (auto-detección por `source_hint` o contenido), `parse_manual`, cálculo de `is_expired` y aplicación de `raw_payload_mode`.
9. **Estabilizador `FrameStabilizer`:** Implementar ventana deslizante (`stabilization_window_ms`), filtro de confianza mínima, conteo consecutivo por clave de equivalencia y `reset()`.
10. **Adaptadores de plataforma:** Implementar `CaptureFrameSource` con cámara local y lectores on-device (sin emitir imágenes fuera del adaptador).

---

## 6. Criterios de Aceptación Verificables y Decisiones

### 6.1 Criterios de Aceptación (Checklist Booleano)

- [ ] `parse_raw` detecta y parsea correctamente líneas MRZ válidas en `TD1` (3×30), `TD2` (2×36) y `TD3` (2×44), devolviendo `checksum_valid = true`.
- [ ] `compute_check_digit` aplica pesos `7, 3, 1` módulo `10` y rechaza caracteres fuera de `[0-9A-Z<]` con `INVALID_MRZ_CHARACTERS`.
- [ ] Con `allow_ocr_autocorrection = true`, errores OCR comunes (`O`→`0` en fecha, `1`→`I` en país) se corrigen automáticamente, listando los campos en `corrected_fields` y marcando `was_auto_corrected = true`.
- [ ] Si un *check digit* MRZ falla: con `reject_on_invalid_checksum = true` devuelve `CHECKSUM_FAILED`; con `false` devuelve `ScannedIdentity` con `checksum_valid = false` y detalle en `checksum_report`.
- [ ] `parse_raw` decodifica payloads `PDF417` de DNI azul/amarillo/DNIe devolviendo `source = PDF417`, `document_type = NATIONAL_ID` y `document_number` normalizado.
- [ ] `parse_raw` decodifica payloads `QR` en formato JSON y pares clave-valor; si el formato es desconocido devuelve `INVALID_QR_PAYLOAD` y si faltan campos requeridos devuelve `MISSING_REQUIRED_FIELD`.
- [ ] `parse_manual` valida `document_number` y nombre, normaliza mayúsculas/espacios y marca `source = MANUAL` y `checksum_valid = false`.
- [ ] `ScannedIdentity` no contiene campos de tipo `bytes` ni referencias a imágenes.
- [ ] `raw_payload_mode = OMIT` deja `raw_payload = null`, `RAW` preserva el texto original y `SHA256` guarda únicamente el hash hexadecimal.
- [ ] `FrameStabilizer` solo devuelve `is_stable = true` tras alcanzar `required_consecutive_matches` dentro de `stabilization_window_ms` y reinicia el conteo si cambia `document_number` o expira la ventana.
- [ ] Todo el módulo opera sin conexión a internet y sin referencias a términos de un rubro específico.

### 6.2 Decisiones Tomadas y Descartadas

- **Sí:** Soportar `MRZ` (TD1/TD2/TD3), `PDF417`, `QR` estructurado y fallback `MANUAL` con salida única `ScannedIdentity`. *Razón:* Cubre los documentos de identidad habituales sin acoplar al consumidor a la fuente de captura.
- **Sí:** Excluir bytes de imagen del modelo `ScannedIdentity` y configurar `raw_payload_mode` (por defecto `SHA256`). *Razón:* Minimiza la superficie de datos personales expuestos y facilita el cumplimiento de privacidad.
- **Sí:** Normalizar ambigüedades OCR típicas según tipo de campo con bandera `was_auto_corrected` y validación por *check digit*. *Razón:* Reduce reescaneos innecesarios en móvil manteniendo trazabilidad total de cualquier corrección.
- **Sí:** Incluir `FrameStabilizer` determinista y desacoplado de la cámara/UI. *Razón:* Evita falsos positivos en lectura continua sin atar el core a un SDK de cámara.
- **No:** OCR de texto libre en el anverso de documentos. *Razón:* Alta tasa de error y dependencia de plantillas visuales por país/emisión.
- **No:** Consultas externas a RENIEC/SUNAT dentro de `core-capture`. *Razón:* Violación de offline-first; pertenece a `06-core-billing-payments`.

### 6.3 Riesgos Identificados

| Riesgo | Mitigación |
| :--- | :--- |
| Auto-corrección OCR agresiva en números de documento alfanuméricos. | Solo sustituir caracteres en campos alfanuméricos cuando el *check digit* original falle y la sustitución haga cuadrar exactamente el dígito de control; registrar siempre `corrected_fields`. |
| Variaciones de formato PDF417 entre distintas emisiones históricas de DNI. | Aislar cada variante en una estrategia determinista dentro del parser `PDF417` para agregar nuevos patrones sin alterar los contratos. |
| Lecturas inestables o duplicadas en cámara continua con poca luz. | Exigir `required_consecutive_matches` (por defecto 2) y `min_confidence` en `FrameStabilizer`, además de ofrecer fallback `MANUAL`. |

### 6.4 Qué **NO** está en esta spec (Refuerzo)

- OCR de texto libre ni extracción de campos visuales fuera de MRZ/PDF417/QR.
- Imágenes del rostro o del documento (`bytes`).
- Reconocimiento facial o prueba de vida (*liveness*).
- UI de escáner o componentes visuales de cámara.
- Consultas online a RENIEC/SUNAT (`06-core-billing-payments`) o persistencia en BD (`04-core-database`).
