# SPEC 07 — Core Geo (`core-geo`)

> **Status:** Draft
> **Depends on:** Ninguna
> **Date:** 2026-12-20
> **Objective:** Proveer primitivas espaciales agnósticas de costo operativo \$0 (puntos, *bounding box* + Haversine, polilíneas), secuencias direccionales estrictas compatibles con GTFS (`stop_sequence` ida/vuelta) y búsqueda híbrida local-primero con respaldo de geocoder externo opcional.

---

## 1. Objetivo

Definir el contrato lógico, el modelo de datos canónico (`GeoPoint`, `GeoBounds`, `GeoPolyline`, `NearestPointResult`, `GeoStop`, `GeoRoute`, `GeoSearchResult`), los puertos desacoplados y los algoritmos deterministas para operar coordenadas geográficas, calcular distancias, búsquedas por radio (*bounding box* + Haversine) y proyecciones sobre polilíneas, validar secuencias direccionales estrictas compatibles con GTFS (`direction_id` y `stop_sequence`) y ejecutar búsqueda híbrida local-primero con *fallback* externo opcional sin depender de APIs cloud de cobro por petición.

---

## 2. Alcance y Fuera de alcance (`Out of Scope`)

### En alcance (`In`)

- **Primitivas espaciales base:**
  - Validación de coordenadas WGS84 (`latitude` en `[-90, 90]`, `longitude` en `[-180, 180]`) y rectángulos delimitadores (`GeoBounds`).
  - Cálculo exacto de distancia superficial (`Haversine`, en metros) y *bounding box* rápido para prefiltrado espacial.
  - Representación de polilíneas ordenadas (`GeoPolyline`), cálculo de longitud total y proyección al punto más cercano sobre sus segmentos (`NearestPointResult`).
- **Secuencias direccionales compatibles con GTFS:**
  - Paradas (`GeoStop`) y rutas (`GeoRoute`) con `direction_id` (`0` = ida / `OUTBOUND`, `1` = vuelta / `INBOUND`) y `stop_sequence` estrictamente creciente.
  - Validación determinista de integridad de secuencia (sin duplicados ni saltos negativos).
- **Búsqueda híbrida de lugares (`GeoSearchService`):**
  - Estrategia **local-primero** contra el índice local de texto completo (offline, costo \$0).
  - *Fallback* opcional a geocoder externo gratuito/auto-hospedable o geocoder nativo del sistema operativo cuando el índice local no alcanza el mínimo de resultados y hay conectividad.
- **Costo operativo \$0:**
  - Prohibición de acoplar el core a SDKs o APIs cloud con facturación por petición para mapas base o búsquedas básicas.

### Fuera de alcance (`Out of Scope`)

- Cálculo de tráfico en tiempo real, enrutamiento giro a giro (*turn-by-turn*) o matrices de tiempo dependientes de APIs comerciales.
- Geocercas complejas con polígonos multiparte o análisis topológico avanzado.
- Componentes de interfaz visual de mapas, pines personalizados, gestos o pantallas de navegación.
- Descarga automática o actualización en segundo plano de paquetes regionales de mapas offline (se consumen como fuente local vía configuración).
- Lógica propia de un rubro específico (flotas, entregas, catastros, turismo, etc.).
- Scripts DDL específicos de motor (`04-core-database`).

---

## 3. Modelo de Datos Canónico y Puertos

> **Convenciones:** Se usan únicamente tipos neutros (`string`, `uuid`, `int32`, `int64`, `decimal`, `boolean`, `timestamp_utc`, `enum`, `json`, `list<T>`). Los campos con `?` son opcionales/nulables. Todas las coordenadas usan sistema `WGS84` (grados decimales).

### 3.1 Enumeraciones

```text
enum RouteDirection    = OUTBOUND | INBOUND         // Compatible GTFS: 0 | 1
enum GeoSearchSource   = LOCAL_INDEX | EXTERNAL_GEOCODER | NATIVE_GEOCODER
enum GeoErrorCode      = INVALID_COORDINATE |
                         INVALID_RADIUS |
                         INVALID_BOUNDS |
                         EMPTY_POLYLINE |
                         INVALID_STOP_SEQUENCE |
                         DUPLICATE_STOP_SEQUENCE |
                         SEARCH_QUERY_EMPTY |
                         EXTERNAL_GEOCODER_UNAVAILABLE |
                         STORAGE_ERROR
```

