# Kanata design system: Ambient Liquid

Kanata's interface is a lit space. Every screen sits over an **atmosphere** (a background colour with soft ambient light), content rests on **solid surfaces**, and only the things that float (navigation, search, controls, sheets) are **glass**. Which atmosphere the app wears, and how Home is arranged, adapt from day to day; where things are never does.

Read this before adding or restyling a screen. All paths are under `app/src/main/`. The UI is classic Android views (XML layouts, view binding, fragments). There is no Jetpack Compose.

## Principles

1. **Four layers, in this order.** Background (atmosphere, artwork) → content (solid surfaces, text) → floating surfaces (glass bars, search, controls) → overlays (sheets, dialogs, player controls). A view belongs to exactly one.
2. **Glass is for things that float.** Lists, settings and long text sit on solid surfaces (`bg_surface_card`). A screen has at most two or three live-blurred surfaces.
3. **What adapts and what never does.** Colour, light, and the order and presentation of Home's content adapt. Navigation, the position of controls, type sizes and every action's place are fixed.
4. **One accent per theme.** `colorPrimary` marks the primary action and selection; `colorSecondary` marks progress and links. Both come from the atmosphere (or the accent the user pinned). Never hard-code a brand colour in a layout.
5. **Readability beats effect.** Text on glass keeps 4.5:1. Every glass tint has an opaque fallback. Artwork under text gets a scrim.
6. **Motion explains, then stops.** Short fades and rises, one sliding indicator, parallax on one image. No overshoot, nothing that loops, nothing that delays a tap.

## Atmospheres

Seven curated atmospheres, each with a light and a dark rendition: **Midnight**, **Aurora**, **Sunset**, **Mist**, **Obsidian**, **Ocean**, **Editorial**. An atmosphere is a theme overlay that supplies these attributes (`res/values/attr.xml`):

| Attribute | What it is |
|---|---|
| `kanataBackground`, `kanataBackgroundClear` | Page background, and the same colour fully transparent (for fades) |
| `kanataSurface`, `kanataSurfaceRaised` | Solid content surfaces |
| `kanataGlowA`, `kanataGlowB`, `kanataGlowStyle` | The two ambient lights and how they are placed (corner key light, top band, horizon, soft wash, monochrome lift) |
| `kanataGlassTint`, `kanataGlassTintStatic`, `kanataGlassTintSheet` | Glass over a live blur, frosted glass, sheets and dialogs |
| `kanataHairline` | Edges of solid surfaces and dividers |
| `kanataAccent`, `kanataOnAccent`, `colorPrimary`, `colorSecondary` | The accent pair |

**Use the attributes, not colours:** `?attr/kanataBackground`, never `@color/bg`. Old colour names still exist for the TV screens but new layouts must not use them.

The palettes are generated: edit the tables in `tools/gen_atmospheres.py` and run `python tools/gen_atmospheres.py app/src/main/res`. It writes `values/atmospheres.xml`, `values-night/atmospheres.xml` and the two `accents.xml`. `Base.Theme.Kanata.Material` / `.Leanback` carry the Midnight values so screens that are never overlaid (TV) still resolve every attribute.

### How an atmosphere reaches a screen

`Appearance.init` (called from `App.onCreate`) registers an activity callback that runs inside every `Activity.onCreate`, before the layout is inflated. It applies the atmosphere overlay, then the pinned accent overlay if there is one, then sets the window background to an `AmbientDrawable`. Nothing per-screen is needed.

- **Dialogs:** `DialogTheme` deliberately has no parent. A dialog's theme is laid over a copy of its activity's theme, so it keeps the atmosphere. Do not give it a `Theme.*` parent.
- **Night mode** is set in `App.onCreate`, before the first activity, so activities are created once in their final colours.
- **The player and both readers** keep their own dark canvas and get no ambient background.

### Ambient light (`appearance/AmbientDrawable.kt`)

The light is painted once into a bitmap an eighth of the screen's size and stretched, so a frame costs one textured quad. It is repainted only when bounds or colours change.

- `tintTo(color)` shifts the light towards a piece of artwork (Home's featured title, the details screen's cover). `ArtworkColor` extracts that colour from a 24px decode through Glide's cache and remembers it per URL.
- `topLight = false` for screens that open with full-bleed artwork. The artwork fades into the plain background colour, and light behind that edge would show as a seam. Home (cinematic), the Watch and Read tabs and the details screen do this.

## The Adaptive Experience Engine (`appearance/Appearance.kt`)

