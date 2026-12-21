# SPEC 05 — Core Docs & Hardware (`core-docs-hardware`)

> **Status:** Draft
> **Depends on:** Ninguna
> **Date:** 2026-12-20
> **Objective:** Proveer un módulo agnóstico para generar PDFs con plantillas, QR dinámico y Código Único de Verificación (`CUV`), firmar digitalmente documentos (Ley N.º 27269 / PAdES), capturar firmas táctiles manuscritas (`SignaturePad` a `bytes`/Base64) y gestionar una cola de impresión térmica ESC/POS (58/80 mm) sobre Bluetooth Clásico, USB OTG/Serial o TCP.

---

## 1. Objetivo

Definir el contrato lógico, el modelo de datos canónico (`DocumentTemplate`, `GeneratedDocument`, `DigitalSignatureRequest`, `HandwrittenSignature`, `PrintJob`, `PrinterProfile`), los puertos desacoplados y los algoritmos deterministas para emitir documentos PDF verificables con QR y `CUV`, aplicar/verificar firmas digitales conforme a la Ley N.º 27269 (Perú), capturar trazos de firma táctil y encolar trabajos de impresión térmica ESC/POS (58 mm y 80 mm) de forma tolerante a fallos y sin conexión a internet.

---

## 2. Alcance y Fuera de alcance (`Out of Scope`)

### En alcance (`In`)

- **Generador de PDFs con plantilla + QR dinámico + `CUV`:**
  - Renderizado determinista a partir de `DocumentTemplate` + mapa de variables (`data: json`) + imágenes/firmas embebidas opcionales.
  - Generación de Código Único de Verificación (`CUV`) determinista a partir del hash `SHA-256` del documento y marca temporal UTC.
  - Incrustación de QR dinámico con URL/payload de verificación (`cuv`, `sha256`, `issued_at_utc`).
- **Interfaz de Firma Digital (Ley N.º 27269 — Perú):**
  - Contratos agnósticos para firmar PDFs con perfiles `PAdES` (`BASELINE_B`, `BASELINE_T`, `BASELINE_LT`, `BASELINE_LTA`) y niveles de certificación (`DocMDP`).
  - Verificación de integridad, vigencia del certificado y sello de tiempo (TSA opcional cuando hay conectividad).
- **Captura de firma táctil (`SignaturePad`):**
  - Modelo normalizado de trazos vectoriales o imagen rasterizada (`PNG`/`SVG` en `bytes` o Base64) con metadatos de captura (`width_px`, `height_px`, `stroke_count`, `captured_at_utc`).
  - Validación de trazo mínimo no vacío antes de aceptar la firma.
- **Cola de impresión térmica ESC/POS (58 mm y 80 mm):**
  - Representación estructurada de tickets (`TicketDocument` / bloques: texto alineado, separadores, columnas clave-valor, QR, código de barras, imagen monocromática, corte y avance).
  - Perfiles de impresora (`58 mm` / `80 mm`, DPI, ancho imprimible, caracteres por línea).
  - Cola persistible/reintentable (`PrintJob`) con estados explícitos y transporte intercambiable (`BLUETOOTH_SPP`, `USB_OTG`, `TCP_RAW`, `POS_SDK`).

### Fuera de alcance (`Out of Scope`)

- Almacenamiento persistente de certificados privados `.pfx`/`.p12`, HSM o gestión de proveedores de acreditación ante INDECOPI (solo se define el puerto `DigitalSignatureProvider`).
- Pantallas visuales, canvas táctil concreto (`Composable`/`Widget`/`<canvas>`), selectores de impresora o vistas previas PDF en UI.
- Lógica, formatos legales o plantillas específicas de un rubro de negocio.
- Facturación electrónica (XML UBL, CDR, OSE/PSE; pertenecen a `06-core-billing-payments`).
- Exportación masiva tabular a `.xlsx`/`.csv`/`.pdf` con múltiples hojas (pertenece a `08-core-reports`).
- Sincronización en red de documentos generados (`03-core-offline-sync`) o DDL de almacenamiento (`04-core-database`).

---

## 3. Modelo de Datos Canónico y Puertos

