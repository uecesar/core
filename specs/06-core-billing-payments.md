# SPEC 06 — Core Billing & Payments (`core-billing-payments`)

> **Status:** Draft
> **Depends on:** Ninguna
> **Date:** 2026-12-20
> **Objective:** Proveer un libro mayor genérico agnóstico al rubro (cargos, abonos, saldo y estados de cuenta con montos exactos en unidades menores) y contratos *Adapter* intercambiables para Perú: consulta DNI (`RENIEC`), consulta RUC (`SUNAT`), emisión de comprobantes electrónicos (`OSE`/`PSE` UBL 2.1 + `CDR`) y pasarelas de pago (`Culqi`, `Niubiz`, `Yape`/`Plin`).

---

## 1. Objetivo

Definir el contrato lógico, el modelo de datos canónico (`LedgerAccount`, `LedgerEntry`, `AccountStatement`, `PaymentRequest`, `PaymentResult`, `ElectronicInvoice`, `TaxpayerRecord`, `CitizenRecord`), los puertos desacoplados y las reglas deterministas del módulo financiero base: contabilidad de movimientos (cargos y abonos inmutables), cálculo exacto de saldos y estados de cuenta en enteros (unidades menores / céntimos) y adaptadores intercambiables para servicios externos peruanos (`RENIEC`, `SUNAT`, `OSE`/`PSE`, `Culqi`, `Niubiz`, `Yape`/`Plin`) sin acoplar el dominio a ningún proveedor.

---

## 2. Alcance y Fuera de alcance (`Out of Scope`)

### En alcance (`In`)

- **Libro mayor genérico (*append-only*):**
  - Cuentas lógicas (`LedgerAccount`) con moneda ISO 4217 (`PEN`, `USD`).
  - Asientos de cargo (`DEBIT`) y abono (`CREDIT`) inmutables (`LedgerEntry`) con referencia externa, clave de idempotencia y saldo resultante determinista.
  - Emisión de estado de cuenta (`AccountStatement`) por rango de fechas con saldo inicial, movimientos y saldo final.
- **Consulta de identidad fiscal y personal (Perú):**
  - Contrato `IdentityDirectoryPort` para consulta de DNI (`RENIEC`) y RUC (`SUNAT`) con caché local opcional para degradación elegante offline.
- **Facturación electrónica (Perú — `SUNAT`/`OSE`/`PSE`):**
  - Modelo canónico `ElectronicInvoice` (Factura `01`, Boleta `03`, Nota de Crédito `07`, Nota de Débito `08`) con desglose de impuestos (IGV/exonerado/inafecto).
  - Contrato `ElectronicInvoicePort` para envío (`send`), consulta de estado `CDR` (`consult_status`) y persistencia de `cdr_code`, `cdr_description`, `xml_hash` y `cdr_zip_bytes`.
- **Pasarelas de pago (Perú):**
  - Contrato único `PaymentGatewayPort` para cobro directo (`charge`), reembolso (`refund`) y verificación de monto autorizado frente al solicitado.
  - Reglas de conversión exacta entre unidades menores internas (`int64` céntimos) y el formato exigido por cada adaptador (`Culqi`, `Niubiz`, `Yape`/`Plin`).
- **Aritmética monetaria exacta:**
  - Prohibición de coma flotante (`float`/`double`) en saldos, cargos, abonos e impuestos; todos los montos internos usan `int64` en céntimos o `decimal` exacto con redondeo bancario/estándar `HALF_UP`.

### Fuera de alcance (`Out of Scope`)

- Reglas de negocio, planes tarifarios, cuotas o conceptos de cobro propios de un rubro específico.
- Pantallas de checkout, formularios de tarjeta, renderizado de QR de billetera digital o vistas de estado de cuenta.
- Almacenamiento de números de tarjeta (PAN), CVV o cumplimiento PCI-DSS directo (siempre tokenizados en la pasarela).
- Generación de PDFs representativos o impresión térmica de tickets (`05-core-docs-hardware`).
- Scripts DDL físicos (`04-core-database`) o sincronización en red (`03-core-offline-sync`).
- Gestión de credenciales/secretos API (se inyectan por variables de entorno o Vault según `ARCHITECTURE.md`).

