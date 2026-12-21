# AGENTS — `core-spring-boot`

> **Proyecto independiente** dentro del Monorepo `core`. Implementación en **Java 21+ / Spring Boot (3.x – 4.x)**.

## Fuente de Verdad (Obligatorio leer antes de implementar)

1. [../AGENTS.md](../AGENTS.md) — Reglas del core y flujo Spec-Driven (`/spec` y `/spec-impl`).
2. [../ARCHITECTURE.md](../ARCHITECTURE.md) — Clean Architecture, SOLID, `ApiResponse<T>` y nomenclaturas.
3. [../standards/spring-boot.md](../standards/spring-boot.md) — Empaquetado como Spring Boot Starter, estructura de paquetes y librerías LTS.
4. [../specs/](../specs/) — Solo implementar specs en estado **`Approved`**.

## Reglas Locales del Stack

- No modificar `../specs/` con detalles de Java o Spring Boot; las specs permanecen 100% agnósticas.
- Usar inyección por constructor (`private final` + `@RequiredArgsConstructor`), métodos ≤ 30 líneas y Javadoc en español en API pública.
- Mantener la configuración de build, pruebas y publicación (`publishToMavenLocal`) autocontenida dentro de `core-spring-boot/`.
- Si un requisito cambia durante la implementación, detenerse, actualizar primero la spec en `../specs/` y luego continuar.
