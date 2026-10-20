# Loxy OS Design System & Framework UI Specification

> **Authority**: Loxy OS v1.0 (Baklava / AOSP 17)
> **Target Audience**: All subsystem & app specialists (Settings, Launcher3, SystemUI, Dialer, Messaging, etc.)

---

## 1. Executive Summary & Design Vision

The user requirement for Loxy OS specifies a hybrid design architecture:
- **Interactive Controls** (Radio buttons, sliders/seekbars, switches, checkboxes) must look like **clean, refined AOSP / Material 3 components** (proper 48dp touch targets, native thumb, track proportions).
- **Layout Structure, Theme, and Hierarchy** must be inspired by **Samsung One UI (One UI 7)**:
  - **Grouped squircle cards** with **22–24dp** corner radii.
  - **Large collapsible header area**: **Viewing Area** on the top ~38% of the screen, and **Interaction Area** in the bottom ~62% for effortless one-handed thumb reachability.
  - **Pill-shaped bottom bars** (56dp height, 28dp radius) and **category chips** (36dp height, 18dp radius).
  - **Bare tinted icons**: Category and preference icons sit directly on transparent backgrounds without ugly solid squares or colored circles.

---

## 2. Interactive Controls (Refined AOSP / Material 3)

All controls enforce standard Android accessibility guidelines with a **minimum 48dp touch target**.

### 2.1. Switch (`Widget.Material.CompoundButton.Switch`)
- **Track**: 52dp width × 32dp height, full pill shape (16dp corner radius).
  - Off: Neutral surface tint (`@color/switch_track_material`).
  - On: Theme accent color (`colorControlActivated`).
- **Thumb**:
  - Off: 16dp circular thumb centered in the track.
  - On: 24dp circular thumb (`colorControlActivated` / white tint).
- **XML Drawable**: `@drawable/switch_track_material`, `@drawable/switch_thumb_material_anim`.
- **Touch Target**: 52dp × 48dp.

### 2.2. SeekBar & Slider (`Widget.Material.SeekBar`)
- **Track**: 8dp height with 4dp rounded pill ends.
  - Background (unfilled): Neutral surface disabled/track tint.
  - Progress (filled): Theme accent (`colorControlActivated`).
- **Thumb**:
  - Rest: 20dp solid circle.
  - Pressed: 24dp solid circle (smooth spring animation).
- **Touch Target**: Full width × 48dp vertical touch area.
- **XML Drawable**: `@drawable/seekbar_track_material`, `@drawable/seekbar_thumb_material_anim`.

### 2.3. Radio Button (`Widget.Material.CompoundButton.RadioButton`)
- **Outer Ring**: 20dp diameter, 2dp stroke width.
- **Inner Dot**: 10dp filled circle when checked, tinted with `colorControlActivated`.
- **Touch Target**: 48dp × 48dp (`@drawable/control_background_40dp_material`).

### 2.4. Checkbox (`Widget.Material.CompoundButton.CheckBox`)
- **Box**: 18dp × 18dp rounded rectangle with 4dp corner radius.
- **Checked State**: Solid accent fill with crisp white checkmark vector.
- **Unchecked State**: 2dp stroke in neutral outline color.
- **Touch Target**: 48dp × 48dp.

---

## 3. Samsung One UI 7 Layout Hierarchy

### 3.1. Viewing Area vs Interaction Area
1. **Viewing Area (Top ~38%)**:
   - Height: Dynamic via `OneUICollapsingHeaderHelper.getViewingAreaHeight(context)` (clamped between 160dp and 280dp).
   - Contains a calm, large title (34sp, `sans-serif`), optional subtitle (14sp), and breathing space.
   - As the user scrolls up, the large title smoothly fades out over the first 60% of scroll, while the pinned toolbar title (18sp) fades in.
2. **Interaction Area (Bottom ~62%)**:
   - The first interactive card or list item starts comfortably in the lower half of the screen.
   - Everything can be operated with one thumb without stretching towards the top of the display.

### 3.2. Setup in Activity / Fragment
Use `OneUICollapsingHeaderHelper`:
```java
// Layout: @layout/oneui_collapsing_header_layout
AppBarLayout appBar = findViewById(R.id.app_bar);
CollapsingToolbarLayout collapsingToolbar = findViewById(R.id.collapsing_toolbar);
TextView largeTitle = findViewById(R.id.viewing_area_title);
TextView subtitle = findViewById(R.id.viewing_area_subtitle);

OneUICollapsingHeaderHelper.setup(
    appBar, collapsingToolbar, largeTitle, subtitle,
    "Display & Theme", "Customize screen and appearance"
);
```