---

## 3. Modelo de Datos Canónico y Puertos

> **Convenciones:** Se usan únicamente tipos neutros (`string`, `uuid`, `int32`, `int64`, `decimal`, `boolean`, `timestamp_utc`, `enum`, `json`, `bytes`, `list<T>`, `map<K,V>`). Los campos con `?` son opcionales/nulables. Todos los montos `*_cents` están expresados en unidades menores (`int64`: `S/ 100.00` = `10000`).

### 3.1 Enumeraciones

```text
enum CurrencyCode          = PEN | USD
enum LedgerEntryType       = DEBIT | CREDIT
enum LedgerAccountStatus   = ACTIVE | FROZEN | CLOSED
enum PaymentMethodKind     = CARD | YAPE | PLIN | BANK_TRANSFER | CASH | QR_WALLET
enum PaymentStatus         = PENDING | REQUIRES_ACTION | CAPTURED | FAILED | REFUNDED
enum InvoiceDocType        = FACTURA | BOLETA | CREDIT_NOTE | DEBIT_NOTE      // Códigos SUNAT: 01, 03, 07, 08
enum IdentityDocCode       = DNI | RUC | CE | PASSPORT | OTHER                 // Catálogo SUNAT: 1, 6, 4, 7, 0
enum TaxAffectationType    = GRAVADO | EXONERADO | INAFECTO | GRATUITO         // Ej. Catálogo 07: 10, 20, 30
enum InvoiceStatus         = DRAFT | SUBMITTED | ACCEPTED | ACCEPTED_WITH_NOTES | REJECTED | EXCEPTION | PENDING_CDR
enum BillingErrorCode      = INVALID_AMOUNT |
                             CURRENCY_MISMATCH |
                             ACCOUNT_NOT_FOUND |
                             ACCOUNT_FROZEN |
                             ACCOUNT_CLOSED |
                             DUPLICATE_ENTRY |
                             AMOUNT_MISMATCH |
                             PAYMENT_DECLINED |
                             PAYMENT_REQUIRES_ACTION |
                             GATEWAY_UNAVAILABLE |
                             DOCUMENT_NOT_FOUND |
                             INVALID_DNI_FORMAT |
                             INVALID_RUC_FORMAT |
                             PROVIDER_UNAVAILABLE |
                             INVOICE_REJECTED |
                             INVOICE_PENDING_CDR |
                             INVALID_TAX_CALCULATION
```

### 3.2 Entidades y DTOs Canónicos

