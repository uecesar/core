# SPEC 07 — Core Geo (`core-geo`)

> **Status:** Draft
> **Depends on:** Ninguna
> **Date:** 2026-12-20
> **Objective:** Proveer primitivas espaciales agnósticas de costo operativo \$0 (puntos, polilíneas, *bounding box* + Haversine), secuencias direccionales estrictas compatibles con GTFS (`stop_sequence` ida/vuelta) y búsqueda híbrida local (`FTS5`) con respaldo externo opcional (`Photon` / geocoder nativo).

---

## 1. Objetivo

Definir el contrato lógico, el modelo de datos canónico (`GeoPoint`, `GeoBounds`, `GeoPolyline`, `GeoStop`, `GeoRoute`, `GeoSearchResult`), los puertos desacoplados y los algoritmos deterministas para operar coordenadas geográficas, calcular distancias y búsquedas por radio (*bounding box* + Haversine), validar secuencias direccionales estrictas compatibles con GTFS (`direction_id` y `stop_sequence`) y ejecutar búsqueda híbrida local-primero (`FTS5`) con *fallback* externo opcional sin depender de APIs cloud de cobro por petición.

---

## 2. Alcance y Fuera de alcance (`Out of Scope`)

### En alcance (`In`)

- **Primitivas espaciales base:**
  - Validación de coordenadas WGS84 (`latitude` en `[-90, 90]`, `longitude` en `[-180, 180]`).
  - Cálculo exacto de distancia superficial (`Haversine`, en metros) y *bounding box* rápido para prefiltrado espacial.
  - Representación de polilíneas ordenadas y cálculo de longitud total o punto más cercano.
- **Secuencias direccionales compatibles con GTFS:**
  - Paradas (`GeoStop`) y rutas (`GeoRoute`) con `direction_id` (`0` = ida / `OUTBOUND`, `1` = vuelta / `INBOUND`) y `stop_sequence` estrictamente creciente.
  - Validación determinista de integridad de secuencia (sin duplicados ni saltos negativos).
- **Búsqueda híbrida de lugares (`GeoSearchService`):**
  - Estrategia **local-primero** contra el índice local (`FTS5` o equivalente).
  - *Fallback* opcional a geocoder externo gratuito/auto-hospedable (`Photon`) o geocoder nativo del sistema operativo cuando el índice local no alcanza el mínimo de resultados y hay conectividad.
- **Costo operativo \$0:**
  - Prohibición de acoplar el core a SDKs o APIs cloud con facturación por petición para mapas base o búsquedas básicas.

### Fuera de alcance (`Out of Scope`)

- Cálculo de tráfico en tiempo real, enrutamiento giro a giro (*turn-by-turn*) o matrices de tiempo dependientes de APIs comerciales.
- Geocercas complejas con polígonos multiparte o análisis topológico avanzado (`ST_Difference`, `ST_Union`).
- Componentes de interfaz visual de mapas, pines personalizados, gestos o pantallas de navegación.
- Descarga automática o actualización en segundo plano de archivos regionales `PMTiles` / `MBTiles` (se consume como fuente local vía configuración).
- Lógica propia de un rubro específico (flotas, entregas, catastros, turismo, etc.).
- Scripts DDL específicos de motor (`04-core-database`).

---

## 3. Modelo de Datos Canónico y Puertos

> **Convenciones:** Se usan únicamente tipos neutros (`string`, `uuid`, `int32`, `int64`, `decimal`, `boolean`, `timestamp_utc`, `enum`, `json`, `list<T>`). Los campos con `?` son opcionales/nulables. Todas las coordenadas usan sistema `WGS84` (grados decimales).

### 3.1 Enumeraciones

