# Responsive / adaptive design standard (all screens, all platforms)

Owner requirement (2026-11-29): every app must look consistent and precise on the smallest phone up to the biggest TV, tablets, foldables, desktop windows and split-screen, with correct sizes, spacing, margins, density, colors and RTL.

## Honest framing
"Exactly identical" is not the goal and not achievable (a 5" phone and a 75" TV need different layouts). The goal is: the SAME design language, tokens and components, adapted by rules, and PROVEN by a test matrix. Never scale everything proportionally to screen width (ScreenUtil-style): tablets become giant, TV text becomes unreadable, and nothing is guaranteed. Use breakpoints + max widths + tokens.

## 1. Units
- Android: dp for layout, sp ONLY for text. Flutter: logical pixels. Web: rem/clamp(). Never px, never fixed bitmap sizes.
- Vectors for icons/illustrations; raster assets in all density buckets; adaptive + monochrome launcher icon; TV banner 320x180.
- Colors from the theme only (light/dark/custom), contrast >= 4.5:1 (3:1 for large text), never hardcode in screens.

## 2. Window size classes (decide layout by the WINDOW, not the device)
Width: Compact < 600dp, Medium 600-839, Expanded 840-1199, Large 1200-1599, ExtraLarge >= 1600.
Height: Compact < 480dp, Medium 480-899, Expanded >= 900.
Use the app window size (it changes in split-screen, freeform, foldable unfolding, rotation, desktop resizing). Material 3 adaptive (`currentWindowAdaptiveInfo`) or the dependency-free `templates/responsive/Adaptive.kt` / `adaptive.dart`.
Form factor flags: TV (`UI_MODE_TYPE_TELEVISION`; Fire TV also reports it), desktop (large + mouse), phone/tablet by class.

## 3. Design tokens (one table, scaled by class)
- Spacing unit 4dp; scale 4/8/12/16/24/32/48/64. Multiplier: Compact 1.0, Medium 1.0, Expanded 1.125, Large 1.25, XL 1.5.
- Type: base scale (M3) times typeScale: phone 1.0, tablet 1.0-1.15, desktop 1.0-1.1, TV 1.35. Clamp 12sp-200sp. Support user font scale up to 2.0 without clipping (test it).
- Corner radius 8/12/16/24; icon 24/32/48; min touch target 48dp (phones/tablets); TV focus targets >= 56dp with visible focus ring and scale/elevation on focus.
- Screen padding: Compact 16dp, Medium 24, Expanded 32, Large+ 40; TV safe area = overscan 5%: 48dp left/right, 27dp top/bottom (user-adjustable "screenPad" setting).
- Max content width: reading text 640-720dp; forms 560dp; dashboards 1200dp; center the rest. Never stretch a text column across a 1920dp window.

## 4. Layout rules
- Build with weights/fractions/flow (`weight`, `fillMaxWidth(fraction)`, `FlowRow`, `LazyVerticalGrid(GridCells.Adaptive(minSize))`, `aspectRatio`, `BoxWithConstraints`), never absolute offsets.
- Canonical layouts: list-detail (>= Medium), supporting pane (>= Expanded), navigation switching bottom bar (Compact) -> rail (Medium) -> drawer (Expanded+).
- Every screen must define its behavior for Compact / Medium / Expanded / Large+ and for TV in a short table in its KDoc/README. Example (prayer times): phone portrait = vertical list, phone landscape/tablet portrait = 2x3 grid, tablet landscape/TV = one row of 6 cards.
- Orientation, foldable hinge/posture, display cutouts, edge-to-edge with `WindowInsets.safeDrawing`, split-screen thirds, multi-window, desktop window resize: all must work without restart.
- RTL: `start/end` never `left/right`, mirror icons that imply direction, digits stay LTR; test ar + de (long words) on every class.
- Input: touch, D-pad/remote (focus order, no focus traps, default focus), mouse hover/right-click, keyboard shortcuts on desktop, stylus. Same actions reachable by all inputs.
- Text: never fixed-height text containers; allow wrapping (maxLines + ellipsis where intended); no layout that breaks at font scale 2.0 or "display size: largest".

## 5. Reference device matrix (dp, portrait x landscape where relevant)
| Class | Test sizes |
|---|---|
| Small phone | 320x568 (min), 360x640 |
| Phone | 360x800, 412x915; landscape 800x360, 915x412 |
| Foldable | 360x800 closed, ~673x841 unfolded, hinge posture |
| Tablet | 600x960 (8"), 800x1280 (10-11"), landscape 1280x800 |
| Desktop / Chromebook window | 1024x768, 1440x900, 1920x1080, resized/split 1/2 and 1/3 |
| TV | 960x540 (1080p UI; 4K devices normally still expose 960x540dp), 1280x720 |
| Stress | font scale 1.3 / 2.0, display size largest, RTL (ar), German, dark/light |
Check real values on a device with `adb shell wm size; adb shell wm density`.

## 6. Verification (this is what makes it "precise")
1. Previews: `@PreviewScreenSizes`, `@PreviewFontScale`, `@PreviewLightDark`, RTL preview for every screen.
2. JVM screenshot tests in CI (Roborazzi or Paparazzi) for each screen x {320x568, 412x915, 800x1280, 1280x800, 960x540, 1920x1080} x {ltr/en, rtl/ar, de} x {font 1.0, 2.0}; assert no overflow/clipping; goldens committed; CI fails on diff. (Add the dependency + first run on CI; goldens are recorded once and reviewed by the owner.)
3. Owner spot checks on real devices: Fire TV, phone, tablet (or Android Studio "Resizable" emulator for phone/foldable/tablet/desktop).
4. Report in each stage which classes were verified by CI/screenshots and which only by reasoning (working agreement).

## 7. Implementation checklist for every app
- [ ] `Adaptive` provider at the root; screens read tokens, never raw numbers
- [ ] Layout rule table per screen (5 classes + TV)
- [ ] Max content widths + safe paddings applied
- [ ] Insets / overscan handled, edge-to-edge
- [ ] Font scale 2.0, RTL, German long text verified
- [ ] Focus/D-pad, touch targets, hover verified
- [ ] Screenshot matrix in CI (when added) green