```text
entity LedgerAccount {
  id:                       uuid
  owner_ref_id:             string          // Referencia externa agnóstica
  currency:                 CurrencyCode
  status:                   LedgerAccountStatus
  balance_cents:            int64           // Créditos - Débitos (caché consistente con asientos)
  created_at_utc:           timestamp_utc
  updated_at_utc:           timestamp_utc
}

entity LedgerEntry {
  id:                       uuid
  account_id:               uuid
  idempotency_key:          string          // Único global para evitar doble cargo/abono
  entry_type:               LedgerEntryType // DEBIT (cargo) | CREDIT (abono)
  amount_cents:             int64           // Siempre > 0
  currency:                 CurrencyCode
  concept_code:             string          // Código lógico (ej. "CHARGE", "PAYMENT", "REVERSAL")
  description:              string
  external_ref_id:          string?         // ID de pago, comprobante o ajuste
  reversal_of_entry_id:     uuid?           // Si corrige un asiento previo (nunca UPDATE/DELETE)
  balance_after_cents:      int64
  occurred_at_utc:          timestamp_utc
  created_at_utc:           timestamp_utc
}

dto AccountStatement {
  account_id:               uuid
  currency:                 CurrencyCode
  from_utc:                 timestamp_utc
  to_utc:                   timestamp_utc
  opening_balance_cents:    int64
  total_debits_cents:       int64
  total_credits_cents:      int64
  closing_balance_cents:    int64
  entries:                  list<LedgerEntry>
}

dto CitizenRecord {
  dni:                      string          // 8 dígitos numéricos
  first_names:              string
  last_name_paternal:       string
  last_name_maternal:       string
  full_name:                string
  verification_digit:       string?
  source_provider:          string
  fetched_at_utc:           timestamp_utc
}

dto TaxpayerRecord {
  ruc:                      string          // 11 dígitos numéricos
  legal_name:               string
  trade_name:               string?
  status:                   string          // Ej. "ACTIVO", "BAJA"
  condition:                string          // Ej. "HABIDO", "NO HABIDO"
  address:                  string?
  ubigeo:                   string?
  department:               string?
  province:                 string?
  district:                 string?
  source_provider:          string
  fetched_at_utc:           timestamp_utc
}

dto PaymentRequest {
  idempotency_key:          string
  purchase_number:          string          // Identificador único de orden (máximo 12 caracteres alfanuméricos)
  account_id:               uuid?
  amount_cents:             int64           // Siempre > 0
  currency:                 CurrencyCode
  method:                   PaymentMethodKind
  source_token:             string          // Token opaco de tarjeta o billetera (nunca PAN/CVV)
  customer_email:           string?
  description:              string?
  metadata:                 map<string, string>
}

dto PaymentResult {
  provider_name:            string
  provider_transaction_id:  string
  purchase_number:          string
  status:                   PaymentStatus
  authorized_amount_cents:  int64
  currency:                 CurrencyCode
  action_code:              string?         // Ej. "REVIEW" cuando requiere 3DS
  action_url:               string?
  message:                  string?
  processed_at_utc:         timestamp_utc
}

dto InvoiceItem {
  code:                     string?
  description:              string
  unit_code:                string          // Catálogo SUNAT (ej. "NIU", "ZZ")
  quantity:                 decimal
  unit_value_cents:         int64           // Valor unitario sin IGV
  unit_price_cents:         int64           // Precio unitario con IGV
  affectation:              TaxAffectationType
  tax_rate_percent:         decimal         // Ej. 18.00
  line_subtotal_cents:      int64
  line_tax_cents:           int64
  line_total_cents:         int64
}

dto ElectronicInvoice {
  id:                       uuid
  doc_type:                 InvoiceDocType
  series:                   string          // Ej. "F001", "B001"
  correlative:              int64
  currency:                 CurrencyCode
  issue_date_utc:           timestamp_utc
  issuer_ruc:               string
  issuer_legal_name:        string
  customer_doc_type:        IdentityDocCode
  customer_doc_number:      string
  customer_legal_name:      string
  reference_doc_type:       InvoiceDocType? // Requerido en Notas de Crédito/Débito
  reference_series:         string?
  reference_correlative:    int64?
  subtotal_cents:           int64
  tax_total_cents:          int64
  grand_total_cents:        int64
  items:                    list<InvoiceItem>
}

dto InvoiceDispatchResult {
  invoice_id:               uuid
  status:                   InvoiceStatus
  provider_name:            string
  xml_hash:                 string?
  cdr_code:                 string?
  cdr_description:          string?
  cdr_notes:                list<string>
  cdr_zip_bytes:            bytes?
  processed_at_utc:         timestamp_utc
}
```

### 3.3 Puertos (Interfaces desacopladas)