```text
enum RouteDirection    = OUTBOUND | INBOUND         // Compatible GTFS: 0 | 1
enum GeoSearchSource   = LOCAL_FTS | PHOTON | NATIVE_GEOCODER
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
  min_lat:               decimal         // Sur
  min_lon:               decimal         // Oeste
  max_lat:               decimal         // Norte
  max_lon:               decimal         // Este
}

dto GeoPolyline {
  id:                    string
  points:                list<GeoPoint>  // Mínimo 2 puntos para trazado válido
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
  subtitle:              string?         // Distrito / ciudad / región
  location:              GeoPoint
  source:                GeoSearchSource
  score:                 decimal         // Normalizado: mayor = mejor coincidencia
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
  // Implementado típicamente con SQLite FTS5 (offline, costo $0).
  search_local(query: GeoSearchQuery):                              list<GeoSearchResult>
}

port ExternalGeocoderPort {
  // Implementado por Photon (auto-hospedado/público OSM) o Geocoder nativo del SO.
  is_available():                                                   boolean
  search_external(query: GeoSearchQuery):                           Result<list<GeoSearchResult>, GeoErrorCode>
}
```

---

## 4. Reglas de Negocio, Algoritmos Deterministas y Notas de Plataforma

### 4.1 Validación WGS84 y Distancia `Haversine`

1. Validar `GeoPoint`: `-90.0 <= latitude <= 90.0` y `-180.0 <= longitude <= 180.0` (`INVALID_COORDINATE`).
2. Radio terrestre medio `R = 6371000.0` metros.
3. Fórmula Haversine entre `p1` y `p2` (en radianes):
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

### 4.3 Validación de Secuencias Direccionales (`GTFS` Ida/Vuelta)

1. Cada `GeoRoute` pertenece a una única combinación `(route_id, direction)` (`OUTBOUND = 0` o `INBOUND = 1`).
2. En `ordered_stops`:
   - Todo `stop_sequence` debe ser `>= 1` (`INVALID_STOP_SEQUENCE`).
   - No se permiten dos entradas con el mismo `stop_sequence` dentro del mismo `(route_id, direction)` (`DUPLICATE_STOP_SEQUENCE`).
   - Ordenar siempre por `stop_sequence` ascendente antes de persistir o exponer la secuencia.
3. Si `polyline` está presente, exigir al menos 2 puntos válidos (`EMPTY_POLYLINE`).

### 4.4 Búsqueda Híbrida Local-Primero (`GeoSearchService`)

1. Limpiar espacios externos de `query.text`; si queda vacío, devolver `SEARCH_QUERY_EMPTY`.
2. Normalizar `limit` al rango `[1, 50]`.
3. Ejecutar siempre primero `LocalGeoSearchPort.search_local(query)` (sin red, latencia mínima, costo \$0).
4. Si `local_results.size >= query.min_local_results` **o** `query.allow_external == false` **o** `ExternalGeocoderPort.is_available() == false`:
   - Devolver resultados locales directamente.
5. En caso contrario, invocar `ExternalGeocoderPort.search_external(query)`:
   - Si falla el *fallback* externo, devolver los resultados locales existentes (degradación elegante, nunca pantalla vacía por falta de red).
   - Fusionar deduplicando por cercanía (`< 25 m`) y similitud de nombre normalizado, priorizando `LOCAL_FTS`.
6. Si `center_bias != null`, calcular `distance_meters` con Haversine para cada resultado.

### 4.5 Notas de Plataforma (Revisadas con Context7 MCP)

> **Nota:** Las siguientes decisiones técnicas fueron verificadas contra la documentación oficial vigente mediante Context7 MCP (`sqlite.org/fts5`, `docs.protomaps.com/pmtiles` y `komoot/photon`).

- **SQLite `FTS5` (Búsqueda local offline costo \$0):**
  - Configurar `tokenize = "unicode61 remove_diacritics 1"` para que búsquedas en español sin tildes coincidan con nombres acentuados (solo usar `remove_diacritics 0` si se requiere distinción exacta de diacríticos).
  - **Ordenamiento `bm25()`:** valores numéricos **más bajos** indican mejor coincidencia (`ORDER BY bm25(ft) ASC`). Invertir o normalizar al mapear hacia `GeoSearchResult.score`.
  - **Trampa de prefijos:** para autocompletado, colocar el asterisco `*` **fuera** de comillas dobles (`MATCH 'parada*'`, **no** `MATCH '"parada*"'`), ya que dentro de comillas se pasa literal al tokenizador.