### 3.2 Entidades y DTOs Canónicos

```text
dto GeoPoint {
  latitude:              decimal         // Rango [-90.0, 90.0]
  longitude:             decimal         // Rango [-180.0, 180.0]
}

dto GeoBounds {
  min_lat:               decimal         // Sur (debe cumplir min_lat <= max_lat)
  min_lon:               decimal         // Oeste (debe cumplir min_lon <= max_lon)
  max_lat:               decimal         // Norte
  max_lon:               decimal         // Este
}

dto GeoPolyline {
  id:                    string
  points:                list<GeoPoint>  // Mínimo 2 puntos válidos para trazado
}

dto NearestPointResult {
  point:                 GeoPoint        // Punto proyectado sobre el segmento más cercano
  distance_meters:       decimal         // Distancia Haversine desde el punto consultado
  segment_index:         int32           // Índice base 0 del segmento (points[i] -> points[i+1])
}

entity GeoStop {
  stop_id:               string          // Compatible GTFS stop_id
  name:                  string
  normalized_name:       string          // Minúsculas sin diacríticos para búsqueda
  location:              GeoPoint
  zone_code:             string?
  metadata:              json?
}

entity GeoRouteStop {
  route_id:              string          // Compatible GTFS route_id / trip_id
  direction:             RouteDirection  // OUTBOUND (0) | INBOUND (1)
  stop_sequence:         int32           // Entero >= 1, estrictamente creciente por (route_id, direction)
  stop_id:               string
  distance_from_start_m: decimal?        // shape_dist_traveled en metros
}

entity GeoRoute {
  route_id:              string
  short_name:            string
  long_name:             string?
  direction:             RouteDirection
  ordered_stops:         list<GeoRouteStop>
  polyline:              GeoPolyline?
}

dto GeoSearchQuery {
  text:                  string
  limit:                 int32           // Default: 15 (rango 1..50)
  center_bias:           GeoPoint?       // Sesgo opcional de proximidad
  bounds:                GeoBounds?      // Filtro rectangular opcional
  country_code:          string?         // ISO 3166-1 alfa-2 (ej. "PE")
  lang:                  string?         // Ej. "es"
  min_local_results:     int32           // Default: 3 (umbral antes de activar fallback externo)
  allow_external:        boolean         // Default: true
}

dto GeoSearchResult {
  place_id:              string
  name:                  string
  normalized_name:       string          // Minúsculas sin diacríticos para deduplicación determinista
  subtitle:              string?         // Distrito / ciudad / región
  location:              GeoPoint
  source:                GeoSearchSource
  score:                 decimal         // Normalizado en [0.0, 1.0]: mayor = mejor coincidencia
  distance_meters:       decimal?        // Calculado si center_bias != null
}
```

### 3.3 Puertos (Interfaces desacopladas)

```text
port GeoSpatialIndexPort {
  find_stops_in_bounds(bounds: GeoBounds, limit: int32):            list<GeoStop>
  save_stop(stop: GeoStop):                                         Result<void, GeoErrorCode>
  save_route(route: GeoRoute):                                      Result<void, GeoErrorCode>
  get_route(route_id: string, direction: RouteDirection):           GeoRoute?
}

port LocalGeoSearchPort {
  // Índice local de texto completo (offline, costo $0).
  search_local(query: GeoSearchQuery):                              list<GeoSearchResult>
}

port ExternalGeocoderPort {
  // Respaldo externo gratuito/auto-hospedable o geocoder nativo del sistema operativo.
  is_available():                                                   boolean
  search_external(query: GeoSearchQuery):                           Result<list<GeoSearchResult>, GeoErrorCode>
}
```

---

## 4. Reglas de Negocio, Algoritmos Deterministas y Notas de Plataforma

### 4.1 Validación WGS84, `GeoBounds` y Distancia `Haversine`