> **Convenciones:** Se usan únicamente tipos neutros (`string`, `uuid`, `int32`, `int64`, `decimal`, `boolean`, `timestamp_utc`, `enum`, `json`, `bytes`, `list<T>`, `map<K,V>`). Los campos con `?` son opcionales/nulables.

### 3.1 Enumeraciones

```text
enum PaperWidth          = MM_58 | MM_80
enum PrinterTransport    = BLUETOOTH_SPP | USB_OTG | TCP_RAW | POS_SDK
enum PrintJobStatus      = PENDING | PRINTING | PRINTED | FAILED | CANCELLED
enum PrintAlign          = LEFT | CENTER | RIGHT
enum TicketBlockType     = TEXT | KEY_VALUE | DIVIDER | QR | BARCODE | IMAGE | FEED | CUT
enum SignatureProfile    = PADES_BASELINE_B | PADES_BASELINE_T | PADES_BASELINE_LT | PADES_BASELINE_LTA
enum DocMdpPermission    = NOT_CERTIFIED | NO_CHANGE_PERMITTED | MINIMAL_CHANGES_PERMITTED | CHANGES_PERMITTED
enum SignatureImageFmt   = PNG | SVG
enum DocsHardwareErrCode = TEMPLATE_NOT_FOUND |
                           MISSING_TEMPLATE_VAR |
                           PDF_RENDER_FAILED |
                           EMPTY_SIGNATURE |
                           SIGNATURE_PROVIDER_UNAVAILABLE |
                           INVALID_CERTIFICATE |
                           TIMESTAMP_UNAVAILABLE |
                           SIGNATURE_VERIFICATION_FAILED |
                           PRINTER_NOT_CONFIGURED |
                           PRINTER_DISCONNECTED |
                           PERMISSION_DENIED |
                           PAPER_OUT |
                           PRINT_TIMEOUT |
                           INVALID_TICKET_BLOCK
```

### 3.2 Entidades y DTOs Canónicos

```text
dto DocumentTemplate {
  template_id:            string          // Identificador lógico (ej. "receipt_standard_v1")
  version:                int32
  title:                  string
  body_markup:            string          // Plantilla declarativa agnóstica con placeholders {{clave}}
  required_vars:          list<string>
  include_qr:             boolean
  include_cuv:            boolean
  page_width_mm:          decimal         // Ej. 210.0 (A4) o 80.0 (ticket)
  page_height_mm:         decimal         // Ej. 297.0 (A4) o 0.0 (altura dinámica)
}

dto PdfGenerationRequest {
  template_id:            string
  variables:              map<string, string>
  verification_base_url:  string?         // Si se provee, el QR concatena ?cuv=<cuv>
  qr_payload_override:    string?         // Payload explícito si no usa verification_base_url
  handwritten_signature:  HandwrittenSignature?
  embedded_images:        map<string, bytes>
}

dto GeneratedDocument {
  id:                     uuid
  template_id:            string
  template_version:       int32
  pdf_bytes:              bytes
  sha256_hex:             string          // Hash SHA-256 de pdf_bytes
  cuv:                    string          // Código Único de Verificación corto y legible
  qr_payload:             string?
  page_count:             int32
  generated_at_utc:       timestamp_utc
}

dto HandwrittenSignature {
  id:                     uuid
  format:                 SignatureImageFmt   // PNG | SVG
  image_bytes:            bytes               // Nunca nulo ni vacío
  base64_data:            string              // Representación Base64 sin prefijo data URI
  width_px:               int32
  height_px:              int32
  stroke_count:           int32               // Mínimo 1
  total_points:           int32               // Validación contra toque accidental
  captured_at_utc:        timestamp_utc
}

dto DigitalSignatureRequest {
  document_bytes:         bytes
  profile:                SignatureProfile    // Default: PADES_BASELINE_B
  permission:             DocMdpPermission    // Default: MINIMAL_CHANGES_PERMITTED
  signer_reason:          string?
  signer_location:        string?
  signer_contact:         string?
  visible:                boolean             // false = firma invisible
  page_number:            int32?              // Base 1; -1 = última página
  pos_x_cm:               decimal?
  pos_y_cm:               decimal?
  width_cm:               decimal?
  appearance_image:       bytes?              // Imagen opcional (ej. HandwrittenSignature.image_bytes)
  tsa_url:                string?             // Requerido para T / LT / LTA
  timezone_id:            string?             // Ej. "America/Lima"
}

dto DigitalSignatureResult {
  signed_pdf_bytes:       bytes
  profile_applied:        SignatureProfile
  signed_sha256_hex:      string
  signer_subject_dn:      string
  certificate_serial:     string
  has_timestamp:          boolean
  signed_at_utc:          timestamp_utc
}

dto SignatureVerificationReport {
  is_valid:               boolean
  integrity_ok:           boolean
  certificate_valid:      boolean
  timestamp_present:      boolean
  signer_subject_dn:      string?
  signed_at_utc:          timestamp_utc?
  reason:                 string?
}

dto PrinterProfile {
  printer_id:             string
  display_name:           string
  transport:              PrinterTransport
  address:                string          // MAC Bluetooth, URI USB o host:port TCP
  paper_width:            PaperWidth      // MM_58 | MM_80
  dpi:                    int32           // Típico: 203
  printable_width_mm:     decimal         // 48.0 (58 mm) o 72.0 (80 mm)
  chars_per_line:         int32           // 32 (58 mm) o 48 (80 mm)
  code_page:              string          // Ej. "CP1252" o "CP850"
  supports_cut:           boolean
}

dto TicketBlock {
  type:                   TicketBlockType
  text:                   string?
  right_text:             string?         // Usado en KEY_VALUE
  align:                  PrintAlign      // Default: LEFT
  bold:                   boolean         // Default: false
  double_size:            boolean         // Default: false
  image_bytes:            bytes?          // Para IMAGE (preferiblemente monocromático)
  feed_lines:             int32?          // Para FEED
  partial_cut:            boolean?        // Para CUT
}

dto TicketDocument {
  title:                  string?
  blocks:                 list<TicketBlock>
}

entity PrintJob {
  id:                     uuid
  printer_id:             string
  document_ref_id:        string?         // Referencia lógica al documento/comprobante
  ticket:                 TicketDocument
  copies:                 int32           // Mínimo 1
  status:                 PrintJobStatus
  retry_count:            int32           // Inicia en 0
  max_retries:            int32           // Default: 3
  last_error_code:        DocsHardwareErrCode?
  last_error_message:     string?
  created_at_utc:         timestamp_utc
  printed_at_utc:         timestamp_utc?
}
```