| Decision | When | From what | Kept |
|---|---|---|---|
| Atmosphere | First launch of a calendar day | The date (seeds the pick), yesterday's atmosphere (never repeated), the hour, atmospheres the user has picked by hand | For the whole day |
| Home composition | The first time Home has its content in a process | What content exists, the composition used last time (skipped), how much the user has watched and read | Until the process ends |

Both are deterministic for a session, read synchronously from one small preferences file (`appearance`), and never change while a screen is showing, so nothing flickers and the first frame is not delayed. Interaction history is two counters and the last tab; it stays on the device and can be cleared in Settings → Privacy.

**Home compositions** (`HomeLayout`): Cinematic, Editorial, Artwork, Continue, Discovery, For you. A composition chooses the featured title, one of three hero presentations (`home_hero_cinematic`, `_editorial`, `_artwork`), and the order and card style of the sections. Continue needs something in progress, For you needs recommendations, Discovery needs its genre list; a composition whose content is missing is not offered.

**Appearance Studio** (Settings → Appearance): atmosphere and daily rotation, accent, glass intensity (Solid, Balanced, Clear), ambient light, motion effects, Home layout and automatic composition. Choosing an atmosphere or a layout by hand pins it and turns the rotation off. A theme-level change recreates only the Studio; screens beneath it recreate when returned to.

## Tokens

| File | What's in it |
|---|---|
| `res/values/atmospheres.xml`, `accents.xml` (+ `values-night`) | Generated palettes |
| `res/values/glass_tokens.xml` (+ `values-night`) | Glass edges, sheen, ripple, radii (`glass_radius_small` 14, `glass_radius` 20, `glass_radius_large` 28, `glass_radius_pill`), blur radii, press animation, the fixed player glass |
| `res/values/design_tokens.xml` (+ `values-night`) | Spacing on a 4dp grid (`space_xxs` … `space_4xl`, gutter `space_xl` = 20dp), `touch_target` 48dp, text emphasis, scrims, motion durations (140, 220, 320ms), elevation |
| `res/values/type.xml` | The type scale |

### Type

Poppins throughout. The alternative considered was the system sans for body text; it was rejected because some three hundred labels in existing layouts set Poppins weights directly, and mixing two families line by line looked worse than one family used with more restraint. The refinement is in weight and tracking instead: display sizes are semi-bold with tight tracking, body and captions have none added.

| Style (`style="@style/…"`) | Use |
|---|---|
| `Kanata.Text.Hero` 36sp | The one editorial line of a screen: a featured title, the greeting, a screen title |
| `Kanata.Text.Display` 32sp | Large titles in tighter spaces |
| `Kanata.Text.Headline` 22sp | A card's main title, dialog titles |
| `Kanata.Text.Section` 20sp | Section headers |
| `Kanata.Text.Subtitle` 15sp | Row and card titles |
| `Kanata.Text.Body` 14sp | Text |
| `Kanata.Text.Meta` 13sp, `Kanata.Text.Caption` 12sp | Secondary lines |
| `Kanata.Text.Overline` 11sp caps | Labels above a title, group labels |

Apply text styles with `style=`, not `android:textAppearance`: the theme's default font and colour outrank a text appearance on a plain `TextView`.

## Components

### Layer 2: solid surfaces

| Piece | Use |
|---|---|
| `bg_surface_card`, `bg_surface_card_large`, `bg_surface_pill` | Solid surface with a hairline edge |
| `Kanata.Settings.Group` + `.Label`, `.Divider`, `Widget.Kanata.Settings.Row`, `.Switch`, `Kanata.Settings.ChoiceRow` / `.Choice`, `.FeatureRow` | Grouped settings: a caps label, then rows on one surface |
| `item_media_compact` | The standard poster card (rows, grids, lists) |
| `item_home_poster`, `_continue`, `_spotlight`, `_ranked`, `_row` | Home's card styles (`home/HomeRowAdapter.kt`, `CardStyle`) |
| `home_section` | A Home section: title, optional subtitle, "see all", a row |

### Layer 3: glass (`java/app/kanata/glass/`)

| View | Use |
|---|---|
| `GlassContainer` | Any floating panel. `app:glassBlurTarget` names the view it floats over; without one it is frosted |
| `GlassBottomBar` + `appearance/KanataTabBar` | The main tab bar: icon and label per tab, a lens that slides to the selected one |
| `GlassTopBar`, `GlassNavigationBar`, `GlassCard`, `GlassButton` | As before |
| `Kanata.BackButton`, `Kanata.FloatingIcon` | Round controls: back, search, profile |

`GlassRenderer` draws the blurred backdrop (quarter resolution, only the area under the glass), the tint, a top sheen, a dark outer hairline, and a **lit rim**: an inner edge that is bright along the top, fades down the sides and returns faintly at the bottom, which is what makes the surface read as thick glass. Glass intensity from the Appearance Studio is applied here: Solid never blurs, Clear lowers the tint's opacity.