1. Validar `GeoPoint`: `-90.0 <= latitude <= 90.0` y `-180.0 <= longitude <= 180.0` (`INVALID_COORDINATE`).
2. Validar `GeoBounds`: ambos extremos `(min_lat, min_lon)` y `(max_lat, max_lon)` deben ser coordenadas válidas y cumplir `min_lat <= max_lat` y `min_lon <= max_lon`; si no, devolver `INVALID_BOUNDS`.
3. Radio terrestre medio `R = 6371000.0` metros.
4. Fórmula Haversine entre `p1` y `p2` (en radianes):
   - `dLat = rad(p2.lat - p1.lat)`, `dLon = rad(p2.lon - p1.lon)`
   - `a = sin²(dLat / 2) + cos(rad(p1.lat)) * cos(rad(p2.lat)) * sin²(dLon / 2)`
   - `c = 2 * atan2(sqrt(a), sqrt(1 - a))`
   - `distance_m = R * c`

### 4.2 Búsqueda por Radio (*Bounding Box* + Haversine)

1. Validar `radius_meters > 0` (`INVALID_RADIUS`).
2. **Paso 1 — Prefiltro *Bounding Box*:**
   - `delta_lat = (radius_meters / 6371000.0) * (180.0 / PI)`
   - `cos_lat = max(abs(cos(rad(center.lat))), 0.0001)` (evita división por cero en polos)
   - `delta_lon = delta_lat / cos_lat`
   - `bounds = (center.lat - delta_lat, center.lon - delta_lon, center.lat + delta_lat, center.lon + delta_lon)` (recortando latitud a `[-90, 90]` y longitud a `[-180, 180]`).
3. **Paso 2 — Filtro exacto:** consultar `find_stops_in_bounds(bounds, limit_expanded)`, calcular distancia `Haversine` real para cada candidato, descartar los que superen `radius_meters`, ordenar por distancia ascendente y recortar a `limit`.

### 4.3 Operaciones sobre `GeoPolyline` (Longitud y Punto Más Cercano)

1. Validar que `polyline.points` tenga al menos 2 puntos y todos sean coordenadas WGS84 válidas; en caso contrario devolver `EMPTY_POLYLINE` o `INVALID_COORDINATE`.
2. **Longitud total (`polyline_length_meters`):**
   - Sumar `haversine_meters(points[i], points[i + 1])` para todo `i` desde `0` hasta `points.size - 2`.
3. **Punto más cercano sobre la polilínea (`nearest_point_on_polyline(target, polyline)`):**
   - Validar `target` como `GeoPoint`.
   - Calcular factor de escala longitudinal `scale_lon = max(abs(cos(rad(target.lat))), 0.0001)`.
   - Para cada segmento `(A = points[i], B = points[i + 1])`:
     - Proyectar en plano local equirectangular: `ax = (A.lon - target.lon) * scale_lon`, `ay = A.lat - target.lat`, `bx = (B.lon - target.lon) * scale_lon`, `by = B.lat - target.lat`.
     - Vector del segmento `dx = bx - ax`, `dy = by - ay`, `len_sq = dx * dx + dy * dy`.
     - Si `len_sq == 0`, tomar `t = 0.0`; si no, `t = clamp(-(ax * dx + ay * dy) / len_sq, 0.0, 1.0)`.
     - Punto proyectado: `proj = GeoPoint(A.lat + t * (B.lat - A.lat), A.lon + t * (B.lon - A.lon))`.
     - Calcular `dist = haversine_meters(target, proj)`.
   - Devolver el `NearestPointResult` con menor `distance_meters` (en caso de empate exacto, conservar el menor `segment_index`).

### 4.4 Validación de Secuencias Direccionales (`GTFS` Ida/Vuelta)

1. Cada `GeoRoute` pertenece a una única combinación `(route_id, direction)` (`OUTBOUND = 0` o `INBOUND = 1`).
2. En `ordered_stops`:
   - Todo `stop_sequence` debe ser `>= 1` (`INVALID_STOP_SEQUENCE`).
   - No se permiten dos entradas con el mismo `stop_sequence` dentro del mismo `(route_id, direction)` (`DUPLICATE_STOP_SEQUENCE`).
   - Ordenar siempre por `stop_sequence` ascendente antes de persistir o exponer la secuencia.