### 3.3 Puertos (Interfaces desacopladas)

```text
port TemplateRepository {
  find_by_id(template_id: string):                                  DocumentTemplate?
}

port PdfRenderer {
  render(template: DocumentTemplate,
         variables: map<string, string>,
         qr_payload: string?,
         embedded_images: map<string, bytes>):
      Result<bytes, DocsHardwareErrCode>
  count_pages(pdf_bytes: bytes):                                    int32
}

port QrCodeGenerator {
  generate_png(payload: string, size_px: int32):                    Result<bytes, DocsHardwareErrCode>
}

port HashService {
  sha256_hex(data: bytes):                                          string
}

port Base64Codec {
  encode(data: bytes):                                              string
}

port DigitalSignatureProvider {
  // Implementado por librería PAdES/PKCS#7, HSM o servicio acreditado (Ley N.º 27269).
  sign_pdf(request: DigitalSignatureRequest):
      Result<DigitalSignatureResult, DocsHardwareErrCode>
  verify_pdf(signed_pdf_bytes: bytes):
      Result<SignatureVerificationReport, DocsHardwareErrCode>
}

port ThermalPrinterPort {
  is_connected(profile: PrinterProfile):                            boolean
  connect(profile: PrinterProfile):                                 Result<void, DocsHardwareErrCode>
  disconnect(profile: PrinterProfile):                              void
  send_raw(profile: PrinterProfile, command_bytes: bytes):          Result<void, DocsHardwareErrCode>
}

port PrintJobStore {
  enqueue(job: PrintJob):                                           void
  find_by_id(job_id: uuid):                                         PrintJob?
  list_pending(limit: int32):                                       list<PrintJob>
  update_status(job_id: uuid, status: PrintJobStatus,
                retry_count: int32,
                error_code: DocsHardwareErrCode?,
                error_message: string?,
                printed_at_utc: timestamp_utc?):                    void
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

### 4.1 Generación de `CUV` y PDF con QR Dinámico

1. Cargar la plantilla desde `TemplateRepository.find_by_id(request.template_id)`; si no existe, devolver `TEMPLATE_NOT_FOUND`.
2. Validar que todas las claves de `template.required_vars` existan en `request.variables` con valor no nulo (si falta alguna, devolver `MISSING_TEMPLATE_VAR`).
3. Si `handwritten_signature` está presente, adjuntarla al mapa de imágenes bajo la clave reservada `"__signature__"`.
4. Generar un borrador inicial del PDF con `PdfRenderer.render(...)` y calcular `draft_hash = HashService.sha256_hex(draft_bytes)`.
5. **Cálculo determinista del `CUV`:**
   - Tomar los primeros 12 caracteres hexadecimales en mayúsculas de `SHA-256(template_id + "|" + draft_hash + "|" + generated_at_utc)`.
   - Formatear como `XXXX-XXXX-XXXX` para lectura humana e ingreso manual en verificadores.
6. **Payload del QR dinámico:**
   - Si `qr_payload_override != null`, usar ese valor.
   - Else si `verification_base_url != null`, construir `<verification_base_url>?cuv=<cuv>`.
   - Else usar `cuv=<cuv>|issued=<generated_at_utc>` (evitando incluir `draft_hash`, ya que al incrustar el QR cambia el `sha256_hex` final del PDF).
7. Si `template.include_qr == true` o `template.include_cuv == true`, inyectar `"__cuv__"` y la imagen QR generada por `QrCodeGenerator` y renderizar el PDF final.
8. Recalcular `sha256_hex` sobre `pdf_bytes` finales y devolver `GeneratedDocument`.

### 4.2 Firma Digital (Ley N.º 27269 / PAdES)

1. La firma digital en línea o con certificado local debe delegarse siempre al puerto `DigitalSignatureProvider`.
2. **Precedencia y requisitos de perfiles PAdES:**
   - `PADES_BASELINE_B`: firma criptográfica básica (operable sin conexión si el certificado y la llave están disponibles localmente).
   - `PADES_BASELINE_T`: exige `tsa_url` disponible para incrustar sello de tiempo; si no hay red o `tsa_url` está vacío, devolver `TIMESTAMP_UNAVAILABLE`.
   - `PADES_BASELINE_LT` / `PADES_BASELINE_LTA`: incluyen material de validación a largo plazo (CRL/OCSP/AIA) y sello de tiempo; requieren reserva de espacio mayor en la estructura PDF (`1.5×` para `T`/`LT` y `1.75×` para `LTA`).
3. Si `visible == true`, validar que `page_number` sea `-1` (última página) o `>= 1`.
4. Si `signed_pdf_bytes` es verificado posteriormente, `SignatureVerificationReport.is_valid` solo es `true` cuando `integrity_ok == true` y `certificate_valid == true`.

### 4.3 Validación de Firma Táctil (`SignaturePad`)

1. Rechazar con `EMPTY_SIGNATURE` si `image_bytes` está vacío, `stroke_count < 1` o `total_points < 5` (evita toques accidentales).
2. Codificar `base64_data = Base64Codec.encode(image_bytes)` sin encabezado `data:image/...;base64,`.
3. Mantener `width_px > 0` y `height_px > 0`.

### 4.4 Compilación y Cola de Impresión Térmica ESC/POS

1. **Ajuste determinista de líneas según `PrinterProfile`:**
   - Para `MM_58`: `chars_per_line = 32` (ancho imprimible típico `48.0 mm` a `203 dpi`).
   - Para `MM_80`: `chars_per_line = 48` (ancho imprimible típico `72.0 mm` a `203 dpi`).
   - En bloques `KEY_VALUE`, rellenar con espacios entre `text` (izquierda) y `right_text` (derecha) hasta completar `chars_per_line`; si la suma excede el ancho, truncar o envolver `text` preservando `right_text` completo.
   - En bloques `DIVIDER`, repetir el carácter separador (`-`) exactamente `chars_per_line` veces.
2. **Codificación de secuencias ESC/POS:**
   - Inicializar impresora con `ESC @` (`0x1B 0x40`).
   - Alineación: `ESC a n` (`0=LEFT`, `1=CENTER`, `2=RIGHT`).
   - Negrita: `ESC E n` (`1`/`0`).
   - Avance: `ESC d n` (`feed_lines`).
   - Corte (solo si `profile.supports_cut == true`): `GS V 66 0` (parcial) o `GS V 0` (total).
3. **Validación, procesamiento y cancelación de `PrintJob`:**
   - Antes de encolar, validar que `copies >= 1` y que `ticket.blocks` no esté vacío ni contenga bloques sin sus campos obligatorios (ej. `IMAGE` sin `image_bytes`); si falla, devolver `INVALID_TICKET_BLOCK`.
   - Tomar trabajos `PENDING` desde `PrintJobStore`.
   - Verificar conexión / reconectar con `ThermalPrinterPort.connect(profile)`.
   - Enviar `command_bytes` multiplicado por `copies`.
   - Si falla por `PRINTER_DISCONNECTED` o `PRINT_TIMEOUT`, incrementar `retry_count`; si `retry_count < max_retries`, mantener en `PENDING`, de lo contrario pasar a `FAILED`.
   - Si falla por `PERMISSION_DENIED` o `PAPER_OUT`, pasar a `FAILED` de inmediato para requerir acción del operador.
   - **Cancelación (`cancel_job`):** solo se permite transicionar a `CANCELLED` un trabajo que esté en estado `PENDING` o `FAILED` (nunca `PRINTING` ni `PRINTED`).

### 4.5 Notas de Plataforma (Revisadas con Context7 MCP)

> **Nota:** Las siguientes decisiones técnicas fueron verificadas contra la documentación oficial vigente mediante Context7 MCP (`open-pdf-sign`, `dantsu/escpos-thermalprinter-android` y `developer.android.com`).

- **Firma Digital PDF (`open-pdf-sign` / Apache PDFBox / DSS):**
  - El tamaño reservado para la firma PDF debe escalarse según el perfil: base para `PAdES_BASELINE_B`, `1.5×` para `PAdES_BASELINE_T` / `PAdES_BASELINE_LT` y `1.75×` para `PAdES_BASELINE_LTA`.
  - Soportar explícitamente los niveles DocMDP (`NOT_CERTIFIED`, `NO_CHANGE_PERMITTED`, `MINIMAL_CHANGES_PERMITTED`, `CHANGES_PERMITTED`).
  - Los perfiles `LT`/`LTA` requieren resolución de cadenas y revocación (OCSP/CRL/AIA), por lo que solo deben exigirse cuando exista conectividad o una cache válida de listas CRL.
- **Android (Kotlin Nativo) — Impresión térmica ESC/POS (`BluetoothConnection` / `UsbConnection`):**
  - Referencia de geometría verificada en `EscPosPrinter`: `printerDpi = 203`, `printerWidthMM = 48f`, `printerNbrCharactersPerLine = 32` para papel de `58 mm` (y `72f` / `48` caracteres para `80 mm`).
  - Unificar Bluetooth, USB OTG (`UsbManager` + `UsbDevice`) y TCP tras el mismo puerto `ThermalPrinterPort`.
- **Android 12+ (API 31+) — Permisos Bluetooth SPP/RFCOMM:**
  - Declarar `BLUETOOTH` y `BLUETOOTH_ADMIN` con `android:maxSdkVersion="30"`.
  - Solicitar en tiempo de ejecución **`BLUETOOTH_CONNECT`** para comunicarse con impresoras ya emparejadas y **`BLUETOOTH_SCAN`** únicamente si la app descubre dispositivos nuevos (limitando `ACCESS_FINE_LOCATION` a `maxSdkVersion="30"` con la bandera `neverForLocation` si no se deriva ubicación).
  - Para Bluetooth Clásico SPP, usar `BluetoothDevice.createRfcommSocketToServiceRecord(UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"))`: `connect()` es bloqueante (ejecutar siempre en `Dispatchers.IO`) y `close()` es *thread-safe*.
- **iOS (Swift):**
  - Preferir impresoras MFi (`ExternalAccessory`), BLE o TCP/Wi-Fi; las impresoras Bluetooth Clásico SPP genéricas sin certificación MFi no están disponibles en iOS.
- **Backend / Web:**
  - Generar PDFs y firmas `PAdES` en servidor (ej. Java + OpenPDF/PDFBox + DSS, o .NET/Node equivalente) manteniendo el mismo contrato `GeneratedDocument` y `DigitalSignatureResult`.

---

## 5. Plan de Implementación Ordenado

> **Regla obligatoria por paso (`/context7-mcp`):** Para cada paso de implementación, se debe analizar con `/context7-mcp` (verificando documentación oficial vigente de las librerías, frameworks, SDKs o APIs involucradas) y aplicar sus mejoras sugeridas antes de pasar al siguiente paso.

Cada paso ocupa entre 30 y 50 líneas y deja el módulo compilable y verificable:

1. **Enumeraciones y modelos de documentos:** Crear `PaperWidth`, `PrinterTransport`, `PrintJobStatus`, `PrintAlign`, `TicketBlockType`, `SignatureProfile`, `DocMdpPermission`, `SignatureImageFmt`, `DocsHardwareErrCode`, `DocumentTemplate`, `PdfGenerationRequest` y `GeneratedDocument`.
2. **Modelos de firma y hardware:** Crear `HandwrittenSignature`, `DigitalSignatureRequest`, `DigitalSignatureResult`, `SignatureVerificationReport`, `PrinterProfile`, `TicketBlock`, `TicketDocument` y `PrintJob`.
3. **Puertos del módulo:** Definir `TemplateRepository`, `PdfRenderer`, `QrCodeGenerator`, `HashService`, `Base64Codec`, `DigitalSignatureProvider`, `ThermalPrinterPort`, `PrintJobStore`, `Clock` e `IdGenerator`.
4. **Validador de `HandwrittenSignature`:** Validar `image_bytes` no vacío, `stroke_count >= 1`, `total_points >= 5`, dimensiones positivas y generación de `base64_data`.
5. **Generador de `CUV` y servicio `PdfDocumentService`:** Validar `required_vars`, generar `CUV` (`XXXX-XXXX-XXXX`), construir payload QR dinámico y devolver `GeneratedDocument`.
6. **Fachada `DigitalSignatureService`:** Validar requisitos por perfil PAdES (`tsa_url` en `T`/`LT`/`LTA`, `page_number` en visible) y delegar a `DigitalSignatureProvider`.
7. **Compilador ESC/POS (`EscPosCommandBuilder`):** Implementar ajuste de líneas para `58 mm` (32 chars) y `80 mm` (48 chars), `KEY_VALUE`, `DIVIDER`, negrita, alineación, avance y corte.
8. **Procesador `PrintQueueService`:** Gestionar encolado, conexión, envío por copias, reintentos y transición a `PRINTED` / `FAILED`.
9. **Adaptadores en memoria (tests):** Crear `FakePdfRenderer`, `FakeQrCodeGenerator`, `FakeThermalPrinter` e `InMemoryPrintJobStore` para probar el módulo completo sin hardware físico.
10. **Adaptadores de plataforma:** Implementar `BluetoothSppPrinter` / `UsbOtgPrinter` / `TcpPrinter` (con permisos Android 12+) y el proveedor `PAdES` / `PdfRenderer` del stack elegido.

---

## 6. Criterios de Aceptación Verificables y Decisiones

### 6.1 Criterios de Aceptación (Checklist Booleano)

- [ ] `PdfDocumentService` falla con `TEMPLATE_NOT_FOUND` si la plantilla no existe en `TemplateRepository` y con `MISSING_TEMPLATE_VAR` si falta alguna variable listada en `template.required_vars`.
- [ ] El `CUV` generado tiene formato `XXXX-XXXX-XXXX` en mayúsculas y es determinista para el mismo `(template_id, draft_hash, generated_at_utc)`.
- [ ] `HandwrittenSignature` se rechaza con `EMPTY_SIGNATURE` si `image_bytes` está vacío, `stroke_count < 1` o `total_points < 5`.
- [ ] `DigitalSignatureService` rechaza solicitudes `PADES_BASELINE_T`, `LT` o `LTA` cuando `tsa_url` no está disponible (`TIMESTAMP_UNAVAILABLE`).
- [ ] `EscPosCommandBuilder` genera `KEY_VALUE` y `DIVIDER` ajustados exactamente a `32` caracteres en `MM_58` y `48` caracteres en `MM_80`.
- [ ] `EscPosCommandBuilder` antepone `ESC @` (`0x1B 0x40`) y omite el comando de corte si `profile.supports_cut == false`.
- [ ] `PrintQueueService` rechaza `copies < 1` o `blocks` vacíos (`INVALID_TICKET_BLOCK`), reintenta errores `PRINTER_DISCONNECTED`/`PRINT_TIMEOUT` hasta `max_retries`, falla de inmediato ante `PERMISSION_DENIED`/`PAPER_OUT` y permite `cancel_job` solo en estado `PENDING` o `FAILED`.
- [ ] `ThermalPrinterPort` permite intercambiar `BLUETOOTH_SPP`, `USB_OTG`, `TCP_RAW` y `POS_SDK` sin modificar `PrintQueueService`.
- [ ] No existe ninguna referencia a términos de un rubro específico ni a SDKs concretos dentro de las secciones 1–3 y 4.1–4.4.

### 6.2 Decisiones Tomadas y Descartadas

- **Sí:** Incluir un `CUV` legible (`XXXX-XXXX-XXXX`) + QR dinámico en todo PDF generado con plantilla. *Razón:* Permite verificar autenticidad tanto escaneando el QR como digitando el código desde un documento impreso.
- **Sí:** Desacoplar la firma digital (`Ley N.º 27269`) tras `DigitalSignatureProvider` con perfiles `PAdES` explícitos y reserva de espacio escalada (`1.5×`/`1.75×`). *Razón:* Verificado en `open-pdf-sign` via Context7 MCP: evita corrupciones de reserva de firma y soporta intercambiar certificado local, HSM o proveedor acreditado.
- **Sí:** Usar perfiles estándar `58 mm` (48 mm imprimibles / 32 chars / 203 dpi) y `80 mm` (72 mm imprimibles / 48 chars / 203 dpi) con `PrintQueueService` reintentable. *Razón:* Verificado en `escpos-thermalprinter-android` via Context7 MCP y tolerante a desconexiones Bluetooth/USB.
- **Sí:** Documentar permisos Bluetooth Android 12+ (`BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN`, `maxSdkVersion="30"` para legados). *Razón:* Verificado en `developer.android.com` via Context7 MCP para evitar fallos en tiempo de ejecución en Android 12+.
- **No:** Guardar certificados privados `.pfx`/`.p12` o claves de firma dentro del código o repositorio. *Razón:* Riesgo crítico de seguridad y cumplimiento legal.
- **No:** Bloquear el hilo principal al abrir sockets RFCOMM o enviar bytes ESC/POS. *Razón:* `connect()` es bloqueante y causaría ANR en dispositivos móviles.

### 6.3 Riesgos Identificados

| Riesgo | Mitigación |
| :--- | :--- |
| Fallo en tiempo de ejecución en Android 12+ al abrir impresora Bluetooth. | Declarar `BLUETOOTH_CONNECT` en tiempo de ejecución y limitar `BLUETOOTH`/`BLUETOOTH_ADMIN` a `maxSdkVersion="30"`. |
| Firma PAdES `LT`/`LTA` sin espacio reservado suficiente o sin red para TSA/OCSP. | Escalar reserva de firma (`1.5×`/`1.75×`) y degradar o exigir conectividad explícitamente según el perfil solicitado. |
| Impresora térmica desconectada o sin papel durante un turno operativo. | Persistir `PrintJob` en cola (`PrintJobStore`) con reintentos acotados y estado `FAILED` claro para reimpresión manual. |
| Caracteres acentuados (`á, é, í, ó, ú, ñ`) corruptos en impresión térmica. | Configurar `PrinterProfile.code_page` (`CP1252` o `CP850`) en el adaptador ESC/POS antes de enviar texto. |

### 6.4 Qué **NO** está en esta spec (Refuerzo)

- Facturación electrónica SUNAT/OSE/PSE (`06-core-billing-payments`).
- Exportación masiva tabular a `.xlsx`/`.csv`/`.pdf` (`08-core-reports`).
- Componentes UI de firma táctil, selector de impresora o visor de PDF.
- Gestión de llaves privadas o certificados acreditados fuera del puerto `DigitalSignatureProvider`.
