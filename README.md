# Compose Numeric Text

Native by design. Natural by default.

A work-in-progress Android Jetpack Compose port of [react-native-numeric-text](https://github.com/AmatoGiulio/react-native-numeric-text). The original measured Kotlin transition engine is vendored byte-for-byte at a fixed Git commit. No React Native, AndroidView or reflection.

## API

```kotlin
import com.numerictext.compose.Text
import com.numerictext.compose.animateNumericText

Text(
    text = formattedBalance,
    modifier = Modifier.animateNumericText(),
    style = MaterialTheme.typography.displayLarge,
)
```

This `Text` is a String-overload adapter to Material 3 `Text`, not an AndroidX extension of its internal renderer. Other modifiers, text styles, layout constraints and semantics are delegated to Material 3. The animation marker is consumed by this adapter and the drawing modifier is installed next to the native Compose text renderer. It must not be applied to the stock `Text` without the bridge below: the marker alone cannot obtain its layout.

For the official Text import (or BasicText), use the explicit layout bridge. Specify the effective text color for the animation; the renderer otherwise attempts to read the layout style's color.

```kotlin
import androidx.compose.material3.Text
import com.numerictext.compose.animateNumericText
import com.numerictext.compose.rememberNumericTextTransition

val transition = rememberNumericTextTransition()
Text(
    text = formattedBalance,
    modifier = Modifier.animateNumericText(transition, LocalContentColor.current),
    onTextLayout = transition::onTextLayout,
)
```

Use one transition per text. For a formatted string in a locale different from the system format locale, the explicit overload accepts `locale = Locale.US` (or another locale). The library does not format numbers for you: it accepts the final string.

## Run

Requirements: JDK 17, Android SDK 35, Gradle 8.9, Python 3. The project intentionally does not include Gradle wrapper binaries or an APK. Install Gradle 8.9 or use Android Studio with that Gradle distribution.

1. Materialize the exact original engine and its tests before opening/syncing the project:

```sh
python3 tools/sync_upstream.py
```

Alternatively, use a clone of the original repository (with the pinned commit available):

```sh
python3 tools/sync_upstream.py --from ../react-native-numeric-text
```

On Windows use `py -3 tools/sync_upstream.py` (or `python`). The script verifies each original Git blob SHA-1 and only writes files after every download passes. The three upstream Kotlin source files and two tests are **not pre-bundled** in this archive; syncing them is required once. The archive contains the new Compose adapter, renderer, Gradle modules and sample. The original engine is fetched, not reimplemented.

2. Build and run:

```sh
gradle :numeric-text:testDebugUnitTest :sample:assembleDebug
# with an emulator or device attached:
gradle :sample:installDebug
```

Open `sample` in Android Studio to run interactively. Once the original files have been imported, commit them with the new repository if desired. `python3 tools/sync_upstream.py --check` verifies them. CI performs these same checks and build steps on GitHub Actions.

## Architecture

- `Text.kt`: opt-in modifier marker, compatible Material3 Text adapter, explicit callback bridge.
- `TextLineGeometry.kt`: adapts the actual Compose TextLayoutResult, including visual range geometry, to upstream `TransitionLogic`.
- `NumericTextTimeline.kt` (synced): original persistent stack engine, spring integration, delayed waves, interruption and raster IDs.
- `NumericRaster.kt`: paints the fully shaped paragraph once and partitions keyed raster cells; no per-glyph text composables.
- `NumericTextNode.kt`: retains engine and rasters, schedules a frame-clock coroutine, invalidates only drawing, renders cached RenderNodes with Gaussian RenderEffects on Android 12+.
- `NumericDirection.kt`: best-effort direction inference for preformatted strings, using the format locale; BigDecimal comparison avoids Double precision loss.

Resting state draws the actual Compose text. TextLayoutResult changes trigger retargeting. MotionDurationScale is read from the coroutine context and a zero scale skips the animation. No snapshot state is updated each frame. The original engine uses a virtual monotonic clock advanced by Compose frames.

## Prototype limitations / validation gates

- No public API on stock Text currently exposes its layout directly to an arbitrary draw modifier. The no-argument modifier needs the supplied Text import; the explicit bridge is the alternative. This is not a drop-in extension to stock Material3 Text by itself.
- Scope: plain String, single line, simple solid-color text. Multiline, ellipsized, overflowed text, brush, custom shadow, background or decoration fall back to native Text. AnnotatedString overload, Material2 adapter, Compose Multiplatform and Maven publishing are not included.
- Layout follows the destination Text size; if width shrinks, exiting glyphs may draw beyond it or be clipped by an ancestor. Stable wrap-content width and parent clipping need device tests. A fixed-width container and TextAlign.Center/End are recommended for the sample.
- On API 26–30 hardware canvas, blur is intentionally omitted rather than relying on unsupported hardware bitmap mask blur. Software canvas uses BlurMaskFilter. API 31+ uses RenderEffect.
- For preformatted strings, the upstream tokenization fallback uses locale symbols; arbitrary affixes, BiDi controls, supplementary digits, locale changes and accounting need parity tests. This is not the original ICU formatter API surface.
- Animation parity, frame pacing, typography baseline, raster partitioning, memory under rapid retargets, accessibility, font scaling, and animation scale must be verified on physical devices. The motion engine is unchanged but the renderer is new.
- Build and Android tests have not been executed in the authoring environment (no Android SDK/Gradle and no direct access to raw GitHub downloads). The standalone direction helper has a smoke test. Do not treat this as a production release.

## Upstream

Pinned source: [`292550abd90170b88fdc760471bce254ce777d20`](https://github.com/AmatoGiulio/react-native-numeric-text/tree/292550abd90170b88fdc760471bce254ce777d20). Original MIT license and author attribution preserved. See upstream `docs/ARCHITECTURE.md` and `docs/METHODOLOGY.md` for the measurements.
