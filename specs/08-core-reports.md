# SPEC 08 — Core Reports (`core-reports`)

> **Status:** Draft
> **Depends on:** Ninguna
> **Date:** 2026-12-20
> **Objective:** Proveer un motor agnóstico de exportación tabular y documental a `.xlsx`, `.csv` y `.pdf` con soporte para imágenes/firmas y códigos QR generados offline, operable en modo síncrono o asíncrono y con entrega en memoria o almacenamiento local/remoto.

---

## 1. Objetivo

Definir el contrato lógico y las reglas deterministas del motor de exportación del core (`core-reports`) para generar reportes en `.csv`, `.xlsx` y `.pdf` a partir de una estructura unificada (`ReportDefinition`), incrustando imágenes, firmas y códigos QR sin requerir conexión a internet, tanto en ejecución directa (síncrona) como por lotes para grandes volúmenes (`ReportJob`).

---

## 2. Alcance y Fuera de alcance (`Out of Scope`)

### En alcance (`In`)

- **Definición unificada de reporte (`ReportDefinition`):**
  - Título, subtítulo, metadatos clave-valor de cabecera (ej. rango de fechas, código, autor), logo opcional, columnas tipadas, filas de datos, fila de totales opcional y bloques de imágenes/firmas o códigos QR.
- **Tres formatos de salida:**
  - `.csv`: UTF-8 (con BOM opcional para compatibilidad con hojas de cálculo), delimitador configurable (`,` o `;`), escape RFC 4180 y protección contra inyección de fórmulas.
  - `.xlsx`: hoja(s) con encabezados, tipos de celda reales (texto, número, decimal, moneda, fecha, booleano), fila de totales, ajuste básico de ancho e incrustación de imágenes/firmas y QR.
  - `.pdf`: tamaño de página (`A4` / `LETTER`) y orientación (`PORTRAIT` / `LANDSCAPE`), cabecera repetible, paginación automática (`Página X de Y`), tabla con totales e incrustación de imágenes, firmas y QR generados offline.
- **Imágenes, firmas y QR 100% offline:**
  - Recepción de imágenes/firmas como `bytes` (`PNG` / `JPG`) y generación local de códigos QR a partir de texto/URL mediante un puerto (`QrCodeGenerator`), sin llamadas a servicios externos.
- **Ejecución dual (síncrona y asíncrona):**
  - `export_sync`: genera y devuelve el resultado de inmediato para reportes pequeños/medianos.
  - `ReportJob` (`start_async_export` / `get_job_status`): ejecución en segundo plano con estados claros (`PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`) para reportes con miles de filas.
- **Entrega flexible:**
  - Devolver los `bytes` directamente en memoria o guardarlos mediante el puerto `ReportStorage` (disco local en móvil o almacenamiento/bucket en backend), retornando siempre metadatos del archivo (`file_name`, `mime_type`, `size_bytes`, `storage_path?`).

### Fuera de alcance (`Out of Scope`)

- Consultas SQL, agregaciones de base de datos o lógica de negocio de rubros específicos (el reporte recibe los datos ya preparados o paginados mediante un proveedor).
- Diseñadores visuales de plantillas (*drag & drop*), editores WYSIWYG o renderizado de HTML/CSS arbitrario.
- Envío automático de reportes por correo, WhatsApp o impresión térmica ESC/POS (la impresión pertenece a `05-core-docs-hardware`).
- Firma digital criptográfica de PDFs con certificados (pertenece a `05-core-docs-hardware`).
- Gráficos estadísticos complejos (*charts* interactivos o dashboards BI).

---

## 3. Modelo de Datos Canónico y Puertos

> **Convenciones:** Se usan únicamente tipos neutros (`string`, `uuid`, `int32`, `int64`, `decimal`, `boolean`, `timestamp_utc`, `bytes`, `enum`, `json`, `list<T>`). Los campos con `?` son opcionales/nulables.

### 3.1 Enumeraciones