3. Si `polyline` está presente, exigir al menos 2 puntos válidos (`EMPTY_POLYLINE`).

### 4.5 Búsqueda Híbrida Local-Primero (`GeoSearchService`)

1. Limpiar espacios externos de `query.text`; si queda vacío, devolver `SEARCH_QUERY_EMPTY`.
2. Si `query.bounds != null`, validarlo según sección 4.1 (`INVALID_BOUNDS`).
3. Normalizar `limit` al rango `[1, 50]`.
4. Ejecutar siempre primero `LocalGeoSearchPort.search_local(query)` (sin red, latencia mínima, costo \$0).
5. Si `local_results.size >= query.min_local_results` **o** `query.allow_external == false` **o** `ExternalGeocoderPort.is_available() == false`:
   - Devolver resultados locales directamente.
6. En caso contrario, invocar `ExternalGeocoderPort.search_external(query)`:
   - Si falla el *fallback* externo, devolver los resultados locales existentes (degradación elegante, nunca pantalla vacía por falta de red).
   - **Deduplicación determinista:** dos resultados se consideran duplicados si su distancia Haversine es `< 25 m` **y** sus `normalized_name` son iguales o uno contiene al otro; al fusionar, priorizar `LOCAL_INDEX` (y si comparten fuente, el de mayor `score`).
7. Asegurar `score` en `[0.0, 1.0]` y, si `center_bias != null`, calcular `distance_meters` con Haversine para cada resultado.

### 4.6 Notas de Plataforma (Revisadas con Context7 MCP)

> **Nota:** Las siguientes decisiones técnicas fueron verificadas contra la documentación oficial vigente mediante Context7 MCP (`sqlite.org/fts5`, `docs.protomaps.com/pmtiles` y `komoot/photon`).

- **SQLite `FTS5` (Implementación de `LocalGeoSearchPort` -> `LOCAL_INDEX`, costo \$0):**
  - Configurar `tokenize = "unicode61 remove_diacritics 1"` para que búsquedas en español sin tildes coincidan con nombres acentuados (solo usar `remove_diacritics 0` si se requiere distinción exacta de diacríticos).
  - **Ordenamiento `bm25()`:** valores numéricos **más bajos** indican mejor coincidencia (`ORDER BY bm25(ft) ASC`). Invertir o normalizar al rango `[0.0, 1.0]` al mapear hacia `GeoSearchResult.score`.
  - **Trampa de prefijos:** para autocompletado, colocar el asterisco `*` **fuera** de comillas dobles (`MATCH 'parada*'`, **no** `MATCH '"parada*"'`), ya que dentro de comillas se pasa literal al tokenizador.
- **Mapas offline con `PMTiles` + `MapLibre GL` (Costo \$0):**
  - `PMTiles` empaqueta todo el mapa vectorial en un solo archivo servible offline desde almacenamiento local o desde un servidor estático económico.
  - En Web / WebView con MapLibre GL JS: registrar el protocolo una sola vez con `const protocol = new Protocol(); maplibregl.addProtocol("pmtiles", protocol.tile);` (y liberar con `removeProtocol` al desmontar).
  - Si el archivo `.pmtiles` se sirve por HTTP/CDN, el servidor debe soportar **HTTP Range Requests** y encabezados CORS preflight (`OPTIONS`) permitiendo el header `Range`.
- **Geocoder externo `Photon` (Implementación de `ExternalGeocoderPort` -> `EXTERNAL_GEOCODER`, `GET /api`):**
  - Parámetros verificados: `q` (obligatorio), `limit` (default `15`, máx. `50`), `lang`, `countrycode` (ISO 2 letras), `lat` y `lon` (**siempre en pareja**, omitir uno devuelve `400`), `zoom` (sesgo de proximidad; deshabilitado si `<= 4`).
  - Formato de **`bbox`**: `minLon,minLat,maxLon,maxLat` (**longitud antes que latitud**).
