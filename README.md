# Compose Numeric Text

Native by design. Natural by default.

Compose Numeric Text is the Jetpack Compose counterpart to SwiftUI’s `.contentTransition(.numericText())`. It animates changes to formatted numbers such as balances, prices, and counters. The Android renderer uses a pinned version of the Kotlin transition engine from [react-native-numeric-text](https://github.com/AmatoGiulio/react-native-numeric-text), with a local patch for responsive input.

## Install from Maven Central

Keep `google()` and `mavenCentral()` in `dependencyResolutionManagement.repositories` in your `settings.gradle.kts`, then add the dependency to your app module.

```kotlin
dependencies {
    implementation("io.github.amatogiulio:compose-numeric-text:0.1.0")
}
```

### Install from GitHub Releases

To install from a local Maven repository, download and extract `compose-numeric-text-0.1.0-maven.zip` from [GitHub Releases](https://github.com/AmatoGiulio/compose-numeric-text/releases). Add the extracted directory containing `io/` to `dependencyResolutionManagement.repositories` and use the same dependency coordinates.

```kotlin
maven { url = uri("/absolute/path/to/extracted-repository") }
```

To build the repository locally, run `./gradlew :numeric-text:publishReleasePublicationToReleaseStagingRepository`. The output is `numeric-text/build/maven`. For Maven Central staging, add `-PsignRelease` to sign the artifacts with your configured GnuPG key.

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

Use one transition per text. For a formatted string in a locale different from the system format locale, the explicit overload accepts `locale = Locale.US` (or another locale). The library accepts the final formatted string. For right-aligned amounts, give the text a stable width and set `textAlign = TextAlign.End` so an extra leading digit can grow to the left without moving the text's right edge. Use `TextStyle(fontFeatureSettings = "tnum")` with fonts that support tabular figures to keep digit advances equal.

Both the adapter and explicit bridge accept an optional format locale and an optional direction override (`countsDown = true` or `false`). Omit both for automatic direction and the system format locale.

```kotlin
Text(
    text = "1.234,50 €",
    modifier = Modifier.animateNumericText(locale = Locale.ITALY),
)
```

The modifier alone on stock AndroidX Text remains unsupported: Compose exposes its shaped layout via the Text composable's `onTextLayout` callback, not a public draw-node traversal API. The adapter keeps the actual native text renderer and semantics. The explicit bridge should be placed after layout-changing modifiers so its draw coordinates match the text layout. This choice follows the public [Text callback contract](https://developer.android.com/reference/kotlin/androidx/compose/material3/package-summary) and [DrawModifierNode API](https://developer.android.com/reference/kotlin/androidx/compose/ui/node/DrawModifierNode); it does not query or replace accessibility actions to obtain renderer internals.

Use `Modifier.animateNumericText(responsive = true)` on values driven by a keypad or other direct input. Both overloads support this option. Each drawn value immediately retargets the roll, including when the digit count or separators change. If the renderer reaches its graphics budget, it displays the latest value as native text.

On the `Text` adapter, `Modifier.animateNumericText(animateInitial = true)` also rolls the first value into view.

## Run

Requirements: JDK 17, Android SDK 35, Gradle 8.9, Python 3. The Gradle wrapper is included. No APK is committed; the CI workflow builds a debug APK.

1. Verify the checked-in original engine and adapted upstream tests:

```sh
python3 tools/sync_upstream.py --check
```

To restore the pinned sources, run `python3 tools/sync_upstream.py`, or use a clone of the original repository (with the pinned commit available):

```sh
python3 tools/sync_upstream.py --from ../react-native-numeric-text
```

On Windows use `py -3 tools/sync_upstream.py` (or `python`). The script verifies each original Git blob SHA-1 and only writes files after every download passes. It applies the responsive-input patch and the test-clock adaptation described below.

2. Build and run:

```sh
./gradlew :numeric-text:testDebugUnitTest :sample:assembleDebug
# with an emulator or device attached:
./gradlew :sample:installDebug
```

On Windows use `.\\gradlew.bat` instead. Open the repository root in Android Studio and run the `sample` module. CI verifies upstream integrity, runs JVM tests and lint, builds the APK, and runs Compose instrumentation tests on API 26, 30 and 35 emulators.

The GitHub-only device-test wrapper preserves Gradle's result and bounds emulator teardown. It first requests normal shutdown, then terminates a stuck emulator process only on the disposable runner; no AVD snapshots or userdata are reused. This handles API 26 emulator versions that keep the action alive after successful tests. Local devices use the normal Gradle commands above.

## Architecture

- `Text.kt`: opt-in modifier marker, compatible Material3 Text adapter, explicit callback bridge.
- `TextLineGeometry.kt`: adapts the actual Compose TextLayoutResult, including visual range geometry, to upstream `TransitionLogic`.
- `NumericTextTimeline.kt` (synced): original persistent stack engine, spring integration, delayed waves, interruption and raster IDs.
- `NumericRaster.kt`: records the fully shaped paragraph in a native RenderNode on API 31+ hardware canvases and partitions keyed visual cells. Software and API 26–30 use paragraph bitmaps. No per-glyph text composables.
- `NumericTextNode.kt`: retains engine and prepared paragraphs, schedules a frame-clock coroutine, invalidates only drawing, renders cached RenderNodes with Gaussian RenderEffects on Android 12+.
- `NumericDirection.kt`: best-effort direction inference for preformatted strings, using the format locale; BigDecimal comparison avoids Double precision loss.

Resting state draws the actual Compose text and retains no bitmaps, RenderNode display lists, historical geometry cache or blur effects. Source and destination paragraphs are prepared lazily when the text first changes. On API 31+ hardware canvases this creates no text bitmaps: native paragraph display lists feed clipped glyph nodes and RenderEffects. Glyph nodes keep their entry identity across raster updates; locale symbols and up to eight repeated shaped layouts are cached, with font-staleness and geometry checks. Identical supported or rejected layouts take a constant-time draw path. MotionDurationScale is read from the coroutine context and a zero scale skips preparation and animation. No snapshot state is updated each frame. The original engine uses a virtual monotonic clock advanced by Compose frames. Detach and lazy-node reset cancel the clock and release engine history and graphics resources. A switch from hardware recording to a software canvas settles to native text safely.

## Validation lab

The demo opens with a Material 3 Expressive calculator. The expression updates as plain text above a larger live result animated by Compose Numeric Text. Open **Lab** from the calculator menu to reach the validation controls. The keypad uses [Material Symbols Rounded](https://github.com/google/material-design-icons) for its icons.

Open **Payment** from the same menu and select USD, EUR or GBP from the split-button menu next to Alex. The available balance starts at €15,000 and uses the latest ECB reference rates for USD and GBP. Tap the wallet icon to see the date of the rate used. The available balance rolls alongside the payment amount. Each payment lowers it until you leave the Payment screen. Hold **Continue** for 1.6 seconds to confirm the demo payment: on Android 13 and later an AGSL light rises through the blurred Wallet, fills the screen and runs back down to reveal the receipt, while the amount and the main button keep their place. Keyboard and accessibility activation open a confirmation dialog. The keypad morphs from a capsule to Material 3's Sunny shape. The Wallet uses Bricolage Grotesque across the interface. Font licenses are included in the sample assets.

The sample includes a native static reference, the adapter and explicit bridge, seven format locales, currency codes, accounting, decimals and percent, signed/zero/carry/huge values, 80/33/16/8 ms update stress, font families, font-file import (TTF/OTF, up to 16 MiB), weight, size, alignment and manual direction. The selected font size is the preview maximum. The demo reduces it when a value needs more width. Stress scenarios separate a fixed-format counter, direction reversals, structural changes, and deterministic extreme-format torture. The library falls back to native Text for unsupported or overflowing layouts.

Under sustained retarget pressure the renderer bounds history to 24 prepared paragraphs per text. Bitmap paths have a 32 MiB retained-allocation budget; hardware paragraph histories are conservatively charged the same full-size pixel-equivalent budget, not presented as a measurement of native display-list memory. It estimates the incoming cost before preparing the paragraph. When the next paragraph would exceed that budget, it lets the current trajectory continue and retains only the newest requested layout until space becomes available, without snapping the engine.

With the default timing, repeated structural changes (column count, sign, separators or currency affixes) coalesce while a structural roll is in progress. Once one is deferred, further requests replace that pending layout until the current roll finishes. Ordinary same-structure retargets keep the upstream behavior. This avoids stacking incompatible horizontal column layouts into illegible overlapping text. Native semantics expose the latest requested string immediately. Font, density, style and direction changes reset to native text rather than replaying old typography. This overload policy is not a SwiftUI parity claim. GPU storage and Compose's own layouts are separate from the bitmap budget; multiple texts each have their own budget.

### Repeatable checks and measurements

```sh
./gradlew :numeric-text:testDebugUnitTest :numeric-text:lintDebug :sample:assembleDebug
# Requires a device/emulator; Android Compose, actual text shaping and drawing:
./gradlew :numeric-text:connectedDebugAndroidTest

# Install the non-debuggable, locally signed benchmark variant:
./gradlew :sample:assembleBenchmark
adb -s emulator-5554 install -r sample/build/outputs/apk/benchmark/sample-benchmark.apk
# Run on one explicitly selected emulator:
python tools/benchmark.py --serial emulator-5554 --duration 60 --counts 1 8
python tools/benchmark.py --serial emulator-5554 --duration 60 --counts 8 --native
python tools/benchmark.py --serial emulator-5554 --duration 180 --counts 8 --intervals 8 --structural
```

The sample-only benchmark warms up for five seconds, observes native Window FrameMetrics and process ART counters, and writes raw JSON plus `dumpsys meminfo` snapshots under `sample/build/benchmark`. The `benchmark` variant uses the library's release build, is non-debuggable and shell-profileable, uses a local debug signing key, and has its own app id (`dev.numerictext.sample.benchmark`), so it can coexist with the lab. Pass `--package dev.numerictext.sample` to measure the debug build explicitly. It uses a preformatted counter with 10,000 distinct fixed-format values by default; `--structural` runs radical format changes, and interval `0` is a resting baseline. Preformatting happens before warmup, and the counter exercises changing values beyond the eight-entry geometry cache. `--native` uses stock Material3 Text with the same workload. Results include the actual display rate, workload, debuggable status, frame duration and stage percentiles, missed per-frame deadlines, dropped observer reports, process allocation/GC deltas, heap sizes, source revision and dirty status. FrameMetrics total duration is not a direct measurement of display presentation intervals; ART counters include the whole sample and observer, not just the engine. Emulator numbers do not establish physical-device performance, exact engine-only allocation counts or absence of leaks.

The input producer runs off the main thread against monotonic fixed-rate deadlines and records its actual update count and rate. Thus an overloaded UI does not silently slow the requested feed; compare the measured input rate with the requested interval, and expect Compose to coalesce values between display frames. Both workloads reserve the same vertical motion headroom, so adjacent numbers do not overlap their neighbors. The lab also reserves font-scaled headroom around animated references without changing the library's native Text footprint.

JVM stress tests simulate 60/90/120 Hz with 8/16/33/80 ms input for a virtual minute per case. They verify finite samples, valid raster references, bounded history and convergence; they are not refresh-rate performance measurements. Device tests cover actual draw-only animation without recomposition, native pixels at rest, multiple texts, fallback, accessibility text, duration scale, typography/font scaling, LazyColumn reuse and structural coalescing.

## Prototype limitations / validation gates

- No public API on stock Text currently exposes its layout directly to an arbitrary draw modifier. The no-argument modifier needs the supplied Text import; the explicit bridge is the alternative. This is not a drop-in extension to stock Material3 Text by itself.
- Scope: plain String, single line, simple solid-color text. Multiline, ellipsized, overflowed text, brush, custom shadow, background or decoration fall back to native Text. The API targets Android Material 3.
- Layout follows the destination Text size; if width shrinks, exiting glyphs may draw beyond it or be clipped by an ancestor. Stable wrap-content width and parent clipping need device tests. A fixed-width container and TextAlign.Center/End are recommended for the sample.
- On API 26–30 hardware canvas, blur is intentionally omitted rather than relying on unsupported hardware bitmap mask blur. Software canvas uses BlurMaskFilter. API 31+ uses RenderEffect.
- For preformatted strings, the upstream tokenization fallback uses locale symbols. Arabic/BiDi, supplementary digits, currency codes and accounting have regression coverage; arbitrary scripts, custom ligatures and variable fonts still need visual parity tests. This is not the original ICU formatter API surface.
- The release checks cover normal numeric transitions and carries, graphics resource cleanup at rest, and consuming the published AAR from a separate app. High-refresh-rate and sustained retarget benchmarks are available for renderer diagnostics.

## Upstream

Pinned source: [`292550abd90170b88fdc760471bce254ce777d20`](https://github.com/AmatoGiulio/react-native-numeric-text/tree/292550abd90170b88fdc760471bce254ce777d20). Original MIT license and author attribution preserved. See upstream `docs/ARCHITECTURE.md` and `docs/METHODOLOGY.md` for the measurements.

### Upstream test clock

The imported `changedStructuralGlyph_rollsThroughTheSameColumn` test uses a deterministic virtual clock to account for the original engine's format-wave onset and per-column delay. The renderer's responsive mode opts into the engine patch that schedules all columns of the current target for immediate processing. The sync tool verifies the original Git blobs after reversing both patches.