```text
enum ReportFormat     = CSV | XLSX | PDF
enum ColumnType       = TEXT | INTEGER | DECIMAL | CURRENCY | DATE | TIMESTAMP | BOOLEAN | IMAGE | QR
enum TextAlignment    = LEFT | CENTER | RIGHT
enum PageSize         = A4 | LETTER
enum PageOrientation  = PORTRAIT | LANDSCAPE
enum OutputMode       = BYTES | STORAGE | BOTH
enum ReportJobStatus  = PENDING | PROCESSING | COMPLETED | FAILED
enum ReportErrorCode  = INVALID_DEFINITION | EMPTY_COLUMNS | UNSUPPORTED_FORMAT |
                        INVALID_IMAGE_BYTES | QR_GENERATION_FAILED |
                        ROW_LIMIT_EXCEEDED | STORAGE_ERROR | JOB_NOT_FOUND
```

### 3.2 Entidades Canónicas

```text
entity ReportColumn {
  key:              string          // Clave que coincide con cada fila
  label:            string          // Texto visible en el encabezado
  type:             ColumnType
  alignment:        TextAlignment?  // Por defecto: LEFT texto, RIGHT números/moneda, CENTER fecha/booleano
  width_weight:     decimal?        // Peso relativo opcional (ej. 1.0, 2.5)
  format_pattern:   string?         // Ej. "#,##0.00", "yyyy-MM-dd", "PEN"
}

entity EmbeddedAsset {
  key:              string          // Identificador lógico (ej. "logo", "signature_1", "qr_verify")
  label:            string?         // Pie de imagen o título opcional (ej. "Firma del responsable")
  kind:             enum(IMAGE | QR)
  image_bytes:      bytes?          // Requerido si kind = IMAGE (PNG o JPG)
  image_mime_type:  string?         // "image/png" o "image/jpeg"
  qr_content:       string?         // Requerido si kind = QR (texto o URL a codificar offline)
  width_px:         int32?
  height_px:        int32?
}

entity ReportOptions {
  format:           ReportFormat
  output_mode:      OutputMode      // BYTES | STORAGE | BOTH
  file_name:        string          // Sin extensión o con extensión válida (se normaliza)
  csv_delimiter:    string?         // Por defecto ","
  csv_include_bom:  boolean?        // Por defecto true (UTF-8 BOM para Excel)
  page_size:        PageSize?       // Por defecto A4 (solo PDF)
  orientation:      PageOrientation? // Por defecto PORTRAIT (solo PDF)
  sheet_name:       string?         // Por defecto "Reporte" (solo XLSX)
  locale:           string?         // Ej. "es-PE" para formato decimal/moneda
}

entity ReportDefinition {
  title:            string
  subtitle:         string?
  metadata:         json?           // Pares clave-valor para cabecera (ej. { "Periodo": "2026-12" })
  logo:             EmbeddedAsset?  // Imagen opcional en cabecera (PDF/XLSX)
  columns:          list<ReportColumn>
  rows:             list<json>      // Cada fila es un mapa clave -> valor (o lista de lotes en streaming)
  totals:           json?           // Opcional: mapa clave_columna -> valor totalizado
  footer_assets:    list<EmbeddedAsset>? // Firmas, sellos o QR al pie del documento
  footer_text:      string?
}

entity ReportFileResult {
  file_name:        string          // Nombre final con extensión correcta (.csv, .xlsx, .pdf)
  format:           ReportFormat
  mime_type:        string          // text/csv, application/vnd.openxmlformats-..., application/pdf
  size_bytes:       int64
  content_bytes:    bytes?          // Presente si output_mode = BYTES o BOTH
  storage_path:     string?         // Presente si output_mode = STORAGE o BOTH
  sha256_hex:       string?         // Opcional para verificar integridad
  row_count:        int64
  generated_at_utc: timestamp_utc
}

entity ReportJob {
  job_id:           uuid
  format:           ReportFormat
  status:           ReportJobStatus
  processed_rows:   int64
  total_rows:       int64?
  result:           ReportFileResult?
  error_code:       ReportErrorCode?
  error_message:    string?
  created_at_utc:   timestamp_utc
  completed_at_utc: timestamp_utc?
}
```

