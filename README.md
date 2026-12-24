# Dominator

[![The HUD going from Paralyzer to Eliminator: it scans a new target, counts up to 305.98, and zooms in](docs/hud.gif)](docs/demo.mp4)

[Watch the full demo](docs/demo.mp4) (1:53, no sound) to see the startup and all seven modes.

An animated heads-up display modeled on the Dominator gun from the anime *Psycho-Pass*, written in Compose Multiplatform for desktop, Android, and iOS. It is drawn in code on a `Canvas`, with no video or image assets. This is an unofficial fan project.

There are two HUDs:

- `StudioHud`, the main one, has seven modes and shows any values you give it.
- `DominatorHud`, the "classic" one, shows the old design in two styles. It takes the coefficient in tenths: `3351` for 335.1.

## Run it

You need JDK 17 or newer.

| Command | What it opens |
|---|---|
| `./gradlew run` | Every mode, one after another |
| `./gradlew run --args="187.4"` | The HUD for one crime coefficient |
| `./gradlew run --args=playground` | The playground |

The desktop app has these controls:

| Input | Action |
|---|---|
| <kbd>1</kbd> / <kbd>2</kbd> | Show the classic or Studio HUD |
| <kbd>3</kbd> | Show the coefficient from `--args`, if you gave one |
| <kbd>P</kbd> / <kbd>Esc</kbd> | Open or leave the playground |
| <kbd>R</kbd> | Scan the same target again |
| <kbd>S</kbd> | Restart the Studio HUD from its startup |
| <kbd>Space</kbd> | Pause or resume the Studio HUD |
| <kbd>←</kbd> / <kbd>→</kbd> | Step the Studio HUD by one frame |
| Click | Go to the next mode, or the next sample reading in the classic HUD |

### Playground

![The playground, with the HUD on the left and its controls on the right](docs/playground.jpg)

In the playground you can change the HUD's values while it runs and scrub through the animation. A new reading waits until you press **Update** or <kbd>Enter</kbd>. The number on the gauge then counts to it, as it does in Warning. Other changes show right away. **Copy as Kotlin** copies a `StudioHud` call with the values you changed.

## Use it in your app

The HUD isn't published as a library. To use it:

1. Copy `src/commonMain`, including `composeResources`, into a Compose Multiplatform module.
2. Add the `foundation` and `components-resources` dependencies, as in [`build.gradle.kts`](build.gradle.kts).
3. Set the resource package:

   ```kotlin
   compose.resources { packageOfResClass = "dev.dominator.resources" }
   ```

Then call it from any composable:

```kotlin
import androidx.compose.ui.graphics.Color
import dev.dominator.hud.*

// Chooses the mode from the coefficient.
StudioHud(187.4)

// Uses a specific mode with your own values.
StudioHud(
    StudioMode.Eliminator,
    values = StudioMode.Eliminator.values.copy(
        reading = "342.7",
        color = Color(0xFF3DDC84)
    )
)
```

With only a coefficient, `Eliminator` shows the last hundred it reached as its threshold, and `Warning` the last ten: 400 for 450.2, and 80 for 87.5.

The HUD fills whatever space you give it. The sight stays in the center, and the side panels follow the corners in wide, square, and tall layouts.

Pass `startup = false` to skip the 18-second startup.

The HUD keeps running for as long as it's on screen. Changing the mode scans a new target and dissolves from the current picture, while the sight, globe, area bar, and dials carry on from where they were. Changing only `values` updates the HUD in place.

### Follow a target

The red mark stays in the middle of the sight. To make it follow someone, pass `aim`, which returns the target's position in pixels from the HUD's top-left corner, or `null` for the middle:

```kotlin
var face by remember { mutableStateOf<Offset?>(null) }  // Set by your own tracking.

StudioHud(187.4, aim = { face })
```

The mark starts following when the gauge opens and never leaves the sight. It goes straight to each position, so smooth out any jumps yourself. The sights of `Decomposer` and `SG`, and Eliminator's zoomed one, don't use `aim`.

## Modes

![Eliminator, with a zoomed sight and a crime coefficient of 305.98](docs/hud.jpg)

The other six, from left to right and top to bottom, are `Paralyzer`, `Decomposer`, `SG`, `Permission`, `Zero`, and `Warning`:

![The other six modes: Paralyzer, Decomposer, SG, Permission, Zero, and Warning](docs/modes.jpg)

| Mode | What it shows | Chosen for coefficients |
|---|---|---|
| `Paralyzer` | A single reading | From 100 to below 300 |
| `Eliminator` | A single reading with a zoomed sight | 300 and up |
| `Decomposer` | A grade, "A+", instead of a number; the HUD turns amber | Only when you pass it |
| `SG` | Up to six targets at once | Only when you pass it |
| `Permission` | "ERROR" and a "Need Permission" notice; the HUD turns red | Only when you pass it |
| `Zero` | A reading of 0 in a white gauge | Below 40 |
| `Warning` | A reading in a teal gauge; if it has `updates`, as the mode's default values do, the gauge and then the HUD turn red and the target is scanned again | From 40 to below 100 |

