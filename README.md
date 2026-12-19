# Dominator

![The HUD in Eliminator mode, with a zoomed sight and a crime coefficient of 305.98](docs/hud.jpg)

An animated heads-up display modeled on the Dominator gun from the anime *Psycho-Pass*, written in Compose Multiplatform for desktop, Android, and iOS. It is drawn in code on a `Canvas`, with no video or image assets. This is an unofficial fan project.

There are two HUDs:

- `StudioHud`, the main one, has seven modes and shows any values you give it.
- `DominatorHud`, the earlier "classic" one, takes the coefficient in tenths: `3351` for 335.1.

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
| <kbd>R</kbd> | Replay |
| <kbd>Space</kbd> | Pause or resume the Studio HUD |
| <kbd>←</kbd> / <kbd>→</kbd> | Step the Studio HUD by one frame |
| Click | Go to the next mode, or the next sample reading in the classic HUD |

### Playground

![The playground, with the HUD on the left and its controls on the right](docs/playground.jpg)

In the playground you can change the HUD's values while it runs and scrub through the animation. **Copy as Kotlin** copies a `StudioHud` call with the values you changed.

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

The HUD fills whatever space you give it. The sight stays in the center, and the side panels follow the corners in wide, square, and tall layouts.

Pass `startup = false` to skip the 18-second startup. Changing `values` updates the HUD in place, while changing the mode plays the sequence again.

## Modes

![The other six modes: Paralyzer, Decomposer, SG, Permission, Zero, and Warning](docs/modes.jpg)

| Mode | What it shows | Chosen for coefficients |
|---|---|---|
| `Paralyzer` | A single reading | From 100 to below 300 |
| `Eliminator` | A single reading with a zoomed sight | 300 and up |
| `Decomposer` | A grade, "A+", instead of a number; the HUD turns amber | Only when you pass it |
| `SG` | Up to six targets at once | Only when you pass it |
| `Permission` | "ERROR" and a "Need Permission" notice; the HUD turns red | Only when you pass it |
| `Zero` | A reading of 0 in a white gauge | Below 40 |
| `Warning` | A reading that can be scanned again; the HUD turns red | From 40 to below 100 |

Every mode loads before its gauge opens. The loading time varies at random by up to 1.5 seconds each time the sequence plays.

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
| `StudioTimeline.kt` | Modes, timing, and easing |
| `StudioValues.kt` | The values you can set |
| `StudioGlyphs.kt` | Stencil lettering |
| `DominatorHud.kt` | The classic HUD |

The desktop app and playground are in `src/desktopMain/kotlin`.

## Credits

- The Studio HUD is based on [UI Studio's Dominator video](https://www.youtube.com/watch?v=BL_Xc48OuiQ). It follows the video's animation closely, but all modes share one opening schedule.
- The fonts are Roboto Condensed and Saira Stencil One, both under the SIL Open Font License 1.1. The license texts are in [`licenses`](licenses).
