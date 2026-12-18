# Design System — Foglia (Android)

<!-- impeccable:design-schema 1 -->

## Visual World: Mercato & Foglia

An editorial-free, high-clarity Android kitchen utility inspired by Italian market produce labels (*listini*) and fresh botanical clarity. Built to look curated and distinct **without requiring food photography**, while maximizing arm's-length legibility and messy-hand ergonomics in Cook Mode.

- **Platform:** Native Android (Material Design 3 / Jetpack Compose)
- **Themes:** First-class Light (Daylight Kitchen) and Dark (Evening / Under-Cabinet Low Glare)
- **Accessibility:** Minimum `48×48 dp` touch targets (`64 dp` primary step buttons in Cook Mode), `sp`-scaled typography tested at `1.0x` and `1.2x`, WCAG AA+ contrast (`≥ 4.5:1` body, `≥ 3:1` large text) across both schemes.

---

## Color Roles (Material Design 3)

| Role | Light (Daylight Kitchen) | Dark (Evening Kitchen) | Usage |
|---|---|---|---|
| `background` | `#F3F5EF` | `#111613` | App canvas, Cook Mode stage |
| `surface` | `#F8FAF5` | `#161D18` | Recipe rows, sheets, top/bottom bars |
| `surfaceContainerLow` | `#ECF1E6` | `#1C251F` | Search bar, time medallions, hover state |
| `surfaceContainer` | `#E3EAE0` | `#222E26` | Filter chips, steppers, secondary buttons |
| `surfaceContainerHigh` | `#D8E2D4` | `#2A382F` | Inactive Cook Mode step ticks |
| `onSurface` | `#16241B` | `#EBF0E8` | Primary headings, active step copy |
| `onSurfaceVariant` | `#44564A` | `#A8B8AC` | Metadata, secondary labels, placeholders |
| `outlineVariant` | `#CBD5C5` | `#2D3C32` | 1dp structural hairlines, ingredient dividers |
| `primary` | `#205B3C` | `#7CD49E` | Structural primary actions, checked states, Next step |
| `onPrimary` | `#FFFFFF` | `#082E19` | Text/icons on primary |
| `primaryContainer` | `#CBE8D5` | `#1A452D` | Selected chips, active nav pill, Wakelock ON |
| `onPrimaryContainer` | `#0B331E` | `#C8EED6` | Text/icons on primaryContainer |
| `tertiary` (Kitchen Accent) | `#C84718` | `#FF875A` | Active timers, "Incolla da AI" FAB, "Inizia a cucinare" CTA |
| `onTertiary` | `#FFFFFF` | `#3D1100` | Text/icons on accent |
| `tertiaryContainer` | `#FCE0D3` | `#5C220B` | Floating live timer capsules, inline timer chips |
| `onTertiaryContainer` | `#5A1C05` | `#FFD8C8` | Text/icons on accent container |

### Category Indicators
- **Primi:** `#205B3C` (Light) / `#7CD49E` (Dark)
- **Secondi:** `#2D5A7B` (Light) / `#8AC4EE` (Dark)
- **Dolci:** `#A34A28` (Light) / `#F4A582` (Dark)
- **Antipasti:** `#9C6B14` (Light) / `#E9C46A` (Dark)
- **Contorni:** `#4B7A2C` (Light) / `#A3D977` (Dark)
- **Piatti unici:** `#6B468E` (Light) / `#C5A3E6` (Dark)
- **Colazioni:** `#9E425D` (Light) / `#F2B5C4` (Dark)
- **Zuppe:** `#8E443D` (Light) / `#F09C94` (Dark)
- **Bevande:** `#1D6E75` (Light) / `#6FD6DF` (Dark)

---

## Typography Scale

- **Display / Headings / Numerals:** `Bricolage Grotesque` (500, 600, 700) — warm-geometric character with crisp arm's-length legibility.
- **UI Body / Labels / Controls:** `Manrope` (400, 500, 600, 700) — clean Android UI clarity.
- **Tabular Figures:** `font-variant-numeric: tabular-nums` (`fontFeatureSettings = "tnum"` in Compose) enforced on all cook-time medallions, ingredient doses, and live timer countdowns.