Every scan locks on and loads before its gauge opens, which takes at least 1.5 seconds. The loading time varies at random by up to another 1.5 seconds with each scan. The short pauses around the reading vary a little too, but the order and speed of everything between them stay the same.

## Values

Each mode comes with default values in `StudioMode.values`. Copy them and change the `StudioValues` fields you need:

| Field | Meaning |
|---|---|
| `reading` | The result. Numbers count up; other text appears as written. |
| `threshold` | The limit shown before the reading, or `null` for none |
| `verdict` | The line under the reading |
| `color` | The color of the gauge's bars, or `null` for the mode's own |
| `updates` | Later readings that replace the first (`Warning` only) |
| `targets` | One reading per gauge, up to six (`SG` only) |
| `notice` | The large message across the center (`Permission` only) |
| `area`, `areaCode` | The area level, from 0 to 99, and the code under it |
| `officer` | The identity card's holder, as a `StudioOfficer` |
| `formerOfficer` | The holder during startup, if different |

### Classic HUD

![The classic HUD's two styles at a coefficient of 335.1: Flat on the left, Projected on the right](docs/classic.jpg)

`DominatorHud` takes a `DominatorValues` and a `DominatorStyle`. The mode comes from the coefficient, except for the Decomposer, which `threat` turns on. Like `StudioHud`, it keeps running: a new reading starts another scan and dissolves from the current picture, while changing only `values` updates the HUD in place.

| Style | Look |
|---|---|
| `Flat` (default) | Clean and even, after a fan recreation of the old design |
| `Projected` | Worn and dim, as in a shot of the anime |

```kotlin
DominatorHud(
    3351,
    values = DominatorValues(
        verdict = "Stand down",
        officer = DominatorOfficer(name = "AKANE TSUNEMORI", role = "INSPECTOR")
    )
)
```

| Field | Meaning |
|---|---|
| `threshold` | The limit shown before and beside the reading, or `null` for the mode's own; empty for none |
| `verdict` | The text under the reading, or `null` for the mode's own; `Flat` shows up to two lines |
| `area`, `areaCode` | The area level, from 0 to 99, and the code under it |
| `officer` | The identity card's holder, as a `DominatorOfficer`; `Projected` shows only the name, role, and department |
| `threat` | A threat status such as `"A+"`, which shows the Decomposer instead of a coefficient (`Flat` only) |
| `target` | Who the sight is on, as a `DominatorTarget`, to show their identity card beside the reading (`Flat` only) |
| `triggers` | The quick trigger list, with at least one entry |
| `color` | The color of the safety panel, highlights, and officer's role, or `null` for the style's own |
| `accent` | The color of the sight and the bars beside the reading, or `null` for the mode's own |

## Development

```sh
./gradlew desktopTest
```

To check that the mobile targets compile, you need the Android SDK and, for iOS, a Mac with Xcode:

```sh
./gradlew compileAndroidMain compileKotlinIosSimulatorArm64
```

The shared code is in `src/commonMain/kotlin`:

| File | Contents |
|---|---|
| `StudioHud.kt` | The Studio HUD's drawing |
| `StudioPlay.kt` | The running Studio HUD and its scans |
| `StudioTimeline.kt` | Modes, timing, and easing |
| `StudioValues.kt` | The values you can set in the Studio HUD |
| `StudioGlyphs.kt` | Stencil lettering |
| `DominatorHud.kt` | The classic HUD and its `Projected` style |
| `FlatHud.kt` | The classic HUD's `Flat` style |
| `HudPlay.kt` | The running classic HUD and its scans |
| `Scans.kt` | How both HUDs dissolve from one scan to the next |
| `DominatorValues.kt` | The values you can set in the classic HUD |

The desktop app and playground are in `src/desktopMain/kotlin`.

## Credits

- The Studio HUD is based on [UI Studio's Dominator video](https://www.youtube.com/watch?v=BL_Xc48OuiQ). Its animations are measured from the video, but it runs continuously instead of following the video's sequence. The timing and look of its scans, from the lock-on to the released safety, follow a scene in *Psycho-Pass: Sinners of the System* Case 1. The Eliminator's zoom, and the looks of a single `Warning` reading and of `Zero`, follow later scenes in the same film.
- The classic HUD's `Flat` style is redrawn from [hoge's recreation of the old design](https://www.youtube.com/watch?v=1Okj50Cgmys).
- The fonts are Roboto Condensed and Saira Stencil One, both under the SIL Open Font License 1.1. The license texts are in [`licenses`](licenses).
