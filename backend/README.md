# Compass backend

Kotlin + Spring Boot (Gradle Kotlin DSL). For now it holds only the pure domain layer:

- `ai.voxa.compass.domain.policy`: HR policy versions, drafts, file processing, rule precedence and per-country rollouts.
- `ai.voxa.compass.domain.access`: manager access via Google groups, membership sync and manager preferences.

## Requirements

A JDK 17+ to run Gradle. The JVM 21 toolchain is downloaded automatically if it is not installed.

## Tests

```bash
./gradlew test                      # unit tests
./gradlew koverVerify               # fails below 85% line coverage on the domain
./gradlew koverHtmlReport           # report at build/reports/kover/html/index.html
```
