---
name: premium-glassmorphism-ui
description: Routune's visual design language, an iOS-inspired glass style on Material 3. Use when designing or styling any surface, card, sheet, bar, theme, colour, gradient, blur, shadow, typography, spacing, transition or micro-interaction, and when a visual effect is slow or hard to read.
---

# Premium glass design

Working component, compiled against the pinned versions: [references/GlassSurface.kt](references/GlassSurface.kt).
Build every glass element from `GlassSurface`. Don't write blur code in a screen.

## Principles

1. **Glass is for things that float**: the player bar, sheets, map controls. Content sits on solid surfaces. If everything is glass, nothing is.
2. **Glass needs something behind it.** Over a flat colour it only looks grey. Give it a map, a soft gradient or a colour field.
3. **Readable first.** The tint, not the blur, is what makes text legible.
4. **At most two glass layers overlap**, and glass is never placed inside glass.

## Anatomy, bottom to top

1. Backdrop, marked `hazeSource`
2. Blur, 20 to 30 dp
3. Tint, 55 to 65% opaque
4. Hairline border, 1 dp, a gradient that is bright at the top and nearly clear at the bottom. This edge does most of the work
5. Content

Use one soft shadow for depth. Clip before blurring so the corners are clean.

## Which blur API

| Option | Status, December 2026 | Use |
|---|---|---|
| Haze 2.x `Modifier.hazeBlur` | Stable, maintained | **Yes** |
| Haze `haze-glass` (refraction) | Stable, costs more GPU | One hero element at most, after measuring |
| Compose `Modifier.backdropBlur` | 1.14 alpha | Revisit when stable; it could replace Haze |
| Compose `Modifier.blur` | Stable | Blurs its own content, not what is behind it |
| `RenderScript` | Deprecated by Android | Never |

Haze 1.x examples (`hazeEffect(state) { blurRadius = ... }`, `hazeChild`) are out of date. Haze 2 passes `HazeInput` and `HazeBlurStyle`.

**Android 12 (API 31) is the floor for real blur.** Below it, `GlassSurface` draws a solid panel with the same shape and border.

**A live Google Map can't be blurred.** The map draws on its own surface, which Compose can't capture, so blur over it shows nothing. Pass `state = null` over a map: a nearly solid tint, the bright border and a shadow still read as glass.

**Spotify artwork may not be blurred, cropped, animated, distorted or covered.** That is a Spotify design rule, so the usual "blurred album art background" is not allowed for artwork that comes from Spotify. Build the backdrop from colours taken from the artwork with `Palette`, which Spotify does allow. Corner radius on that artwork is 4 dp, or 8 dp on large screens.

## Colour

- Define light and dark as two designed palettes, not an inversion. Dark is a deep violet black such as `#0E0C16`, not pure black, so that shadows and glass still show. Light is a warm off-white, not `#FFFFFF`.
- One accent (violet, near `#7C5CFF`) for the main action, the route line and the active state. One secondary accent for music.
- Backdrop gradients use two or three neighbouring hues at low contrast. Add faint noise if banding shows.
- Take tint, border and radius from `GlassTokens`. Never hard-code them in a screen.

## Type and spacing

- One family with a real range of weights. The system font is a good default; bundle a font only if its licence allows, and never use Apple's San Francisco, whose licence is limited to Apple platforms.
- Large titles are heavy with slightly tight tracking (about -0.02 em). Body text is regular with normal tracking. Limit a screen to three sizes.
- Use tabular figures (`fontFeatureSettings = "tnum"`) for live distance and time, so digits don't jump.
- Spacing scale: 4, 8, 12, 16, 24, 32, 48 dp. Screen edge 20 dp, card padding 20 dp.
- Radii are concentric: inner radius = outer radius minus the padding between them.

## Motion

- Springs everywhere, from `MaterialTheme.motionScheme`. Nothing bounces more than once.
- Press: scale to 0.97, with a light haptic on commit (`LocalHapticFeedback`).
- Opening a journey is a shared-bounds transition from its card.
- Stagger lists by 30 to 40 ms, for the first six items only, once.
- Animate opacity, scale and position. Don't animate blur radius: it is redone every frame.
- Honour the system "remove animations" setting.

## Performance budget

- One `hazeSource` per screen. Keep moving content out of it when the glass doesn't need it.
- No blur inside list items. Use the tint and border alone.
- Start with Haze's default performance mode. Measure frame overrun with Macrobenchmark on a mid-range phone in a release build before changing it.
- If frames slip: make the blurred area smaller, remove an effect, then lower the quality.

## Review

Is the text readable at the worst point of the backdrop, in both themes? Does it still look finished with blur off? Is there one clear focal point? Does it hold up at font scale 1.5?

Sources: github.com/chrisbanes/haze (docs and 2.3.0 changelog), Compose UI release notes, developer.spotify.com/documentation/design
