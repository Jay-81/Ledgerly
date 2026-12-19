# Ledgerly — Offline-First Native Android Ledger

Ledgerly is an offline-first native Android application specifically engineered for small, informal, and micro-merchants in India (e.g., kirana store owners, tea stall operators, market vendors). 

It provides an intuitive financial ledger with distinct visual clarity between money received and money spent, localized into regional languages, functioning completely without internet access.

---

## Architecture & Design Decisions

### 1. Clean Architecture + MVVM
The application is structured into clear layers with unidirectional data flow:
- **Presentation Layer**: Built with **Jetpack Compose** and Material 3. Follows MVVM architecture with `ViewModel` and Kotlin Coroutines `StateFlow`. UI components are state-driven, recomposition-optimized, and free of direct database dependencies.
- **Domain Layer**: Pure business logic containing immutable domain models (`Transaction`, `LedgerSummary`, `TransactionType`, `PaymentMode`) and repository interfaces. Contains zero Android framework or database dependencies.
- **Data Layer**: Implements repository contracts, maps database entities to domain models, and manages persistence using Room (SQLite) and Jetpack DataStore Preferences.
- **Dependency Injection**: Orchestrated via **Dagger Hilt** (`@HiltAndroidApp`, `@AndroidEntryPoint`, `@HiltViewModel`).

### 2. Monetary Precision (Paise-Based Accounting)
- In financial applications, floating-point representations (`Float`, `Double`) cause rounding inaccuracies.
- Ledgerly enforces all monetary amounts internally as integer **paise** (`Long`).
- ₹ 1,500.50 is stored as `150050L`. Conversion to rupees occurs only at the formatting/presentation boundary via `Formatters.kt`.

### 3. Offline-First Source of Truth
- **Local Room Database** is the sole primary source of truth.
- Core ledger functionality (viewing balance, recording sales, tracking expenses) functions 100% without internet or cellular connectivity.
- A future cloud synchronization architecture is pre-modeled via the `sync_status` column (`LOCAL_ONLY`) without adding unnecessary networking dependencies in Phase 1.

### 4. Multilingual & Per-App Localization Architecture
- **6 Supported Languages**:
  1. **Tamil** (`ta` / தமிழ்)
  2. **English** (`en`)
  3. **Hindi** (`hi` / हिन्दी)
  4. **Telugu** (`te` / తెలుగు)
  5. **Kannada** (`kn` / ಕನ್ನಡ)
  6. **Malayalam** (`ml` / മലയാളം)
- **Runtime Language Switching**: Uses Android's official supported per-app locale mechanism (`AppCompatDelegate.setApplicationLocales` and `LocaleManagerCompat`), supported on both modern (Android 13+) and legacy Android versions.
- **Persistence**: Selected language is persisted in Jetpack DataStore and survives process termination and app updates.
- **Parity**: 100% resource key parity across all six `res/values-*/strings.xml` resource files. Zero hardcoded UI strings.
- **Everyday Merchant Terminology**: Uses familiar terms instead of complex accounting jargon (e.g., "Cash In / வரவு / आया" and "Cash Out / செலவு / खर्च").

### 5. Accessibility & UX for Informal Merchants
- **High-Contrast Distinction**:
  - Money Received / Cash In: High-contrast income green (`#006C4C` on light container `#D3F5E4`).
  - Money Paid / Cash Out: High-contrast expense red (`#BA1A1A` on light container `#FFDAD6`).
- **Touch Targets**: All primary buttons, chips, and interactive cards strictly adhere to minimum touch targets of **48dp** (primary actions at **56dp**).
- **Legible Typography**: Large font scales with high contrast to support readability in bright outdoor sunlight and on low-resolution displays.
- **Zero Distraction**: No complex charts, animations, or unnecessary nested menus.

---

## Stable Dependency Versions

| Component | Version | Rationale |
| :--- | :--- | :--- |
| **Compile / Target SDK** | `35` | Android 15 ecosystem support with backward compatibility. |
| **Minimum SDK** | `24` | Android 7.0 Nougat (covers >99% of Indian active devices). |
| **Gradle** | `8.14.3` | Hermetic Gradle wrapper compatible with JDK 21 and AGP 8.7. |
| **Android Gradle Plugin** | `8.7.3` | Stable build plugin supporting declarative configuration. |
| **Kotlin** | `2.0.21` | Modern compiler with native Compose Compiler plugin. |
| **Jetpack Compose BOM** | `2024.11.00` | Stable Compose Foundation, UI, and Material 3 suite. |
| **Material 3** | BOM-managed | Accessible design tokens and components. |
| **Navigation Compose** | `2.8.5` | Type-safe navigation routes. |
| **Room Database** | `2.6.1` | SQLite persistence with KSP code generation and Flow support. |
| **Dagger Hilt** | `2.51.1` | Standard Android dependency injection. |
| **DataStore Preferences** | `1.1.2` | Asynchronous, non-blocking user preference storage. |
| **WorkManager** | `2.10.0` | Background task orchestration readiness. |
| **Testing** | JUnit `4.13.2`, Truth `1.4.4`, MockK `1.13.13`, Turbine `1.2.0` | Unit test validation. |

---

## Project Structure

```text
app/src/main/
├── AndroidManifest.xml
├── java/com/ledgerly/android/
│   ├── LedgerlyApp.kt              // Hilt Application class
│   ├── MainActivity.kt             // Single Activity entry point
│   ├── core/
│   │   ├── designsystem/           // Theme, Typography, accessible Colors & Buttons
│   │   ├── localization/           // AppLanguage, LocaleHelper, Formatters
│   │   └── database/               // Room AppDatabase, TransactionDao, TransactionEntity
│   ├── domain/
│   │   ├── model/                  // Transaction, LedgerSummary, TransactionType, PaymentMode
│   │   └── repository/             // TransactionRepository, UserPreferencesRepository
│   ├── data/
│   │   ├── mapper/                 // Entity <-> Domain mappers
│   │   └── repository/             // Repository implementations (Room + DataStore)
│   ├── presentation/
│   │   ├── navigation/             // Screen, NavGraph
│   │   ├── onboarding/             // LanguageSelectionScreen, LanguageSelectionViewModel
│   │   └── ledger/                 // LedgerScreen, LedgerViewModel, BalanceSummaryCard, AddTransactionDialog
│   └── di/                         // AppModule, DatabaseModule, RepositoryModule
└── res/
    ├── values/strings.xml          // English (Default)
    ├── values-ta/strings.xml       // Tamil (தமிழ்)
    ├── values-hi/strings.xml       // Hindi (हिन्दी)
    ├── values-te/strings.xml       // Telugu (తెలుగు)
    ├── values-kn/strings.xml       // Kannada (ಕನ್ನಡ)
    ├── values-ml/strings.xml       // Malayalam (മലയാളം)
    └── xml/locales_config.xml      // Android 13+ per-app language configuration
```

---

## Setup & Build Instructions

### Prerequisites
- JDK 21 LTS installed and on `PATH`.
- Android SDK installed with platform `android-35` or `android-36`.

### Building the Project
From the repository root:
```powershell
# Run unit tests
.\gradlew.bat testDebugUnitTest

# Assemble debug APK
.\gradlew.bat assembleDebug
```