| Material Role | Font | Size (`sp`) | Line Height | Weight | Tracking | Usage |
|---|---|---|---|---|---|---|
| `displaySmall` | Bricolage Grotesque | `38sp` | `1.0` | 700 | `-0.03em` | Timers Hub big countdown |
| `headlineMedium` | Bricolage Grotesque | `28sp` | `1.12` | 700 | `-0.025em` | Recipe Detail title |
| `headlineSmall` | Bricolage Grotesque | `24sp` | `1.34` | 600 | `-0.02em` | Cook Mode active step text |
| `titleLarge` | Bricolage Grotesque | `20sp` | `1.2` | 700 | `-0.02em` | Sheet headers, time medallion numerals |
| `titleMedium` | Bricolage Grotesque | `17sp` | `1.2` | 600 | `-0.015em` | Recipe row title, primary CTAs |
| `bodyMedium` | Manrope | `14.5sp` | `1.5` | 500 | `0` | Ingredient names, step previews |
| `labelLarge` | Manrope | `13.5sp` | `1.2` | 700 | `0` | Chips, contextual ingredient pills |
| `labelSmall` | Manrope | `12sp` | `1.2` | 600 | `0` | Bottom Navigation labels, source tags |

---

## Signature Components & Ergonomics

1. **Photo-Ready & Photo-Optional Recipe Row**: When a recipe has a photo, it leads with a `64×64 dp` rounded thumbnail carrying a compact bottom-right tabular time pill (`18'`); when no photo exists yet, it falls back seamlessly to the `64×64 dp` **Time Medallion** (`15 min`) with identical alignment.
2. **Detail Hero Photo Slot**: A compact `188 dp` rounded hero image with an unobtrusive `"Cambia foto"` pill; recipes without a photo show a single quiet `48 dp` dashed `"Aggiungi una foto del piatto"` action bar instead of an empty placeholder box.
3. **2-Tab LLM Import & Prompt Template Sheet**: Material 3 Modal Bottom Sheet triggered by the single Extended FAB (`Incolla da AI`) or Android `ACTION_SEND` Share Sheet.
   - **Tab 1 (`Incolla ricetta`)**: Live parser supporting both the strict Foglia format (`Categoria: ...`, `[timer: X min]`) and free-form LLM markdown fallback.
   - **Tab 2 (`Prompt per AI`)**: Generates and copies with one tap either a single-dish prompt (with dish-name field) or a reusable system instruction for ChatGPT Custom Instructions / Gemini Gems / Claude Projects.
4. **Fixed-Rail Ingredient List**: 3-column grid (`28dp` checkbox · `82dp` right-aligned tabular dose · fluid ingredient name) with `48dp` minimum row height.
5. **Calibrated Step-Tick Rail (Cook Mode)**: Top progress bar with tappable hairline ticks (`6dp` inactive/done, `10dp` active in persimmon accent) paired with a one-tap `FLAG_KEEP_SCREEN_ON` (Wakelock) toggle.
6. **Contextual Step Ingredients + Inline Timers**: Each Cook Mode step surfaces only the scaled ingredients used in that step plus an oversized `54dp` tappable timer pill extracted directly from step durations.
7. **Messy-Hand Footer (Cook Mode)**: Two `64dp`-tall navigation buttons (`Indietro` / `Prossimo`) plus full-canvas horizontal swipe gestures (`HorizontalPager` in Compose), paired with a quick **`Nota`** trigger to jot down process tips for future-you on the current step.
8. **Personal Notes ("Appunti per il me del futuro")**: Attachable at the recipe level (quiet tonal card in Detail) and on any individual step (high-legibility `primaryContainer` callout directly under the step text in Cook Mode).
9. **Quick Edit Sheet**: Pencil action in Detail top bar opens a fast Material 3 sheet to tweak title, time, servings, category, ingredients, steps (`[timer: X min]`), or delete the recipe.

---

## Jetpack Compose Implementation Notes

- **Navigation:** `NavigationBar` (compact `< 600dp`) switching automatically to `NavigationRail` on tablets/foldables; predictive system Back supported via `BackHandler`.
- **Wakelock:** `DisposableEffect` setting `window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)` while Cook Mode is active.
- **Timers:** Foreground `Service` with ongoing notification channel (`NotificationCompat.Builder`) so timers continue ringing even if the user leaves the app.
- **Share Sheet:** Register `<intent-filter>` for `android.intent.action.SEND` (`text/plain`) in `AndroidManifest.xml` to open the LLM parser directly from ChatGPT, Gemini, or Claude.
- **Local Backup (Zero-Account):** Use Android Storage Access Framework (`ActivityResultContracts.CreateDocument("application/json")` & `OpenDocument`) to export/import the entire Room database (recipes, personal notes, photo URIs) to local storage or Google Drive.
