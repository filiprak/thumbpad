# Thumbpad design system

Dark, calm, tool-like. One mint accent marks what is **active** (connected, selected, the main
action); everything else is graphite and gray.

Both apps (Android: Jetpack Compose, desktop: Compose Multiplatform) share one design system,
in three layers:

| Layer | Where | What | Rule |
|---|---|---|---|
| Tokens | `design/src/main/kotlin/com/thumbpad/design/` (Gradle module `:design`, pure Kotlin) | `Tokens` (colors, spacing, radii, sizes, type scale, motion), `Glyphs` (app icons as SVG path data) | **The only place raw values live.** Change the look here. |
| Theme + components | `ui-kit/src/main/kotlin/com/thumbpad/ui/` (shared source folder, compiled into both apps) | `theme/` adapts tokens to Compose types (`ThumbpadTheme`, `ThumbpadIcons`); `components/` reusable composables | Built only from `ThumbpadTheme.*`; no raw values; no Android- or desktop-only APIs |
| Screens | `android/.../ui/screens`, `desktop/.../ui` | App screens | Built from components and `ThumbpadTheme.*`; no raw colors / dp / sp |

`ui-kit` is not a Gradle module: both apps add it as a source directory
(`android/build.gradle.kts`, `desktop/build.gradle.kts`). Jetpack Compose and Compose
Multiplatform share the `androidx.compose.*` API, so the same source compiles for both. Use
only APIs available in both (build both apps after changing it).

Exceptions: Android XML resources (`res/values/colors.xml`, launcher icon) and the website
(`docs/index.html` CSS variables) can't read Kotlin tokens; they repeat the values with a
comment. Keep them in step when tokens change.

## Using it

```kotlin
ThumbpadTheme {                      // once per app (MainActivity / desktop Window)
    Text("Hi", style = ThumbpadTheme.type.title, color = ThumbpadTheme.colors.textPrimary)
    Spacer(Modifier.height(ThumbpadTheme.spacing.lg))
    Card { ListRow("Pixel 9", subtitle = "Connected", leading = ThumbpadIcons.Phone) }
}
```

## Tokens

### Color roles (`ThumbpadTheme.colors`)

| Role | Value | Use |
|---|---|---|
| `background` | `#0C0E12` | Screen / window background |
| `surface` | `#12151B` | Cards, list groups, the touchpad surface |
| `surfaceHigh` | `#1F2430` | Dialogs, pad buttons, status pills |
| `surfacePressed` | `#181C24` | Touchpad while touched |
| `outline` / `outlineStrong` | `#2C3242` / `#3A4255` | Hairlines, borders / pressed button, secondary button border |
| `textPrimary` / `textSecondary` / `textTertiary` | `#F1F3F7` / `#A3ABBC` / `#6B7487` | Titles / descriptions / hints, offline |
| `accent` / `accentPressed` / `onAccent` | `#3DD9B3` / `#22A887` / `#00140F` | Primary action, connected, selected |
| `warning` | `#F5B544` | Connecting, code about to expire |
| `error` | `#FF6B6B` | Problems, destructive actions |
| `qrForeground` / `qrBackground` | black / white | QR codes (keep contrast for scanners) |
| `scrim` | 70 % black | Behind dialogs, over the camera |

Raw palette values sit in `Palette` (internal to `:design`).

### Typography (`ThumbpadTheme.type`)

| Style | Size / weight | Use |
|---|---|---|
| `display` | 28 / Bold | App title |
| `title` | 20 / SemiBold | Top bars, dialog and empty-state titles |
| `body` | 16 / Medium | Row titles |
| `bodySmall` | 14 / Regular | Descriptions |
| `label` | 14 / SemiBold | Buttons, pills |
| `overline` | 12 / SemiBold, tracked, uppercase | Section headers |
| `caption` | 12 / Regular | Hints, countdowns |
| `mono` | 13 / Regular monospace | Commands, fingerprints |

### Spacing (`ThumbpadTheme.spacing`): 4 dp grid
`xxs 2 · xs 4 · sm 8 · md 12 · lg 16 · xl 24 · xxl 32 · xxxl 48 · screen 16` (page margin)

### Shapes (`ThumbpadTheme.shapes`)
`small 6 · card 12 · pad 20 · dialog 16 · pill · circle`

### Sizes (`ThumbpadTheme.sizes`)
`touchTarget 48 · icon 24 (small 18, large 32) · emptyStateIcon 56 · statusDot 8 · buttonHeight 48 · rowMinHeight 64 · padButtonHeight 72 · qrCode 240 · scanFrame 240 · contentMaxWidth 560 · border/divider 1 · progressStroke 3 · sliderTrack 4 · sliderThumb 20 · scrollStrip 40`, motion `fast 120 · normal 220` ms.

## Components (`com.thumbpad.ui.components`)

| Component | What |
|---|---|
| `PillButton` | Pill button: `Primary` (accent fill, one per screen), `Secondary` (outlined), `Danger` (error outline); optional icon |
| `IconAction` | 48 dp flat icon button |
| `Card` | Rounded `surface` group with hairline border |
| `ListRow` | Row in a card: leading icon, title, subtitle (custom color for status), trailing slot, optional click |
| `RowDivider` | Inset hairline between rows |
| `SectionHeader` | Uppercase overline above a group, optional trailing slot |
| `EmptyState` | Icon, title, message, optional action |
| `StatusDot` / `StatusPill` | Status by `Tone` (`Active` accent, `Pending` warning + pulse, `Idle` gray, `Error`) |
| `Banner` | Problem or heads-up with colored border, icon, message and action slot |
| `Spinner` / `ProgressBar` | Indeterminate / determinate progress in accent |
| `Notice` | Short confirmation pill ("Paired with Pixel 9") |
| `TextInput` | One-line text field with a label, placeholder and optional error; accent border while focused |
| `SwitchRow` / `SliderRow` | Settings rows: toggle (whole row clickable) / labelled slider with value, optional description; round accent thumb on a pill track |
| `AppDialog` / `ConfirmDialog` | In-window dialog over a scrim (`centered` for picture-led dialogs such as the QR code) / destructive confirmation |
| `TopBar` | Back arrow, title, optional subtitle and actions |
| `QrCode` | Renders a `QrMatrix` on a white card with quiet zone |

Icons: stock Material "core" icons, plus `ThumbpadIcons` (`Computer`, `QrCode`, `Phone`,
`Touchpad`, `Lock`, `Download`, `Keyboard`, `VolumeUp`, `VolumeDown`, `VolumeMute`, `Power`, `Link`, `Copy`,
`Bluetooth`, `Headphones`, `Speaker`, `Mouse`, `Gamepad`)
built from `Glyphs` path data.

## Principles

1. **Dark canvas, one accent.** Mint means active/connected or the main action; never decoration.
2. **Hierarchy by weight and gray**, not size jumps.
3. **Touch targets ≥ 48 dp**, even when the glyph is smaller.
4. **The touchpad is the content.** On the touchpad screen everything but the pad stays quiet.
5. **Edge to edge** on Android: screens handle system-bar insets themselves.

## App icon

`docs/icon.svg` (mint touchpad with a fingertip on graphite) is the source. Rendered to
`desktop/icons/thumbpad.png` / `.ico` and `docs/*.png`; the Android adaptive icon
(`res/drawable/ic_launcher_*.xml`) redraws it as vectors, with a monochrome layer.
