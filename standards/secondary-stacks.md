# Estándar de Stack — Stacks Secundarios (React / Next.js y .NET)

> **Propósito:** Referencia rápida para proyectos que implementen specs del core en frontend web (React/Next.js) o backend .NET (C#), manteniendo los mismos principios de `ARCHITECTURE.md`.

---

## 1. React / Next.js (TypeScript)

- **Estructura recomendada:**
  - `src/domain/`: tipos, interfaces y validaciones puras (sin imports de React).
  - `src/services/` (o `src/data/`): cliente HTTP (`fetch`/Axios) que consume `ApiResponse<T>`.
  - `src/features/<modulo>/`: componentes atomizados (~100 líneas), hooks personalizados (`useAuth`, `useShift`) y estado.
  - `src/components/`: componentes UI compartidos y reutilizables.
- **Reglas clave:**
  - TypeScript estricto (`strict: true`), prohibido `any` sin justificación.
  - Componentes y funciones ≤ 30 líneas cuando sea posible; separar lógica en custom hooks.
  - No guardar tokens sensibles en `localStorage` si el despliegue permite cookies `HttpOnly`; si es SPA pura, respetar expiración corta + refresh.
  - Linting obligatorio con ESLint + Prettier.

---

## 2. .NET 8+ (C#)

- **Estructura recomendada (Clean Architecture):**
  - `<Modulo>.Domain`: entidades, enums, errores y puertos (interfaces `I*Repository`, `ITokenProvider`).
  - `<Modulo>.Application`: servicios/casos de uso y DTOs (`*Request`, `*Response`, `ApiResponse<T>`).
  - `<Modulo>.Infrastructure`: EF Core (SQL Server / PostgreSQL), Redis, JWT, SMTP/SMS.
  - `<Modulo>.Api`: Controllers (`/api/v1/...`), middlewares de error uniforme y configuración DI.
- **Reglas clave:**
  - Inyección de dependencias por constructor, `async`/`await` con `CancellationToken` en operaciones I/O.
  - Métodos ≤ 30 líneas, XML Docs en español en interfaces y clases públicas.
  - Configuración tipada mediante `IOptions<T>` y secretos vía User Secrets / variables de entorno / Vault.
  - Tests unitarios con xUnit + Moq/NSubstitute.