- **Mapas offline con `PMTiles` + `MapLibre GL` (Costo \$0):**
  - `PMTiles` empaqueta todo el mapa vectorial en un solo archivo servible offline desde almacenamiento local o desde un servidor estático económico.
  - En Web / WebView con MapLibre GL JS: registrar el protocolo una sola vez con `const protocol = new Protocol(); maplibregl.addProtocol("pmtiles", protocol.tile);` (y liberar con `removeProtocol` al desmontar).
  - Si el archivo `.pmtiles` se sirve por HTTP/CDN, el servidor debe soportar **HTTP Range Requests** y encabezados CORS preflight (`OPTIONS`) permitiendo el header `Range`.
- **Geocoder externo `Photon` (`GET /api`):**
  - Parámetros verificados: `q` (obligatorio), `limit` (default `15`, máx. `50`), `lang`, `countrycode` (ISO 2 letras), `lat` y `lon` (**siempre en pareja**, omitir uno devuelve `400`), `zoom` (sesgo de proximidad; deshabilitado si `<= 4`).
  - Formato de **`bbox`**: `minLon,minLat,maxLon,maxLat` (**longitud antes que latitud**).
- **Backend (PostgreSQL + PostGIS):**
  - Usar `GEOGRAPHY(POINT, 4326)` con índice `GiST` y `ST_DWithin` para el mismo contrato `GeoSpatialIndexPort`, manteniendo `Haversine` como fallback en entornos sin PostGIS.

---

## 5. Plan de Implementación Ordenado

Cada paso ocupa entre 30 y 50 líneas y deja el módulo compilable y verificable:

1. **Enumeraciones y modelos espaciales:** Crear `RouteDirection`, `GeoSearchSource`, `GeoErrorCode`, `GeoPoint`, `GeoBounds`, `GeoPolyline`, `GeoStop`, `GeoRouteStop`, `GeoRoute`, `GeoSearchQuery` y `GeoSearchResult`.
2. **Puertos del módulo:** Definir `GeoSpatialIndexPort`, `LocalGeoSearchPort` y `ExternalGeocoderPort`.
3. **Utilidades matemáticas puras (`GeoMath`):** Implementar validación WGS84, cálculo `haversine_meters`, `bounding_box(center, radius_m)` con protección cerca de los polos y longitud de `GeoPolyline`.
4. **Validador direccional (`RouteSequenceValidator`):** Validar `direction` (`OUTBOUND`/`INBOUND`), `stop_sequence >= 1`, unicidad por `(route_id, direction)` y ordenamiento ascendente.
5. **Servicio de proximidad (`GeoRadiusSearchService`):** Combinar prefiltrado `bounding_box` + `find_stops_in_bounds` + filtro exacto `Haversine` + ordenamiento por distancia.
6. **Servicio de búsqueda híbrida (`GeoSearchService`):** Ejecutar local-primero (`LOCAL_FTS`), activar *fallback* externo solo bajo el umbral `min_local_results`, deduplicar por distancia (`< 25 m`) y degradar elegantemente sin red.
7. **Implementaciones en memoria (tests):** Crear `InMemoryGeoSpatialIndex`, `InMemoryLocalGeoSearch` y `FakeExternalGeocoder`.
8. **Adaptadores de plataforma:** Implementar `SqliteFts5GeoSearch` (con `unicode61 remove_diacritics 1` y `bm25()`), `PhotonGeocoderAdapter` (`bbox=minLon,minLat,maxLon,maxLat`, `lat`+`lon` en pareja) y configuración `PMTiles`/`MapLibre GL`.

---

## 6. Criterios de Aceptación Verificables y Decisiones

### 6.1 Criterios de Aceptación (Checklist Booleano)