- **Backend (PostgreSQL + PostGIS):**
  - Usar `GEOGRAPHY(POINT, 4326)` con índice `GiST` y `ST_DWithin` para el mismo contrato `GeoSpatialIndexPort`, manteniendo `Haversine` como fallback en entornos sin PostGIS.

---

## 5. Plan de Implementación Ordenado

> **Regla obligatoria por paso (`/context7-mcp`):** Para cada paso de implementación, se debe analizar con `/context7-mcp` (verificando documentación oficial vigente de las librerías, frameworks, SDKs o APIs involucradas) y aplicar sus mejoras sugeridas antes de pasar al siguiente paso.

Cada paso ocupa entre 30 y 50 líneas y deja el módulo compilable y verificable:

1. **Enumeraciones y modelos espaciales:** Crear `RouteDirection`, `GeoSearchSource`, `GeoErrorCode`, `GeoPoint`, `GeoBounds`, `GeoPolyline`, `NearestPointResult`, `GeoStop`, `GeoRouteStop`, `GeoRoute`, `GeoSearchQuery` y `GeoSearchResult`.
2. **Puertos del módulo:** Definir `GeoSpatialIndexPort`, `LocalGeoSearchPort` y `ExternalGeocoderPort`.
3. **Utilidades matemáticas puras (`GeoMath`):** Implementar validación WGS84, validación `GeoBounds`, `haversine_meters` y `bounding_box(center, radius_m)` con protección cerca de los polos.
4. **Operaciones de polilínea (`GeoPolylineMath`):** Implementar `polyline_length_meters` y `nearest_point_on_polyline` (proyección acotada sobre segmentos).
5. **Validador direccional (`RouteSequenceValidator`):** Validar `direction` (`OUTBOUND`/`INBOUND`), `stop_sequence >= 1`, unicidad por `(route_id, direction)` y ordenamiento ascendente.
6. **Servicio de proximidad (`GeoRadiusSearchService`):** Combinar prefiltrado `bounding_box` + `find_stops_in_bounds` + filtro exacto `Haversine` + ordenamiento por distancia.
7. **Servicio de búsqueda híbrida (`GeoSearchService`):** Ejecutar local-primero (`LOCAL_INDEX`), activar *fallback* externo solo bajo el umbral `min_local_results`, deduplicar por distancia (`< 25 m`) + `normalized_name` y degradar elegantemente sin red.
8. **Implementaciones en memoria (tests):** Crear `InMemoryGeoSpatialIndex`, `InMemoryLocalGeoSearch` y `FakeExternalGeocoder`.
9. **Adaptadores de plataforma:** Implementar adaptador SQLite FTS5 (`unicode61 remove_diacritics 1`, `bm25()`), adaptador Photon (`bbox=minLon,minLat,maxLon,maxLat`, `lat`+`lon` en pareja) y configuración `PMTiles`/`MapLibre GL`.

---

## 6. Criterios de Aceptación Verificables y Decisiones

### 6.1 Criterios de Aceptación (Checklist Booleano)