### 3.3 Puertos (Interfaces desacopladas)

```text
port QrCodeGenerator {
  // Genera imagen PNG en bytes a partir de texto/URL 100% offline
  generate_png(content: string, size_px: int32):            Result<bytes, ReportErrorCode>
}

port ReportStorage {
  save(file_name: string, mime_type: string, data: bytes):  Result<string, ReportErrorCode>
  read(storage_path: string):                               Result<bytes, ReportErrorCode>
  delete(storage_path: string):                             void
}

port ReportDataBatchProvider {
  // Permite leer filas por páginas/lotes sin cargar miles de registros en memoria a la vez
  fetch_batch(offset: int64, limit: int32):                 list<json>
}

port ReportRenderer {
  supports(format: ReportFormat):                           boolean
  render(definition: ReportDefinition, options: ReportOptions): Result<bytes, ReportErrorCode>
}

port ReportJobRepository {
  save(job: ReportJob):                                     void
  find_by_id(job_id: uuid):                                 ReportJob?
}
```

---

## 4. Reglas de Negocio, Algoritmos Deterministas y Notas de Plataforma

### 4.1 Validación Previa (`validate_definition`)

Antes de invocar cualquier renderizador:
1. `title` no puede estar vacío y `columns` debe tener al menos 1 elemento; si no, devolver `INVALID_DEFINITION` o `EMPTY_COLUMNS`.
2. Las claves `ReportColumn.key` deben ser únicas dentro del reporte.
3. Todo `EmbeddedAsset` con `kind == IMAGE` debe traer `image_bytes` no vacíos con firma válida de `PNG` o `JPG`; si no, devolver `INVALID_IMAGE_BYTES`.
4. Todo `EmbeddedAsset` con `kind == QR` debe traer `qr_content` no vacío; si la generación falla, devolver `QR_GENERATION_FAILED`.
5. Sanitizar `options.file_name` eliminando caracteres inválidos (`/`, `\`, `..`, `:`, `*`, `?`, `"`, `<`, `>`, `|`) y asegurar la extensión acorde a `options.format`.

### 4.2 Reglas del Exportador `.csv`

1. Codificación **UTF-8**. Si `csv_include_bom` es `true` (por defecto), escribir el prefijo BOM (`EF BB BF`) al inicio para evitar caracteres rotos al abrir en hojas de cálculo.
2. Escapar campos según **RFC 4180**: si un valor contiene el delimitador, comillas dobles (`"`) o salto de línea, encerrarlo entre comillas dobles y duplicar las comillas internas (`""`).
3. **Protección contra CSV Injection (fórmulas):** si una celda de texto comienza con `=`, `+`, `-` o `@`, anteponer una comilla simple (`'`) para evitar ejecución de fórmulas al abrir el archivo.
4. **Imágenes y QR en CSV:**
   - Columnas `IMAGE` se omiten o muestran vacío (no se vuelcan bytes crudos).
   - Columnas `QR` exportan únicamente el texto `qr_content`.
   - `logo` y `footer_assets` de tipo `IMAGE` se omiten en CSV.
5. Si existe `totals`, agregar una última fila con los valores totalizados alineados a sus columnas.

### 4.3 Reglas del Exportador `.xlsx`

1. Crear la hoja con nombre `options.sheet_name` (sanitizado a ≤ 31 caracteres sin caracteres prohibidos de hoja).
2. Renderizar cabecera superior: `logo` (si existe), `title`, `subtitle` y tabla compacta de `metadata`.
3. Renderizar fila de encabezados de `columns` en negrita y congelar la fila de encabezados para facilitar lectura.
4. Escribir cada celda usando su **tipo real** según `ColumnType`:
   - `INTEGER` / `DECIMAL` / `CURRENCY` como valor numérico con formato (`format_pattern`) para permitir sumas y filtros.
   - `DATE` / `TIMESTAMP` como fecha formateada.
   - `BOOLEAN` como booleano o etiqueta localizada (`Sí`/`No`).
   - `IMAGE` / `QR` como imagen anclada a la celda (generando el PNG del QR offline con `QrCodeGenerator`).
5. Si existe `totals`, escribir la fila de totales resaltada al final de la tabla.
6. Renderizar `footer_assets` (firmas y QR) debajo de la tabla con su `label` correspondiente.

### 4.4 Reglas del Exportador `.pdf`

1. Configurar página con `page_size` (`A4` por defecto) y `orientation` (`PORTRAIT` por defecto).
2. Cabecera documental: `logo` (si existe), `title`, `subtitle` y bloque `metadata`.
3. Tabla principal con:
   - Encabezados repetidos automáticamente cuando la tabla cruza a la siguiente página.
   - Anchos proporcionales a `width_weight` (o equitativos si no se especifica).
   - Celdas `IMAGE` y `QR` renderizadas inline a tamaño controlado.
4. Si existe `totals`, renderizar fila destacada al cierre de la tabla.
5. Bloque final (`footer_assets`): disponer firmas y códigos QR (generados offline vía `QrCodeGenerator`) en grilla ordenada con su `label` debajo, evitando cortar una firma entre dos páginas.
6. Pie de página en todas las hojas con `footer_text` (si existe) y numeración `Página X de Y`.

### 4.5 Ejecución Síncrona vs Asíncrona (`ReportJob`)

1. **Modo síncrono (`export_sync`):**
   - Valida `ReportDefinition`, verifica que `rows.size <= max_sync_rows` (configurable, por defecto `10000`; si se excede, devuelve `ROW_LIMIT_EXCEEDED` sugiriendo modo asíncrono).
   - Renderiza los bytes, guarda en `ReportStorage` si `output_mode` es `STORAGE` o `BOTH`, y devuelve `ReportFileResult`.
2. **Modo asíncrono (`start_async_export`):**
   - Crea `ReportJob` en estado `PENDING` y devuelve inmediatamente `job_id`.
   - El trabajador en segundo plano cambia estado a `PROCESSING`, lee filas en lotes desde `ReportDataBatchProvider` actualizando `processed_rows`, renderiza (usando streaming cuando el formato lo soporte), guarda en `ReportStorage` y pasa a `COMPLETED` con `result`.
   - Si ocurre cualquier error, marca el job como `FAILED` guardando `error_code` y `error_message` sin dejar archivos parciales corruptos.

### 4.6 Operación 100% Offline

- Toda la generación (`.csv`, `.xlsx`, `.pdf` y `QrCodeGenerator`) se ejecuta localmente en el dispositivo o servidor sin depender de APIs externas ni conexión a internet.
- En dispositivos móviles offline, `ReportStorage` guarda el archivo en el almacenamiento local de la app listo para previsualización o compartición nativa.

### 4.7 Notas de Plataforma (Referencia para implementación concreta)

- **Backend Java / Spring Boot:**
  - `.xlsx`: Apache POI (`SXSSFWorkbook` con ventana de filas en streaming para miles de registros). Abrir siempre en `try-with-resources` para asegurar `close()` / `dispose()` y evitar archivos temporales `poi-sxssf-sheet*.xml` huérfanos en disco.
  - `.pdf`: **OpenPDF** (licencia LGPL/MPL, preferida sobre iText AGPL en licitaciones), usando `PdfPTable` con `setHeaderRows(1)` para repetir encabezados entre páginas.
  - QR offline: ZXing (`com.google.zxing:core` + `javase`).
  - Endpoints sugeridos: `POST /api/v1/reports/export` (síncrono), `POST /api/v1/reports/jobs` (asíncrono), `GET /api/v1/reports/jobs/{jobId}` (estado/descarga), todos envueltos en `ApiResponse<T>` excepto la descarga binaria directa.
- **Mobile Flutter / Dart:**
  - `.pdf`: paquete `pdf` (`davbfr/dart_pdf`) usando `pw.MultiPage` (configurar `maxPages` explícitamente para reportes largos, ya que por defecto es `20`), `pw.TableHelper.fromTextArray`, `pw.MemoryImage(bytes)` para imágenes/firmas, `pw.BarcodeWidget(barcode: pw.Barcode.qrCode(), ...)` para QR 100% offline y `pw.Inseparable` para evitar que una firma se corte entre páginas.
  - `.xlsx`: paquete `excel` o `syncfusion_flutter_xlsio` (evaluar licencia).
  - `.csv`: generador propio RFC 4180 o paquete `csv`.
  - Almacenamiento local: `path_provider` + `share_plus` / `open_filex`.
- **Mobile Kotlin / Android Nativo:**
  - `.pdf`: `android.graphics.pdf.PdfDocument` o OpenPDF compatible con Android.
  - QR offline: ZXing `core` generando `Bitmap` → PNG `ByteArray`.
  - Almacenamiento local: `Context.filesDir` / `MediaStore` + `FileProvider` para compartir.

---

## 5. Plan de Implementación Ordenado

> **Regla obligatoria por paso (`/context7-mcp`):** Para cada paso de implementación, se debe analizar con `/context7-mcp` (verificando documentación oficial vigente de las librerías, frameworks, SDKs o APIs involucradas) y aplicar sus mejoras sugeridas antes de pasar al siguiente paso.

Cada paso ocupa entre 30 y 50 líneas y deja el módulo compilable y verificable:

1. **Enumeraciones y errores:** Crear `ReportFormat`, `ColumnType`, `TextAlignment`, `PageSize`, `PageOrientation`, `OutputMode`, `ReportJobStatus` y `ReportErrorCode`.
2. **Entidades canónicas:** Crear `ReportColumn`, `EmbeddedAsset`, `ReportOptions`, `ReportDefinition`, `ReportFileResult` y `ReportJob`.
3. **Puertos del módulo:** Definir `QrCodeGenerator`, `ReportStorage`, `ReportDataBatchProvider`, `ReportRenderer` y `ReportJobRepository`.
4. **Validador y sanitizador (`ReportValidator`):** Implementar validación de definición, unicidad de claves, verificación básica de bytes PNG/JPG y sanitización de `file_name`.
5. **Renderizador `.csv` (`CsvReportRenderer`):** Implementar exportación RFC 4180, UTF-8 BOM opcional, protección contra inyección de fórmulas (`=`, `+`, `-`, `@`), manejo de `totals` y omisión segura de imágenes.
6. **Renderizador `.xlsx` (`XlsxReportRenderer`):** Implementar creación de hoja, cabecera, celdas tipadas, totales e incrustación de `EmbeddedAsset` (imágenes y QR vía `QrCodeGenerator`).
7. **Renderizador `.pdf` (`PdfReportRenderer`):** Implementar configuración de página (`A4`/`LETTER`, orientación), cabecera, tabla paginada, totales, grilla de `footer_assets` (firmas/QR) y numeración `Página X de Y`.
8. **Servicio síncrono (`ReportExportService`):** Orquestar validación, límite `max_sync_rows`, selección de `ReportRenderer`, entrega `BYTES` / `STORAGE` / `BOTH` y armado de `ReportFileResult`.
9. **Servicio asíncrono (`ReportJobService`):** Implementar `start_async_export`, procesamiento por lotes con `ReportDataBatchProvider`, actualización de progreso (`processed_rows`) y manejo de estados `PENDING` → `PROCESSING` → `COMPLETED`/`FAILED`.
10. **Adaptadores de plataforma:** Implementar `QrCodeGenerator` offline, `ReportStorage` (disco local o bucket) y adaptadores concretos de `.xlsx`/`.pdf` del stack elegido.

---

## 6. Criterios de Aceptación Verificables y Decisiones

### 6.1 Criterios de Aceptación (Checklist Booleano)

- [ ] `ReportValidator` rechaza una definición sin `title` o sin `columns` devolviendo `INVALID_DEFINITION` o `EMPTY_COLUMNS`.
- [ ] `CsvReportRenderer` genera UTF-8 con BOM cuando `csv_include_bom = true`, escapa comas/comillas/saltos de línea según RFC 4180 y antepone `'` a celdas que inician con `=`, `+`, `-` o `@`.
- [ ] `CsvReportRenderer` no vuelca bytes de imágenes y exporta el texto `qr_content` en columnas de tipo `QR`.
- [ ] `XlsxReportRenderer` genera un `.xlsx` válido con celdas numéricas/fecha tipadas, fila de totales e imágenes/QR incrustados sin conexión a internet.
- [ ] `PdfReportRenderer` genera un `.pdf` válido respetando `page_size` y `orientation`, con encabezados repetidos al cambiar de página, numeración `Página X de Y` e imágenes/firmas y QR generados offline.
- [ ] Un `EmbeddedAsset` de tipo `IMAGE` con bytes corruptos falla con `INVALID_IMAGE_BYTES` antes de generar el archivo.
- [ ] `export_sync` con `output_mode = BYTES` devuelve `content_bytes` y `storage_path = null`; con `output_mode = STORAGE` guarda vía `ReportStorage` y devuelve `storage_path`.
- [ ] `export_sync` falla con `ROW_LIMIT_EXCEEDED` cuando `rows.size` supera `max_sync_rows`.
- [ ] `ReportJobService` crea un `ReportJob` en estado `PENDING`, procesa lotes desde `ReportDataBatchProvider` actualizando `processed_rows` y finaliza en `COMPLETED` con `ReportFileResult` accesible en `ReportStorage`.
- [ ] Si falla el renderizado o el almacenamiento durante un `ReportJob`, el estado pasa a `FAILED` con `error_code` y `error_message` registrados.
- [ ] Los tres formatos (`.csv`, `.xlsx`, `.pdf`) y la generación de QR funcionan completamente sin acceso a red.

### 6.2 Decisiones Tomadas y Descartadas

- **Sí:** Contrato estructurado único (`ReportDefinition`) para los tres formatos. *Razón:* Permite exportar los mismos datos a CSV, XLSX o PDF cambiando solo `ReportOptions.format`.
- **Sí:** Soportar ejecución síncrona directa + `ReportJob` asíncrono por lotes. *Razón:* Cubre tanto constancias/tablas rápidas offline en móvil como exportaciones masivas en backend sin agotar memoria.
- **Sí:** Incrustar imágenes/firmas y QR offline en PDF y XLSX, y degradar limpiamente en CSV. *Razón:* Aprovecha cada formato según sus capacidades sin romper la exportación a texto plano.
- **Sí:** Protección contra CSV Injection (`=`, `+`, `-`, `@`) y UTF-8 BOM por defecto. *Razón:* Evita vulnerabilidades de seguridad y problemas de tildes/ñ en Excel.
- **No:** Plantillas HTML/CSS libres renderizadas con navegador headless. *Razón:* Pesado, difícil de ejecutar offline en móvil y frágil para tablas paginadas.

### 6.3 Riesgos Identificados

| Riesgo | Mitigación |
| :--- | :--- |
| Agotamiento de memoria al generar `.xlsx` o `.pdf` con decenas de miles de filas. | Imponer límite `max_sync_rows` en modo síncrono y usar `ReportJob` + `ReportDataBatchProvider` con escritura en streaming (`SXSSFWorkbook` en Java). |
| Imágenes/firmas muy pesadas inflando el tamaño del PDF o XLSX. | Validar tamaño máximo permitido en `ReportValidator` y redimensionar al ancho/alto objetivo (`width_px` / `height_px`) en el renderizador. |
| Licencias restrictivas (AGPL) en librerías PDF/XLSX para licitaciones. | Elegir librerías con licencia permisiva (MIT, Apache 2.0, LGPL/MPL) y verificarlas en la auditoría SCA antes de adoptarlas. |

### 6.4 Qué **NO** está en esta spec (Refuerzo)

- Consultas a base de datos o lógica de cálculo propia de un rubro.
- Diseñador visual de reportes o renderizado de HTML/CSS arbitrario.
- Firma digital criptográfica de PDFs ni impresión térmica ESC/POS (`05-core-docs-hardware`).
- Envío de reportes por correo/mensajería o gráficos estadísticos complejos.
