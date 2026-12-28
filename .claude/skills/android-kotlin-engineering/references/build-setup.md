# Build files that work

Checked on 28 December 2026 with a throwaway project holding every example in these skills: debug build, R8 release build, lint and unit tests all passed. Copy the parts you need. Drop the Spotify lines unless App Remote is in use.

## Traps found while building

- **Kotlin stays on 2.4.x for now.** With Kotlin 2.5.0, Hilt 2.61 fails in `hiltJavaCompileDebug` ("maximum supported version is 2.4.0"). Lint will suggest 2.5.0; ignore it until a newer Hilt supports it.
- **Java 17 must be set** in `compileOptions`, or Maps Compose fails with "Cannot inline bytecode built with JVM target 17".
- **The Secrets plugin doesn't fill unit-test manifests.** Give `MAPS_API_KEY` a dummy `manifestPlaceholders` value as well. The real key from `secrets.properties` still wins in the APK.
- **DAO tests on the JVM** need `testImplementation(libs.androidx.sqlite.bundled.jvm)`, or they fail with `UnsatisfiedLinkError`.
- **Spotify App Remote with R8** needs `-dontwarn com.fasterxml.jackson.**` in `proguard-rules.pro`.
- **HTTP 429 from Maven Central** in a cloud session is a rate limit, and Gradle reports it as "plugin not found". Wait and retry, or put Google's mirror, `maven("https://maven-central.storage-download.googleapis.com/maven2")`, before `mavenCentral()`.

## settings.gradle.kts

```kotlin
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Routune"
include(":app")
```

## build.gradle.kts (root)

```kotlin
buildscript { dependencies { classpath(libs.kotlin.gradle.plugin) } }
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room3) apply false
    alias(libs.plugins.secrets) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.baselineprofile) apply false
}
```

## gradle.properties

```properties
org.gradle.jvmargs=-Xmx4g
org.gradle.parallel=true
org.gradle.caching=true
android.useAndroidX=true
```

## app/build.gradle.kts

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room3)
    alias(libs.plugins.secrets)
}

android {
    namespace = "com.routune.app"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "com.routune.app" // Permanent once published: confirm with Shiva.
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
        manifestPlaceholders["MAPS_API_KEY"] = "PLACEHOLDER"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    buildTypes {
        release {
            optimization { enable = true }
            proguardFiles("proguard-rules.pro")
        }
    }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

room3 { schemaDirectory("$projectDir/schemas") }

secrets {
    propertiesFileName = "secrets.properties"
    defaultPropertiesFileName = "local.defaults.properties"
}
```

Dependencies: use the aliases in `gradle/libs.versions.toml`. Compose artifacts need `implementation(platform(libs.androidx.compose.bom))`. The compilers are `ksp(libs.hilt.compiler)` and `ksp(libs.androidx.room3.compiler)`.