```text
port LedgerRepository {
  get_account(account_id: uuid):                                    LedgerAccount?
  find_entry_by_idempotency(idempotency_key: string):               LedgerEntry?
  append_entry_and_update_balance(entry: LedgerEntry,
                                  new_balance_cents: int64):        Result<LedgerEntry, BillingErrorCode>
  list_entries(account_id: uuid, from_utc: timestamp_utc,
               to_utc: timestamp_utc):                              list<LedgerEntry>
  balance_before(account_id: uuid, before_utc: timestamp_utc):      int64
}

port IdentityDirectoryPort {
  lookup_dni(dni: string):                                          Result<CitizenRecord, BillingErrorCode>
  lookup_ruc(ruc: string):                                          Result<TaxpayerRecord, BillingErrorCode>
}

port PaymentGatewayPort {
  provider_name():                                                  string
  charge(request: PaymentRequest):                                  Result<PaymentResult, BillingErrorCode>
  refund(provider_transaction_id: string,
         amount_cents: int64,
         currency: CurrencyCode,
         idempotency_key: string):                                  Result<PaymentResult, BillingErrorCode>
}

port ElectronicInvoicePort {
  provider_name():                                                  string
  send(invoice: ElectronicInvoice):                                 Result<InvoiceDispatchResult, BillingErrorCode>
  consult_cdr(issuer_ruc: string,
              doc_type: InvoiceDocType,
              series: string,
              correlative: int64):                                  Result<InvoiceDispatchResult, BillingErrorCode>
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

### 4.1 Reglas del Libro Mayor (`LedgerService`)

1. **Inmutabilidad (*append-only*):** Nunca se edita ni elimina un `LedgerEntry`. Cualquier corrección se registra como un asiento inverso referenciando `reversal_of_entry_id`.
2. **Validaciones previas al registro:**
   - Si la cuenta no existe → `ACCOUNT_NOT_FOUND`.
   - Si `account.status == FROZEN` → `ACCOUNT_FROZEN` (bloquea nuevos `DEBIT` y `CREDIT`; solo permite consultas y `build_statement`).
   - Si `account.status == CLOSED` → `ACCOUNT_CLOSED`.
   - Si `amount_cents <= 0` → `INVALID_AMOUNT`.
   - Si `entry.currency != account.currency` → `CURRENCY_MISMATCH`.
3. **Idempotencia:** si `find_entry_by_idempotency(idempotency_key)` encuentra un asiento existente, devolver ese asiento sin alterar el saldo (`DUPLICATE_ENTRY` opcional según configuración).
4. **Cálculo de saldo:**
   - `CREDIT` (abono): `balance_after_cents = account.balance_cents + amount_cents`.
   - `DEBIT` (cargo): `balance_after_cents = account.balance_cents - amount_cents`.
5. **Estado de cuenta (`build_statement`):**
   - `opening_balance_cents = balance_before(account_id, from_utc)`.
   - `closing_balance_cents = opening_balance_cents + total_credits_cents - total_debits_cents`.

### 4.2 Validación Local de DNI y RUC (sin red)

1. **DNI (`lookup_dni`):** exigir exactamente 8 dígitos numéricos (`^[0-9]{8}$`); si no cumple, devolver `INVALID_DNI_FORMAT` antes de invocar al proveedor externo.
2. **RUC (`lookup_ruc`):**
   - Exigir 11 dígitos numéricos (`^[0-9]{11}$`) y prefijo válido (`10`, `15`, `16`, `17`, `20`).
   - Validar el dígito verificador (posición 10, base 0) con módulo 11 y pesos `[5, 4, 3, 2, 7, 6, 5, 4, 3, 2]`:
     - `resto = sum mod 11`
     - `verificador = 11 - resto`; si `10` → `0`, si `11` → `1`.
   - Si no coincide, devolver `INVALID_RUC_FORMAT` sin consumir cuota del proveedor.

### 4.3 Validación de Pago, Reembolso e Integridad de Monto

1. Validar `amount_cents > 0`, `purchase_number` no vacío (≤ 12 caracteres) y `source_token` no vacío antes de invocar `PaymentGatewayPort.charge`.
2. **Verificación obligatoria post-autorización:**
   - Comparar `result.authorized_amount_cents == request.amount_cents` y `result.currency == request.currency`.
   - Si no coinciden, devolver `AMOUNT_MISMATCH` y **no** registrar el abono en el libro mayor.
3. Si el resultado es `CAPTURED`, registrar el asiento `CREDIT` en el libro mayor usando la misma `idempotency_key` para evitar doble abono.
4. Si el resultado es `REQUIRES_ACTION` (ej. desafío 3DS), no abonar aún y propagar `action_code`/`action_url`.
5. **Reembolso (`refund`):** validar `amount_cents > 0`, invocar `PaymentGatewayPort.refund(...)` con `idempotency_key` propia y, si devuelve `REFUNDED`, registrar el asiento inverso `DEBIT` en el libro mayor referenciando el asiento original en `reversal_of_entry_id`.

### 4.4 Validación de Facturación Electrónica (`SUNAT`/`OSE`/`PSE`)

1. Validar consistencia aritmética de cada `InvoiceItem` y de la cabecera:
   - `line_total_cents == line_subtotal_cents + line_tax_cents`.
   - Si `affectation` es `EXONERADO`, `INAFECTO` o `GRATUITO`, exigir `line_tax_cents == 0`.
   - `subtotal_cents == sum(line_subtotal_cents)`, `tax_total_cents == sum(line_tax_cents)` y `grand_total_cents == subtotal_cents + tax_total_cents`.
   - Si hay discrepancia, devolver `INVALID_TAX_CALCULATION` antes de enviar.
2. Validar consistencia de tipo de comprobante:
   - `FACTURA` (`01`) exige `customer_doc_type == RUC` (11 dígitos válidos).
   - `CREDIT_NOTE` (`07`) y `DEBIT_NOTE` (`08`) exigen `reference_doc_type`, `reference_series` y `reference_correlative`.
3. Si `send()` falla por *timeout* o error de red sin respuesta definitiva, marcar estado `PENDING_CDR` (nunca emitir nuevo correlativo) y recuperar el estado real posteriormente con `consult_cdr(...)`.

### 4.5 Notas de Plataforma y Adaptadores Perú (Revisadas con Context7 MCP)

> **Nota:** Las siguientes reglas de adaptación fueron verificadas contra la documentación oficial vigente mediante Context7 MCP (`apidocs.culqi.com`, `desarrolladores.niubiz.com.pe` y `thegreenter/greenter`).

- **Adaptador `Culqi` (`POST /v2/charges`):**
  - Espera `amount` como **entero en céntimos** (`100..9999900`, ej. `S/ 100.00` → `10000`), coincidiendo directamente con `amount_cents` del core.
  - `currency_code`: `"PEN"` o `"USD"`.
  - `source_id`: identificador de 25 caracteres (`tkn_*` tarjeta, `ype_*` Yape, `crd_*` recurrencia).
  - Mapear `action_code == "REVIEW"` (respuesta HTTP `200` de desafío 3DS) al estado `PaymentStatus.REQUIRES_ACTION`.
  - Enviar `x-culqi-rsa-id` cuando el comercio habilite cifrado RSA del payload.
- **Adaptador `Niubiz` (`POST /api.authorization/v3/authorization/ecommerce/{merchantId}`):**
  - **Diferencia crítica:** espera `order.amount` como **decimal con 2 decimales** (`####.##`, ej. `1000.00`), **no** entero en céntimos; el adaptador debe convertir `amount_cents / 100.00` de forma exacta sin `float`/`double`.
  - `order.purchaseNumber`: máximo 12 caracteres, único por intento de autorización.
  - `order.tokenId`: token de tarjeta o `YAPE_TRX_TOKEN` (32 caracteres).
  - Siguiendo la buena práctica oficial de Niubiz, validar siempre que el monto autorizado devuelto coincida exactamente con el enviado (`AMOUNT_MISMATCH`).
