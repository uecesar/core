# Estándar de Stack — Java 21+ / Spring Boot (3.x – 4.x)

> **Referencia real:** Basado en la arquitectura modular de `uecesar/authentication-backend` (`auth-spring-boot-starter`).

---

## 1. Empaquetado y Reutilización

- Los módulos del core para backend Java se empaquetan como **Spring Boot Starters** reutilizables (ej. `com.uecesar:auth-spring-boot-starter:1.x.x`) con clases anotadas con `@AutoConfiguration` (acompañadas de `@ConditionalOnClass` y `@ConditionalOnMissingBean` para permitir sobrescritura limpia) y registradas en `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`.
- Soportar publicación en Maven Local (`publishToMavenLocal`) y empaquetado portable ZIP (`packageRepoZip`) para proyectos sin acceso a registro remoto.

## 2. Estructura de Paquetes

```text
com.uecesar.<modulo>/
├── config/
│   ├── <Modulo>AutoConfiguration.java
│   └── properties/          # @ConfigurationProperties tipadas (compatibles con Vault y env)
├── controller/              # @RestController (/api/v1/...) -> solo valida entrada y delega a service
├── dto/                     # ApiResponse<T>, *Request, *Response
├── filter/                  # Filtros HTTP (JWT, RateLimiting)
├── handler/                 # Manejadores uniformes de errores (401, 403, GlobalExceptionHandler)
├── model/                   # Entidades JPA / modelos de dominio
├── repository/              # Interfaces Spring Data JPA
├── security/                # UserDetails y adaptadores de contexto de seguridad
├── service/                 # Lógica de negocio (@Transactional, inyección por constructor)
└── util/                    # SecurityUtils, SecurityAuditorAware, helpers puros
```

## 3. Reglas de Código y Convenciones

- **Inyección por constructor:** Usar `private final` + `@RequiredArgsConstructor` (Lombok). Prohibido `@Autowired` en campos.
- **Métodos ≤ 30 líneas:** Extraer lógica auxiliar a clases/métodos privados claros.
- **Transacciones explícitas:** `@Transactional` en mutaciones y `@Transactional(readOnly = true)` en consultas.
- **Respuestas uniformes:** Todos los endpoints devuelven `ResponseEntity<ApiResponse<T>>`.
- **Propiedades tipadas y seguras:** Agrupar configuración en clases `*Properties` y nunca hardcodear secretos (soportar HashiCorp Vault y variables de entorno).
- **Adaptadores automáticos con fallback:** Cuando un adaptador dependa de infraestructura opcional (ej. Redis para `TokenBlacklist`), usar configuración `AUTO` con fallback seguro a memoria local.
- **Auditoría JPA:** Exponer `AuditorAware<String>` leyendo el usuario autenticado desde `SecurityUtils` para poblar `@CreatedBy` y `@LastModifiedBy`.
- **Javadoc obligatorio en español:** En todas las clases y métodos públicos que consuman otros proyectos.

## 4. Librerías Base Recomendadas (LTS)

- **Validación:** `jakarta.validation` (`@Valid`).
- **JWT:** Auth0 `java-jwt` (HMAC512 o RS256).
- **Rate Limiting:** Bucket4j.
- **Hashing de contraseñas:** BCrypt (`BCryptPasswordEncoder`).
- **Testing:** JUnit 5 + Mockito + Spring Boot Test (`application-test.properties`).
