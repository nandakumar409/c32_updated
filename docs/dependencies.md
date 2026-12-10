# Dependencies

Only Google AndroidX libraries and Kotlin are used. `checkDependencies` fails the build if the runtime
classpath contains any group outside this list. The resolved lists are written to
`build/reports/dependencies-*.txt` and uploaded as the `gate-reports` artifact.

| Library | Why |
|---|---|
| Compose BOM, `ui`, `foundation`, `material3` | the user interface |
| `androidx.activity:activity-compose` | hosts Compose, file picker contract |
| `androidx.navigation:navigation-compose` | screen navigation |
| `androidx.core:core-ktx` | platform helpers |
| `androidx.biometric:biometric` | optional app lock through the system BiometricPrompt |
| `androidx.room:room-runtime`, `room-ktx`, `room-compiler` (KSP) | local database |
| `kotlinx-coroutines-android` | background work |
| Test only: `junit`, `org.json:json` | unit tests |

Allowed transitive groups: `androidx.*`, `org.jetbrains.kotlin`, `org.jetbrains.kotlinx`, `org.jetbrains`,
`com.google.guava` (listenablefuture, pulled in by AndroidX).

Not used on purpose: OkHttp, Retrofit, Gson, Moshi, kotlinx-serialization, Hilt, Dagger, Koin, image
loaders, analytics, ads and crash-reporting SDKs. The online build uses the platform `HttpURLConnection`
and `org.json`. Dependencies are wired by hand in `AppContainer`.

Dependabot (`.github/dependabot.yml`) opens weekly update pull requests for Gradle and GitHub Actions.
This is the vulnerability-monitoring mechanism. There is no separate scanner step in CI yet.