- **Adaptador `SUNAT` / `OSE` / `PSE` (referencia `Greenter` UBL 2.1):**
  - Mapeo de códigos SUNAT: `FACTURA` → `"01"`, `BOLETA` → `"03"`, `CREDIT_NOTE` → `"07"`, `DEBIT_NOTE` → `"08"`; documento cliente: `DNI` → `"1"`, `RUC` → `"6"`, `CE` → `"4"`, `PASSPORT` → `"7"`.
  - `affectation`: `GRAVADO` → `"10"`, `EXONERADO` → `"20"`, `INAFECTO` → `"30"`.
  - Conservar el hash del XML firmado (`xml_hash`), el código/descripción/notas del `CdrResponse` y el ZIP crudo (`cdr_zip_bytes`).
  - Usar `consult_cdr` (`getStatusCdr(ruc, tipo, serie, numero)`) para resolver comprobantes en `PENDING_CDR` sin duplicar correlativos.
- **Seguridad y Secretos:**
  - Llaves privadas de pasarelas (`sk_live_*`), credenciales SOL, certificados `.pfx`/`.pem` y tokens de `RENIEC`/`SUNAT` nunca se embeben en clientes móviles ni en Git; residen únicamente en el backend (env vars / Vault).

---

## 5. Plan de Implementación Ordenado