- [ ] `GeoMath` rechaza latitudes fuera de `[-90, 90]` y longitudes fuera de `[-180, 180]` con `INVALID_COORDINATE`.
- [ ] `haversine_meters` calcula la distancia con precisión consistente respecto a vectores conocidos de WGS84 y `bounding_box` recorta límites válidos sin dividir por cero cerca de los polos.
- [ ] `GeoRadiusSearchService` prefiltra con `bounding_box`, filtra con `Haversine` exacto y devuelve resultados ordenados por distancia ascendente.
- [ ] `RouteSequenceValidator` rechaza `stop_sequence < 1` (`INVALID_STOP_SEQUENCE`) y secuencias duplicadas en el mismo `(route_id, direction)` (`DUPLICATE_STOP_SEQUENCE`), manteniendo `OUTBOUND`/`INBOUND` separados.
- [ ] `GeoSearchService` consulta siempre primero `LocalGeoSearchPort` y no llama al geocoder externo cuando se alcanza `min_local_results` o `allow_external == false`.
- [ ] Si `ExternalGeocoderPort` falla o no hay red, `GeoSearchService` devuelve los resultados locales sin lanzar error al consumidor.
- [ ] Ninguna operación básica de mapa o búsqueda exige una API cloud de cobro por petición (costo operativo \$0).
- [ ] No existe ninguna referencia a términos de un rubro específico ni a librerías concretas dentro de las secciones 1–3 y 4.1–4.4.

### 6.2 Decisiones Tomadas y Descartadas

- **Sí:** Prefiltrar con *bounding box* antes de aplicar `Haversine`. *Razón:* Reduce drásticamente el número de cálculos trigonométricos tanto en SQLite como en memoria.
- **Sí:** Usar `direction_id` (`OUTBOUND`/`INBOUND`) + `stop_sequence` estrictamente creciente compatible con GTFS. *Razón:* Evita mezclar paradas de ida y vuelta en el mismo trazado direccional.
- **Sí:** Adoptar `SQLite FTS5` + `PMTiles`/`MapLibre GL` + `Photon` opcional. *Razón:* Cumple la regla innegociable de costo operativo \$0 y funcionamiento offline-first; detalles verificados con Context7 MCP.
- **Sí:** Documentar orden `bbox=minLon,minLat,maxLon,maxLat`, pareja `lat`/`lon` en Photon y orden `bm25()` ascendente en FTS5. *Razón:* Evita los tres errores más frecuentes verificados en la documentación oficial.
- **No:** Depender de APIs comerciales de cobro por petición para mapas base o autocompletado. *Razón:* Violaría la política de costo \$0 del core.
- **No:** Usar operadores de prefijo `*` dentro de comillas dobles en consultas `FTS5`. *Razón:* Documentado en `sqlite.org/fts5`: el `*` se pasa literal al tokenizador y rompe el autocompletado.

### 6.3 Riesgos Identificados

| Riesgo | Mitigación |
| :--- | :--- |
| Parámetro `bbox` invertido (`lat,lon` en vez de `lon,lat`) al llamar a Photon. | Encapsular serialización en `PhotonGeocoderAdapter` como `minLon,minLat,maxLon,maxLat` con test unitario. |
| Resultados FTS5 ordenados al revés al asumir que `bm25()` mayor es mejor. | Ordenar por `bm25(ft) ASC` en SQL y normalizar el signo al mapear a `GeoSearchResult.score`. |
| Degradación o fallo de `PMTiles` remoto sin soporte `Range`. | Documentar requisito de HTTP Range Requests + CORS `OPTIONS` para hosting remoto y preferir archivo local offline. |
| División por cero en `bounding_box` cerca de los polos. | Acotar `cos_lat = max(abs(cos(rad(center.lat))), 0.0001)`. |

### 6.4 Qué **NO** está en esta spec (Refuerzo)

- Tráfico en tiempo real o navegación giro a giro.
- APIs comerciales de pago por petición.
- Componentes UI de mapa o renderizado visual.
- Lógica específica de un rubro de negocio.
