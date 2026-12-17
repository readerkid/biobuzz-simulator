# Bundled Java libraries

These files are copied unchanged from the team's Gradle cache. `serve.py`
uses them when an artifact is missing from the local Gradle cache, so a fresh
clone can compile and run TeamCode without Android Studio or Gradle.

| Library | Version | File |
| --- | --- | --- |
| `com.pedropathing:core` | 3.0.1 | `com.pedropathing/core/3.0.1/core-3.0.1.jar` |
| `com.pedropathing:revhub` | 3.0.1 | `com.pedropathing/revhub/3.0.1/revhub-3.0.1.aar` |
| `com.pedropathing.ivy:core` | 1.1.1 | `com.pedropathing.ivy/core/1.1.1/core-1.1.1.jar` |
| `com.pedropathing.ivy:pedro` | 1.1.1 | `com.pedropathing.ivy/pedro/1.1.1/pedro-1.1.1.aar` |
| `org.jetbrains:annotations` | 13.0 | `org.jetbrains/annotations/13.0/annotations-13.0.jar` |
| `org.jetbrains.kotlin:kotlin-stdlib` | 2.4.10 | `org.jetbrains.kotlin/kotlin-stdlib/2.4.10/kotlin-stdlib-2.4.10.jar` |

Rev Hub requests Kotlin 2.3.21; Kotlin 2.4.10 is the compatible version cached
by the Android build.