> **Regla obligatoria por paso (`/context7-mcp`):** Para cada paso de implementación, se debe analizar con `/context7-mcp` (verificando documentación oficial vigente de las librerías, frameworks, SDKs o APIs involucradas) y aplicar sus mejoras sugeridas antes de pasar al siguiente paso.

Cada paso ocupa entre 30 y 50 líneas y deja el módulo compilable y verificable:

1. **Enumeraciones y modelos de libro mayor:** Crear `CurrencyCode`, `LedgerEntryType`, `LedgerAccountStatus`, `BillingErrorCode`, `LedgerAccount`, `LedgerEntry` y `AccountStatement`.
2. **Modelos de pagos, identidad y facturación:** Crear `PaymentMethodKind`, `PaymentStatus`, `InvoiceDocType`, `IdentityDocCode`, `TaxAffectationType`, `InvoiceStatus`, `CitizenRecord`, `TaxpayerRecord`, `PaymentRequest`, `PaymentResult`, `InvoiceItem`, `ElectronicInvoice` e `InvoiceDispatchResult`.
3. **Puertos del módulo:** Definir `LedgerRepository`, `IdentityDirectoryPort`, `PaymentGatewayPort`, `ElectronicInvoicePort`, `Clock` e `IdGenerator`.
4. **Validadores locales puros:** Implementar validación de DNI (8 dígitos), RUC (11 dígitos + módulo 11) y consistencia aritmética de `ElectronicInvoice` (`grand_total_cents`).
5. **Servicio `LedgerService`:** Implementar registro idempotente de `DEBIT`/`CREDIT`, cálculo de `balance_after_cents`, validación de moneda/estado y construcción de `AccountStatement`.
6. **Servicio `PaymentService`:** Invocar `PaymentGatewayPort.charge`, verificar `authorized_amount_cents == request.amount_cents`, manejar `REQUIRES_ACTION` y abonar en `LedgerService` tras confirmación.
7. **Servicio `ElectronicInvoiceService`:** Validar reglas UBL (`FACTURA` con RUC, notas con referencia), enviar vía `ElectronicInvoicePort`, marcar `PENDING_CDR` ante *timeout* y recuperar vía `consult_cdr`.
8. **Implementaciones en memoria (tests):** Crear `InMemoryLedgerRepository`, `FakePaymentGateway`, `FakeIdentityDirectory` y `FakeElectronicInvoiceProvider`.
9. **Adaptadores Perú (Backend):** Implementar adaptadores `Culqi` (céntimos), `Niubiz` (decimal 2 dígitos), `RENIEC`/`SUNAT` y `OSE`/`PSE` (UBL 2.1 + `CDR`) sin exponer credenciales al cliente.

---

## 6. Criterios de Aceptación Verificables y Decisiones

### 6.1 Criterios de Aceptación (Checklist Booleano)