- [ ] `GeoMath` rechaza latitudes fuera de `[-90, 90]` y longitudes fuera de `[-180, 180]` con `INVALID_COORDINATE`, y rechaza `GeoBounds` con `min_lat > max_lat` o `min_lon > max_lon` con `INVALID_BOUNDS`.
- [ ] `haversine_meters` calcula la distancia con precisión consistente respecto a vectores conocidos de WGS84 y `bounding_box` recorta límites válidos sin dividir por cero cerca de los polos.
- [ ] `polyline_length_meters` suma las distancias Haversine entre vértices consecutivos y rechaza polilíneas con menos de 2 puntos (`EMPTY_POLYLINE`).
- [ ] `nearest_point_on_polyline` devuelve el punto proyectado sobre el segmento más cercano (`NearestPointResult`), su `distance_meters` real y su `segment_index`.
- [ ] `GeoRadiusSearchService` prefiltra con `bounding_box`, filtra con `Haversine` exacto y devuelve resultados ordenados por distancia ascendente.
- [ ] `RouteSequenceValidator` rechaza `stop_sequence < 1` (`INVALID_STOP_SEQUENCE`) y secuencias duplicadas en el mismo `(route_id, direction)` (`DUPLICATE_STOP_SEQUENCE`), manteniendo `OUTBOUND`/`INBOUND` separados.
- [ ] `GeoSearchService` consulta siempre primero `LocalGeoSearchPort` (`LOCAL_INDEX`) y no llama al geocoder externo cuando se alcanza `min_local_results` o `allow_external == false`.
- [ ] Si `ExternalGeocoderPort` falla o no hay red, `GeoSearchService` devuelve los resultados locales sin lanzar error al consumidor.
- [ ] Al fusionar resultados locales y externos, dos resultados a `< 25 m` con `normalized_name` igual o contenido se deduplican priorizando `LOCAL_INDEX`.
- [ ] Ninguna operación básica de mapa o búsqueda exige una API cloud de cobro por petición (costo operativo \$0).
- [ ] No existe ninguna referencia a términos de un rubro específico ni a librerías concretas dentro de las secciones 1–3 y 4.1–4.5.

### 6.2 Decisiones Tomadas y Descartadas

- **Sí:** Mantener `GeoSearchSource` agnóstico (`LOCAL_INDEX | EXTERNAL_GEOCODER | NATIVE_GEOCODER`) y mover `FTS5`, `Photon` y `PMTiles` exclusivamente a `4.6 Notas de Plataforma`. *Razón:* Cumple estrictamente la regla agnóstica de `AGENTS.md`.
- **Sí:** Incluir longitud total y proyección al punto más cercano sobre segmentos en `GeoPolylineMath`. *Razón:* Cierra el alcance declarado en la sección 2 con un algoritmo determinista y rápido.
- **Sí:** Prefiltrar con *bounding box* antes de aplicar `Haversine`. *Razón:* Reduce drásticamente el número de cálculos trigonométricos tanto en SQLite como en memoria.
- **Sí:** Usar `direction_id` (`OUTBOUND`/`INBOUND`) + `stop_sequence` estrictamente creciente compatible con GTFS. *Razón:* Evita mezclar paradas de ida y vuelta en el mismo trazado direccional.
- **Sí:** Adoptar `SQLite FTS5` + `PMTiles`/`MapLibre GL` + `Photon` opcional en plataforma. *Razón:* Cumple la regla innegociable de costo operativo \$0 y funcionamiento offline-first; detalles verificados con Context7 MCP.
- **No:** Depender de APIs comerciales de cobro por petición para mapas base o autocompletado. *Razón:* Violaría la política de costo \$0 del core.
- **No:** Usar operadores de prefijo `*` dentro de comillas dobles en consultas `FTS5`. *Razón:* Documentado en `sqlite.org/fts5`: el `*` se pasa literal al tokenizador y rompe el autocompletado.

### 6.3 Riesgos Identificados

| Riesgo | Mitigación |
| :--- | :--- |
| Parámetro `bbox` invertido (`lat,lon` en vez de `lon,lat`) al llamar a Photon. | Encapsular serialización en `PhotonGeocoderAdapter` como `minLon,minLat,maxLon,maxLat` con test unitario. |
| Resultados FTS5 ordenados al revés al asumir que `bm25()` mayor es mejor. | Ordenar por `bm25(ft) ASC` en SQL y normalizar al rango `[0.0, 1.0]` al mapear a `GeoSearchResult.score`. |
| Degradación o fallo de `PMTiles` remoto sin soporte `Range`. | Documentar requisito de HTTP Range Requests + CORS `OPTIONS` para hosting remoto y preferir archivo local offline. |
| División por cero en `bounding_box` o proyección de polilínea cerca de los polos. | Acotar `cos_lat = max(abs(cos(rad(lat))), 0.0001)`. |

### 6.4 Qué **NO** está en esta spec (Refuerzo)

- Tráfico en tiempo real o navegación giro a giro.
- APIs comerciales de pago por petición.
- Componentes UI de mapa o renderizado visual.
- Lógica específica de un rubro de negocio.