Static frosted shapes for views that are not a `GlassContainer`: `bg_glass_card`, `_small`, `_pill`, `_circle`, `_popup`, `_dialog`, `_sheet`, `_sheet_handle`; `bg_player_glass_circle` / `_pill` over video and pages.

### Layer 4: overlays

Extend `app.kanata.BottomSheetDialogFragment` for sheets (glass sheet, handle, blur behind). Use `AlertDialog.Builder(context, R.style.DialogTheme)` for dialogs.

### Over artwork

`scrim_hero` melts the foot of a hero image into the background. `scrim_bottom` and `scrim_top` keep light text readable over any image. `bg_badge` is the small dark pill for a score.

## Navigation

- **Tabs** (Watch, Home, Read, Feed) never move. The top row of every tab holds its floating control in the same place: search and profile on Watch, Home and Read; the section switch on Feed.
- **The now-playing island** rests in a row of its own just under that top row on the main screen, and does not appear on Search, where the field lives.
- **Pushed screens** have a round back button top-left and a large title under it.
- Back, predictive or not, always does what Android expects; nothing here intercepts it.

## Motion

| Where | What |
|---|---|
| Tab switch | The lens slides (220ms); content fades and rises 12dp |
| Home sections | Rise 20dp and fade in once, the first time they have content |
| Home hero (cinematic) | Artwork moves at 45% of scroll speed: one translation per frame |
| Ambient light | 700ms shift towards the featured artwork's colour |
| Press | Glass scales to 0.96 |
| Screens | Fade with a 3% scale |

All of it is off when the user turns Motion effects off or the system's animator scale is zero (`Appearance.motionEnabled`). Poster rows still follow the older "Layout animations" setting.

## Blur, performance and fallbacks

| Situation | What glass does |
|---|---|
| Android 12+ with a blur target | Live blur of the area under the glass, quarter resolution, redrawn only when the target changes |
| Android 11 and older, no target, software rendering, Battery Saver, or glass set to Solid | Frosted: the more opaque static tint |
| Dialogs and sheets | System cross-window blur on Android 12+ when allowed, otherwise a deeper dim |
| Video | Always frosted |

Rules: no live blur in list items; Home's rows share one `RecycledViewPool` and prefetch four cards; artwork colour is extracted once per URL from a 24px decode; the engine does no work on the main thread beyond reading its preferences.

## Screen inventory

**Rebuilt in the Ambient Liquid pass**

| Screen | What changed |
|---|---|
| Every screen | Atmosphere attributes, ambient window background, ivory text in the dark, lit glass rim, glass intensity |
| Main navigation | New floating tab bar with icon, label and sliding lens |
| Home | New screen for signed-in and signed-out users: floating search and profile, three hero presentations, six compositions, five card styles, sign-in card, library tiles |
| Watch and Read tabs | Floating search pill and profile, section titles, gutters, poster card |
| Search | Glass field with back and filter, quick chips, recent searches, genre suggestions, empty state |
| Settings | Regrouped into Appearance, Playback, Reading, Downloads, Notifications, Account, Privacy, Advanced, About on solid surfaces; account, downloads and island controls added to the page |
| Appearance Studio | New |
| Feed | Section switch as a floating glass control |
| Details | Ambient light tinted by the cover; Info tab sits on the atmosphere |

**Follow the new system through tokens and theme, layout unchanged:** details header and tabs, episode and chapter lists, video player, manga reader, novel reader, player/reader/interface settings pages, lists, calendar, genres, character, studio, user profile, community posts, all sheets and dialogs.

**Not redesigned:** Android TV (`tv_*`). Leanback has its own theme and focus behaviour and needs a TV to test on.

## Known limitations

- **Signed-in content was not seen on a device.** Continue rows, recommendations, library tiles and the Continue and For you compositions need an AniList login. They were checked by build and by reading the code paths only.
- **Readers were not opened on a device** in this pass (no working manga source on the test emulator). The player was.
- **Tested on Android 14 only**, on a software-rendered emulator. Older versions take the frosted fallbacks by design, but that was not run. Frame rate and memory were not profiled, since a software-rendered emulator says nothing useful about either.
- **No shared-element transitions.** Covers have transition names, but the list-to-details transition is still the screen fade.
- **Glass intensity does not reach static frosted drawables** (`bg_glass_*`). It applies to everything drawn by `GlassRenderer`.
- **`android:clipToOutline` in styles works from Android 12.** On older versions a pressed row's ripple reaches a settings group's square corner.
