# Estándar de Stack — Kotlin / Android Nativo

> **Propósito:** Guiar la implementación de módulos del core en aplicaciones Android nativas (offline-first, cámara/hardware, LAN Mesh).

---

## 1. Estructura de Paquetes (Clean Architecture + MVVM)

```text
com.uecesar.<app>/
├── core/
│   ├── di/                  # Inyección de dependencias (Hilt / Koin)
│   ├── network/             # Cliente HTTP (Retrofit/Ktor), interceptores JWT
│   └── security/            # Android Keystore + Jetpack DataStore cifrado, BiometricPrompt
├── domain/
│   ├── model/               # data class inmutables y sealed class de errores
│   ├── repository/          # Interfaces (Puertos)
│   └── usecase/             # Casos de uso puros (1 responsabilidad por clase)
├── data/
│   ├── local/               # Room (Entities, DAOs, SQLite)
│   ├── remote/              # DTOs y APIs remotas
│   ├── mapper/              # Extensiones toDomain() / toEntity()
│   └── repository/          # Implementación offline-first de los puertos
└── presentation/
    ├── theme/               # Material 3 (Jetpack Compose)
    ├── navigation/          # Rutas tipadas
    └── <feature>/           # Screen, ViewModel (StateFlow), UiState y componentes atomizados
```

## 2. Reglas de Código y Convenciones

- **Métodos ≤ 30 líneas y Composables atomizados (~100 líneas por archivo):** Separar lógica de estado (`ViewModel`) de la UI (`Composable` sin estado cuando sea posible).
- **Asincronía con Coroutines y `Flow`:** Usar `StateFlow` para estado de pantalla y `Dispatchers.IO` para operaciones de BD/red/hardware (nunca bloquear el hilo principal).
- **Manejo explícito de errores:** Usar `sealed interface` / `Result` tipado para errores de dominio (nunca tragar excepciones silenciosamente).
- **Inmutabilidad por defecto:** Preferir `val` y `data class` inmutables; copiar estado con `.copy(...)`.
- **Seguridad nativa:**
  - Guardar tokens con **Jetpack DataStore** (`preferencesDataStore` o `dataStore` con `Serializer` cifrado respaldado por **Android Keystore** / Tink). Evitar `EncryptedSharedPreferences` (deprecado en AndroidX Security).
  - Usar `BiometricPrompt` para desbloqueo local (`LocalBiometricAuth`).
- **Offline-first y Hardware:**
  - Persistir siempre primero en Room/SQLite local antes de intentar red.
  - Aislar permisos, cámara, Bluetooth ESC/POS y `MulticastLock` en adaptadores bajo `data/` o `core/`, nunca dentro de `domain/`.
- **KDoc en español:** En puertos, casos de uso y clases públicas reutilizables.