- [ ] Todos los montos monetarios del dominio usan `int64` en unidades menores (`*_cents`) o `decimal` exacto; cero uso de `float`/`double`.
- [ ] `LedgerService` impide modificar o eliminar asientos existentes y solo corrige mediante asiento inverso (`reversal_of_entry_id`).
- [ ] `LedgerService` garantiza idempotencia por `idempotency_key`, rechaza `amount_cents <= 0` (`INVALID_AMOUNT`), bloquea movimientos en cuentas `FROZEN` (`ACCOUNT_FROZEN`) o `CLOSED` (`ACCOUNT_CLOSED`) y valida coincidencia de moneda (`CURRENCY_MISMATCH`).
- [ ] `AccountStatement` cumple exactamente `closing_balance_cents == opening_balance_cents + total_credits_cents - total_debits_cents`.
- [ ] El validador local rechaza DNIs distintos de 8 dígitos (`INVALID_DNI_FORMAT`) y RUCs con dígito verificador módulo 11 inválido (`INVALID_RUC_FORMAT`) sin llamar al proveedor externo.
- [ ] `PaymentService` rechaza con `AMOUNT_MISMATCH` y no abona si `authorized_amount_cents != request.amount_cents` o cambia la moneda.
- [ ] `PaymentService` trata `REQUIRES_ACTION` (3DS) sin abonar hasta recibir confirmación final, y al confirmar un `refund` registra el asiento inverso `DEBIT` con `reversal_of_entry_id`.
- [ ] `ElectronicInvoiceService` exige `RUC` en `FACTURA` (`01`), documento de referencia en notas (`07`/`08`), `line_tax_cents == 0` en ítems exonerados/inafectos/gratuitos y consistencia aritmética exacta de subtotal, impuestos y total (`INVALID_TAX_CALCULATION`).
- [ ] Ante *timeout* en envío de comprobante, se conserva el mismo correlativo con estado `PENDING_CDR` y se resuelve mediante `consult_cdr`.
- [ ] Los adaptadores `Culqi` y `Niubiz` son intercambiables bajo `PaymentGatewayPort` ocultando la diferencia entre `amount` en céntimos y `amount` decimal.
- [ ] No existe ninguna referencia a términos de un rubro específico ni a SDKs concretos dentro de las secciones 1–3 y 4.1–4.4.

### 6.2 Decisiones Tomadas y Descartadas

- **Sí:** Representar montos internos como `int64` en céntimos (`*_cents`). *Razón:* Elimina errores de punto flotante y coincide de forma nativa con `Culqi`, dejando la conversión decimal encapsulada en el adaptador `Niubiz`.
- **Sí:** Verificar `authorized_amount_cents == request.amount_cents` después de cada autorización. *Razón:* Recomendación explícita en la documentación oficial de Niubiz verificada con Context7 MCP.
- **Sí:** Usar `consult_cdr` para comprobantes en estado `PENDING_CDR`. *Razón:* Evita duplicar correlativos SUNAT cuando ocurre un corte de red durante el envío (patrón verificado en `Greenter`).
- **Sí:** Validar DNI y RUC (módulo 11) localmente antes de consultar proveedores externos. *Razón:* Reduce latencia, errores y consumo innecesario de cuota API.
- **No:** Captura diferida ni anulación (`void`) separada en `PaymentGatewayPort`. *Razón:* Mantener el contrato simple con `charge` (captura inmediata) + `refund` cubre de forma uniforme a `Culqi`, `Niubiz` y `Yape`/`Plin`.
- **No:** Almacenar PAN/CVV o llaves privadas de pasarelas/SOL en clientes móviles. *Razón:* Riesgo crítico de seguridad y cumplimiento PCI-DSS.
- **No:** Editar o borrar registros de `LedgerEntry`. *Razón:* Compromete la auditabilidad y la reconciliación contable.

### 6.3 Riesgos Identificados

| Riesgo | Mitigación |
| :--- | :--- |
| Confusión de unidades monetarias entre Culqi (céntimos enteros) y Niubiz (decimal `####.##`). | Centralizar `amount_cents: int64` en el core y validar cada adaptador con pruebas unitarias de conversión exacta. |
| Doble cobro o doble abono por reintento de red. | Exigir `idempotency_key` única en `PaymentRequest` y `LedgerEntry`. |
| Duplicación de correlativo SUNAT tras un *timeout*. | Persistir estado `PENDING_CDR` y consultar `consult_cdr` antes de reintentar o emitir otro documento. |
| Desafío 3DS tratado erróneamente como pago exitoso. | Mapear `action_code == "REVIEW"` a `REQUIRES_ACTION` sin registrar abono en el libro mayor. |

### 6.4 Qué **NO** está en esta spec (Refuerzo)

- Lógica de cobro o conceptos propios de un rubro específico.
- Pantallas de checkout, formularios de pago o renderizado de estados de cuenta.
- Generación de PDF o impresión térmica (`05-core-docs-hardware`).
- Scripts DDL físicos (`04-core-database`).
