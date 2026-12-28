---
name: jetpack-compose-ui
description: Jetpack Compose and Material 3 UI for Routune. Use when creating or changing any screen, composable, theme, navigation, layout for different screen sizes, state hoisting, animation, or accessibility behaviour. Pair with premium-glassmorphism-ui for the visual style.
---

# Jetpack Compose UI

Working example, compiled against the pinned versions: [references/AppNavigation.kt](references/AppNavigation.kt)
(Navigation 3 setup, screen structure, an animation that never recomposes).

Google's own skills cover some topics in more depth. Load them for the detail:

| Topic | Skill |
|---|---|
| Navigation recipes, deep links, results, scenes | `navigation-3` |
| Tablets, foldables, two-pane layouts | `adaptive` |
| System bars, keyboard insets | `edge-to-edge` |
| Jank, recomposition, stability | `jetpack-compose-performance` |

## Composables

- Two functions per screen: `XRoute` owns the ViewModel, `XScreen(state, callbacks, modifier)` is stateless. Previews and tests use the second.
- `modifier: Modifier = Modifier` is the first optional parameter and goes on the outermost element only.
- Offer slots (`content: @Composable () -> Unit`) in place of long lists of flags.
- Promote a composable to `core/ui` on its second real use, not in advance.
- Preview light, dark, font scale 1.5 and a wide window, using fake data and never a ViewModel.

## State

- Hoist state to the lowest common owner. Business state is in the ViewModel, element state (scroll, expanded) stays in composition.
- `remember` for a recomposition, `rememberSaveable` for rotation and process death, Room for anything the user would miss.
- Pass every input that a calculation reads as a `remember` key.
- Read fast-changing values late: lambda modifiers (`offset { }`, `graphicsLayer { }`), or `derivedStateOf` / `computedStateOf` (Compose 1.13+).
- Never write state during composition after reading it.
- Lazy lists set `key` and `contentType` on every item.

## Material 3

- Colours, type and shapes come from `MaterialTheme`. A literal colour or `sp` value in a screen is a bug.
- Motion comes from `MaterialTheme.motionScheme` (material3 1.5, no opt-in; `LocalMotionScheme` is gone).
- Routune has a brand palette, so dynamic colour is off by default and may be a user setting.
- Import only `androidx.compose.material3`. Material 2 (`androidx.compose.material`) is deprecated. Icons are vector drawables: the extended icons artifact is no longer updated.

## Navigation

- Navigation 3 with `@Serializable` keys that implement `NavKey`, a single Activity, and `rememberNavBackStack`.
- Always add both decorators, saveable state first and ViewModel store second. Without the second, ViewModels live as long as the Activity.
- Guard clicks that navigate with `dropUnlessResumed`, or a double tap opens the screen twice.
- Keys carry ids only.

## Layouts

- Decide by window size class, never by device type or orientation. For apps that target API 37, Android ignores orientation and resizability locks on displays of 600 dp and wider.
- Compact width: bottom navigation. Medium and wider: rail, with list and detail side by side.
- Draw edge to edge. Apply insets once per screen, and give a map its insets through `contentPadding`.
- Text must survive font scale 2.0: no fixed heights around text.

## Animation

| Need | API |
|---|---|
| One value follows state | `animate*AsState` |
| Several values follow one state | `updateTransition` |
| Appear, disappear, swap | `AnimatedVisibility`, `AnimatedContent` |
| Gesture-driven or sequenced | `Animatable` |
| Same element across screens | `SharedTransitionLayout` with `sharedBounds` |

- Prefer springs, which stay smooth when interrupted.
- Animate in the draw or layout phase, not by recomposing.
- When the system animator scale is 0 (`Settings.Global.ANIMATOR_DURATION_SCALE`), show the end state. The recap must have a still version.

## Accessibility: required before a screen is done

- Touch targets are at least 48 dp.
- Contrast is at least 4.5:1 for text and 3:1 for large text and icons, measured over the real blurred background at its worst point.
- Meaningful images have a `contentDescription`; decorative ones pass `null`.
- Group a card with `semantics(mergeDescendants = true)`; mark titles with `heading()`; announce live values sparingly.
- A map is opaque to TalkBack. Always offer the same content as a list (time, song, place).
- Never signal by colour alone. Recording has an icon and a label.

Sources: developer.android.com `/develop/ui/compose`, `/guide/navigation/navigation-3`, material3 1.5.0 release notes
