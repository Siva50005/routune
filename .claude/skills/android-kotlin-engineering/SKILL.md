---
name: android-kotlin-engineering
description: Kotlin and Android architecture for Routune. Use when writing or reviewing any Kotlin, ViewModel, repository, use case, coroutine, Flow, Hilt module, Gradle Kotlin DSL file or version catalog, when adding a dependency or module, and when handling lifecycle, errors, or app performance.
---

# Android and Kotlin engineering

Working example, compiled against the pinned versions: [references/ScreenPattern.kt](references/ScreenPattern.kt)
(repository, Hilt module, ViewModel, UI state, stateful and stateless screen). Read it before adding a screen.

## Layers

`UI (Compose + ViewModel) -> domain (use cases, only when needed) -> data (repositories -> Room, DataStore, sensors, players)`

- Dependencies point inwards. `domain` is plain Kotlin with no `android.*` import, so it runs in fast JVM tests.
- A repository is the only way to reach a data source, including GPS and media sessions.
- Room is the single source of truth. The tracking service writes to Room and the UI observes Room. The two never talk directly.
- Add a use case when logic is shared by several ViewModels or joins several repositories, for example "place a song on the route". Don't write one that only forwards a call.
- Map entities to domain models at the repository boundary. Room entities never reach a composable.
- Start with packages inside `:app` (`core/`, `feature/<name>/`). Split out Gradle modules when build time or a real boundary calls for it.

## Kotlin

- Immutable data: `val`, `data class`, read-only collections. Model closed sets as `sealed interface`, and let `when` be exhaustive with no `else`.
- No `!!` in production code. Use `requireNotNull(x) { "why" }` where null is a bug.
- Use value classes or named parameters where two `Long`s could be swapped (wall time and elapsed time).
- Everything is `internal` or `private` until another package needs it.

## Coroutines and Flow

- `suspend` for one result, `Flow` for many. Every suspend function is safe to call from the main thread: the function that blocks does its own `withContext`.
- Inject dispatchers (`@IoDispatcher`). Never hard-code `Dispatchers.IO` in a class under test.
- Never use `GlobalScope`. Work that must outlive a screen belongs to the foreground service's `lifecycleScope`, an injected application scope, or WorkManager.
- Catch the narrowest exception. A broad `catch (e: Exception)` around a suspend call must rethrow `CancellationException`; so must `runCatching`.
- Wrap callback APIs in `callbackFlow` and always unregister in `awaitClose`.
- Expose `StateFlow` with `stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)`.
- Hot sensor flows need a deliberate buffer choice. Never `conflate()` route points: that silently loses data.

## ViewModel and UI state

- One immutable `uiState` per screen. Events go up as function calls and state comes down.
- Don't send one-off events from a ViewModel through a `Channel` or `SharedFlow`. Put the outcome in the state and let the UI acknowledge it.
- No `Context`, `Activity`, `Resources` or `AndroidViewModel` in a ViewModel.
- `SavedStateHandle` holds small keys (ids, a query). Room holds the rest.

## Lifecycle

- Collect with `collectAsStateWithLifecycle()`. Use `LifecycleStartEffect` and `LifecycleResumeEffect` in place of Activity overrides.
- The process can die at any time. After every feature, ask what happens if it dies right here, and make Room able to answer.
- Permissions can be revoked while backgrounded. Check at the moment of use, not once at start-up.

## Dependency injection

- Hilt with KSP, never kapt. Constructor injection first, `@Binds` for interfaces, `@Provides` for types you don't own.
- `@Singleton` only for shared mutable state or costly objects (database, DataStore).

## Gradle

**Read [references/build-setup.md](references/build-setup.md) before creating or changing a build file.** It has working files and the traps already hit.

- Stay on Kotlin 2.4.x until Hilt supports 2.5: Hilt 2.61 fails with Kotlin 2.5.0.
- AGP 9 compiles Kotlin itself. **Do not apply `org.jetbrains.kotlin.android` or `kotlin-kapt`**: the build fails. Choose the Kotlin version with `buildscript { dependencies { classpath(kotlin-gradle-plugin) } }` in the root build file; without it AGP 9.5 uses its default, 2.2.10. Still apply `org.jetbrains.kotlin.plugin.compose` and `.plugin.serialization`.
- Every version lives in `gradle/libs.versions.toml`. Compose artifacts take their version from the BOM.
- Compose 1.13 needs compile SDK 37.1: `compileSdk { version = release(37) { minorApiLevel = 1 } }`.
- Release builds use `optimization { enable = true }` (AGP 9.3+), which turns on R8 and resource shrinking.
- Before adding a dependency: is it stable, released within a year or so, from the vendor or a known maintainer, and not already covered by AndroidX? Record why in the commit message.
- Check for newer versions in the official release notes, not from memory.

## Errors

- Expected failures (no permission, no GPS, Spotify not installed, disk full) are typed values that the UI shows with a way forward.
- Unexpected failures crash in debug builds. Don't hide them behind an empty catch.
- Logs never contain coordinates, track titles, tokens or keys. Log the exception class and an id.

## Performance

Measure release builds only. Ship a baseline profile for start-up and the replay screen. Keep file and database work off the main thread. For recomposition problems use `jetpack-compose-performance`; for shrinker rules use `r8-analyzer`.

Sources: developer.android.com `/topic/architecture/recommendations`, `/build/migrate-to-built-in-kotlin`, `/build/releases/about-agp`
