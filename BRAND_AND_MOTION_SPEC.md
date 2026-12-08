# m-scan Brand Identity, Asset & Motion Specification

## 1. Brand Identity
- **Name**: `m-scan` (monoline document scanner for receipts, IDs, and paperwork)
- **Tone**: Clean, calm, trustworthy, fast. Flat monoline geometry with zero gradients, shine, neon, or 3D effects.
- **Colors**:
  - **Ink**: `#111827`
  - **Paper**: `#F8FAFC`
  - **Accent Orange**: `#FF5A36` (reserved strictly for fold corner, scan line, and primary focal cues)
  - **Muted (Dark)**: `#94A3B8`
  - **Muted (Light)**: `#475569`
- **Typography**: `Space Grotesk` (weights `500` Medium and `700` Bold), `-0.035em` letter spacing on the `"m-scan"` wordmark (`app/src/main/res/font/space_grotesk.ttf`).

---

## 2. Logo SVGs (`120x120` grid, stroke `6.5`, round caps & joins)

### Light (`res/drawable/ic_mscan_logo_light.xml`)
```xml
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 120" width="120" height="120">
  <polygon points="72,14 94,36 72,36" fill="#FF5A36"/>
  <path d="M72 14 H30 V106 H94 V36 L72 14" fill="none" stroke="#111827" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/>
  <path d="M44 86 V58 M44 68 a9 9 0 0 1 18 0 V86 M62 68 a9 9 0 0 1 18 0 V86" fill="none" stroke="#111827" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/>
</svg>
```

### Dark (`res/drawable/ic_mscan_logo_dark.xml`)
```xml
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 120" width="120" height="120">
  <polygon points="72,14 94,36 72,36" fill="#FF5A36"/>
  <path d="M72 14 H30 V106 H94 V36 L72 14" fill="none" stroke="#F8FAFC" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/>
  <path d="M44 86 V58 M44 68 a9 9 0 0 1 18 0 V86 M62 68 a9 9 0 0 1 18 0 V86" fill="none" stroke="#F8FAFC" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/>
</svg>
```

### Monochrome (`res/drawable/ic_mscan_logo_mono.xml`)
```xml
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 120" width="120" height="120">
  <polygon points="72,14 94,36 72,36" fill="#111827" fill-opacity="0.20"/>
  <path d="M72 14 H30 V106 H94 V36 L72 14" fill="none" stroke="#111827" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/>
  <path d="M44 86 V58 M44 68 a9 9 0 0 1 18 0 V86 M62 68 a9 9 0 0 1 18 0 V86" fill="none" stroke="#111827" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/>
</svg>
```

### Orange-Square App Icon Variant (`res/drawable/ic_mscan_logo_orange_square.xml`)
```xml
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 120" width="120" height="120">
  <rect width="120" height="120" rx="24" fill="#FF5A36"/>
  <g transform="translate(21.6,21.6) scale(0.64)">
    <polygon points="72,14 94,36 72,36" fill="#111827"/>
    <path d="M72 14 H30 V106 H94 V36 L72 14" fill="none" stroke="#111827" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/>
    <path d="M44 86 V58 M44 68 a9 9 0 0 1 18 0 V86 M62 68 a9 9 0 0 1 18 0 V86" fill="none" stroke="#111827" stroke-width="6.5" stroke-linecap="round" stroke-linejoin="round"/>
  </g>
</svg>
```

---

## 3. Android App Icon Matrix
- **Adaptive Icon**: `mipmap-anydpi-v26/ic_launcher.xml` & `ic_launcher_round.xml`
  - Background: `#111827` (`res/drawable/ic_launcher_background.xml`)
  - Foreground: White `#F8FAFC` mark centered at ~64% visible icon size with `#FF5A36` fold (`res/drawable/ic_launcher_foreground.xml`)
  - Monochrome: Android 13+ themed icon (`res/drawable/ic_launcher_monochrome.xml`)
- **Legacy Density PNGs (`ic_launcher.png` & `ic_launcher_round.png`)**:
  - `mdpi`: `48x48`
  - `hdpi`: `72x72`
  - `xhdpi`: `96x96`
  - `xxhdpi`: `144x144`
  - `xxxhdpi`: `192x192`

---

## 4. Splash Animation Timeline (~2.35 s, `SplashScreen.kt`)
1. `0.15 s -> 1.00 s` (`850 ms`, `cubic-bezier(0.42, 0, 0.58, 1)`): Page outline draws itself via `PathMeasure`.
2. `0.75 s -> 1.00 s` (`250 ms`, `cubic-bezier(0, 0, 0.2, 1)`): `#FF5A36` fold slides in from top-right (`+22, -22 -> 0, 0`).
3. `0.85 s -> 1.55 s` (`700 ms`, `cubic-bezier(0.42, 0, 0.58, 1)`): Lowercase `"m"` draws via `PathMeasure`.
4. `1.55 s -> 2.40 s` (`850 ms`, `cubic-bezier(0.42, 0, 0.58, 1)`): One `#FF5A36` horizontal scan line sweeps top-to-bottom across the page, fading cleanly in/out.
5. `1.70 s` (`360 ms`, `cubic-bezier(0.16, 1, 0.3, 1)`): `"m-scan"` wordmark rises `12dp -> 0dp` and fades in; `1.90 s`: tagline rises and fades in.
- **No percentage counter**. Leaves as soon as `introFinished && isAppReady`. Displays a slim `2dp` `#FF5A36` indeterminate bar only if loading exceeds the intro.
- **Reduce Motion**: Immediately renders finished static logo, wordmark, and tagline with zero animation.

---

## 5. In-App Motion Spec (`MScanMotion` in `Theme.kt`)
| Interaction | Target & Spec | Duration |
| :--- | :--- | :--- |
| **Scan / action button press** | Scale to `0.96f` (`Modifier.pressScale`) | `120 ms` |
| **Document detected** | `#FF5A36` outer corner brackets snap onto detected quad | `200 ms` |
| **Scan saved** | List card slides into place (`animateItem`) + calm `"Saved"` toast | `250 ms` |
| **Screen / tab transitions** | Restrained fade + subtle horizontal slide (no looping motion) | `200–240 ms` |