---

## 4. Grouped Squircle Cards (22–24dp Corner Radii)

In Samsung One UI 7, related preferences and controls are grouped into squircle cards with **24dp corner radii**.

### 4.1. XML Drawables
Available in `SettingsLib` and `LoxyFrameworkOverlay`:
- `@drawable/oneui_card_grouped_single`: All 4 corners rounded at 24dp (use when group has 1 item).
- `@drawable/oneui_card_grouped_top`: Top corners rounded at 24dp, bottom corners square (0dp).
- `@drawable/oneui_card_grouped_middle`: All corners square (0dp) with top/bottom dividers.
- `@drawable/oneui_card_grouped_bottom`: Top corners square (0dp), bottom corners rounded at 24dp.

### 4.2. Programmatic Skia Superellipses
Using `LoxySquircleDrawable` from `LoxyCommon`:
```java
// Automatic corner masking based on position in group
Drawable cardBg = OneUICollapsingHeaderHelper.createGroupedCardDrawable(context, position, totalCount);
itemView.setBackground(cardBg);
```

---

## 5. Bare Tinted Icons (No Background Shapes)

The user explicitly mandated:
> "Bare tinted icons (no ugly solid squares or colored circles behind category icons in Settings)."

### 5.1. How It Works
- Solid background shapes and layers in `AdaptiveIcon` have their alpha set to 0.
- The 24dp vector glyph is extracted directly and tinted using the category color palette or theme accent.
- Inset padding is 0dp so glyphs render crisply at 24dp without being shrunk.

### 5.2. Using in Custom Views
```java
// Reusable bare icon styler from LoxyCommon:
Drawable bareIcon = LoxyIconStyler.styleBareIcon(context, rawIcon);
imageView.setImageDrawable(bareIcon);
```

---

## 6. Pill Bottom Bars & Category Chips

### 6.1. Floating Pill Bottom Bar
- Height: 56dp (`LoxyDesign.BOTTOM_BAR_HEIGHT`).
- Corner Radius: 28dp pill (`LoxyDesign.RADIUS_BOTTOM_BAR`).
- XML Layout: `@layout/oneui_pill_bottom_bar`.
- XML Drawable: `@drawable/oneui_pill_bottom_bar_bg`.

### 6.2. Category Chips
- Height: 36dp (`LoxyDesign.CHIP_HEIGHT`).
- Corner Radius: 18dp pill (`LoxyDesign.RADIUS_CHIP`).
- XML Layout: `@layout/oneui_category_chips_bar`.
- XML Drawable: `@drawable/oneui_category_chip_bg`.

---

## 7. Design Tokens Quick Reference (`LoxyDesign.java`)

| Token | Value | Description |
| :--- | :--- | :--- |
| `RADIUS_M` / `RADIUS_CARD` | 24dp | One UI 7 grouped squircle cards |
| `RADIUS_DIALOG` | 28dp | One UI 7 dialogs |
| `RADIUS_BOTTOM_BAR` | 28dp | Pill bottom navigation bar |
| `RADIUS_CHIP` | 18dp | Category chip |
| `VIEWING_AREA_RATIO` | 0.38f | Fraction of screen for Viewing Area |
| `TYPE_VIEWING_TITLE` | 34sp | Large Viewing Area headline |
| `CONTROL_TOUCH_TARGET` | 48dp | Minimum accessibility touch target |
| `RADIO_BUTTON_SIZE` | 20dp | Refined AOSP radio button |
| `CHECKBOX_SIZE` | 18dp | Refined AOSP checkbox |
| `SWITCH_WIDTH` / `HEIGHT` | 52dp / 32dp | Material 3 Switch dimensions |
| `SWITCH_THUMB_ON` / `OFF` | 24dp / 16dp | Material 3 Switch thumb sizes |
| `SLIDER_TRACK` | 8dp | Refined AOSP / M3 slider track |
| `SLIDER_KNOB` | 20dp | Refined AOSP / M3 slider thumb |
| `SLIDER_KNOB_PRESSED` | 24dp | Pressed slider thumb |
