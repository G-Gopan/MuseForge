---
name: MuseForge
colors:
  surface: '#111318'
  surface-dim: '#111318'
  surface-bright: '#37393f'
  surface-container-lowest: '#0c0e13'
  surface-container-low: '#1a1b21'
  surface-container: '#1e1f25'
  surface-container-high: '#282a2f'
  surface-container-highest: '#33353a'
  on-surface: '#e2e2e9'
  on-surface-variant: '#cbc3d7'
  inverse-surface: '#e2e2e9'
  inverse-on-surface: '#2e3036'
  outline: '#958ea0'
  outline-variant: '#494454'
  surface-tint: '#d0bcff'
  primary: '#d0bcff'
  on-primary: '#3c0091'
  primary-container: '#a078ff'
  on-primary-container: '#340080'
  inverse-primary: '#6d3bd7'
  secondary: '#4cd7f6'
  on-secondary: '#003640'
  secondary-container: '#03b5d3'
  on-secondary-container: '#00424e'
  tertiary: '#ffb869'
  on-tertiary: '#482900'
  tertiary-container: '#ca801e'
  on-tertiary-container: '#3f2300'
  error: '#ffb4ab'
  on-error: '#690005'
  error-container: '#93000a'
  on-error-container: '#ffdad6'
  primary-fixed: '#e9ddff'
  primary-fixed-dim: '#d0bcff'
  on-primary-fixed: '#23005c'
  on-primary-fixed-variant: '#5516be'
  secondary-fixed: '#acedff'
  secondary-fixed-dim: '#4cd7f6'
  on-secondary-fixed: '#001f26'
  on-secondary-fixed-variant: '#004e5c'
  tertiary-fixed: '#ffdcbb'
  tertiary-fixed-dim: '#ffb869'
  on-tertiary-fixed: '#2c1700'
  on-tertiary-fixed-variant: '#673d00'
  background: '#111318'
  on-background: '#e2e2e9'
  surface-variant: '#33353a'
typography:
  headline-lg:
    fontFamily: Inter
    fontSize: 28px
    fontWeight: '700'
    lineHeight: 36px
    letterSpacing: -0.02em
  headline-md:
    fontFamily: Inter
    fontSize: 22px
    fontWeight: '600'
    lineHeight: 28px
    letterSpacing: -0.01em
  headline-sm:
    fontFamily: Inter
    fontSize: 18px
    fontWeight: '600'
    lineHeight: 24px
  title-lg:
    fontFamily: Inter
    fontSize: 16px
    fontWeight: '600'
    lineHeight: 22px
  title-md:
    fontFamily: Inter
    fontSize: 14px
    fontWeight: '600'
    lineHeight: 20px
  body-lg:
    fontFamily: Inter
    fontSize: 16px
    fontWeight: '400'
    lineHeight: 24px
  body-md:
    fontFamily: Inter
    fontSize: 14px
    fontWeight: '400'
    lineHeight: 20px
  body-sm:
    fontFamily: Inter
    fontSize: 12px
    fontWeight: '400'
    lineHeight: 16px
  label-lg:
    fontFamily: Inter
    fontSize: 14px
    fontWeight: '600'
    lineHeight: 20px
    letterSpacing: 0.01em
  label-md:
    fontFamily: Inter
    fontSize: 12px
    fontWeight: '500'
    lineHeight: 16px
    letterSpacing: 0.02em
  label-sm:
    fontFamily: Inter
    fontSize: 11px
    fontWeight: '500'
    lineHeight: 14px
    letterSpacing: 0.04em
rounded:
  sm: 0.25rem
  DEFAULT: 0.5rem
  md: 0.75rem
  lg: 1rem
  xl: 1.5rem
  full: 9999px
spacing:
  gutter: 0.75rem
  margin: 1rem
  space-xs: 0.25rem
  space-sm: 0.5rem
  space-md: 1rem
  space-lg: 1.5rem
  space-xl: 2rem
---

## Brand & Style

MuseForge is an AI-powered music creation studio built for Android mobile devices. Its target audience spans bedroom producers, songwriters, and beatmakers who want studio-grade generative tools in a fast, pocket-sized interface. The UI should evoke focus, creative flow, and tactile precision—feeling like a modern hardware synthesizer paired with an intelligent assistant.

This design system adopts a **Corporate / Modern (Material 3)** foundation infused with **High-Contrast / Bold** accents. Deep charcoal surfaces eliminate glare during late-night sessions, while electric violet and cyan highlights direct attention to active waveforms, transport controls, and primary generative actions.

## Colors

The palette is anchored in a true dark-mode environment designed to maximize contrast for audio waveforms, timelines, and generative controls.

- **Background & Surfaces:** The primary canvas uses deep charcoal (`#0E1015`), while elevated cards, bottom sheets, and track lanes step up to `#181B22`.
- **Text Hierarchy:** Primary labels, track titles, and active timestamps use crisp white (`#FFFFFF`). Secondary metadata, BPM readouts, and inactive controls use muted gray (`#9CA3AF`).
- **Accents & Gradients:** Electric violet (`#8B5CF6`) serves as the primary accent for active states, selected tracks, and focus rings. Cyan (`#06B6D4`) acts as the secondary accent for AI generation indicators, playhead markers, and live waveform peaks. Primary CTAs (such as "Generate" or "Export") combine both into a directional linear gradient (`#8B5CF6` to `#06B6D4`) to signal AI-powered action.

## Typography

Inter provides clean, geometric legibility across dense studio controls, track lists, and prompt inputs. Tabular numerals (`font-variant-numeric: tabular-nums`) should be enabled for all timecodes, BPM counters, and dB meters to prevent layout jitter during playback.

- **Headlines (`headline-lg` to `headline-sm`):** Sized specifically for mobile viewports (capped at 28px) to preserve vertical space for the timeline and mixer.
- **Body (`body-lg` to `body-sm`):** Used for AI prompt descriptions, lyrics, and project notes.
- **Labels (`label-lg` to `label-sm`):** Used for transport controls, pill buttons, filter chips, and track badges.

## Layout & Spacing

The layout uses a **4-column fluid grid** tailored for Android mobile screens, with `16px` (`1rem`) outer margins and `12px` (`0.75rem`) gutters. On wider foldable or tablet viewports, the grid expands to 8 or 12 columns while maintaining `24px` (`1.5rem`) outer margins.

- **Touch Targets:** All interactive elements—including transport buttons, mute/solo toggles, and slider thumbs—must maintain a minimum `48px × 48px` touch target, even when the visual icon is `20px` or `24px`.
- **Rhythm:** Use `space-sm` (`8px`) between tightly coupled controls (e.g., play/pause and record), `space-md` (`16px`) for internal card padding, and `space-lg` (`24px`) between distinct studio sections.

## Elevation & Depth

Hierarchy is established primarily through **tonal layers** rather than heavy drop shadows, which are ineffective on deep charcoal backgrounds.

- **Base Canvas (`#0E1015`):** Hosts the main timeline and scrolling background.
- **Elevated Surfaces (`#181B22`):** Used for track cards, prompt boxes, and bottom navigation bars.
- **Active & Modal Layers:** Bottom sheets and floating transport bars step slightly lighter or use a subtle `1px` low-contrast outline (`rgba(255, 255, 255, 0.08)`) to separate overlapping studio panels.
- **Glows:** Active waveforms and primary gradient CTAs may cast a subtle, diffused violet/cyan ambient glow (`0 4px 16px rgba(139, 92, 246, 0.25)`) to reinforce their active state.

## Shapes

The shape language balances approachable curves with technical precision.

- **Cards & Containers:** Use `16px` (`1rem`, `rounded-lg`) corners on all track cards, AI prompt containers, and modal sheets.
- **Buttons & Chips:** Primary CTAs and filter chips use full pill-shaped rounding (`9999px`) to stand out clearly against rectangular timeline tracks.
- **Inputs & Sliders:** Text fields and parameter controls use `8px` (`0.5rem`) corners.

## Components

- **Buttons:**
  - *Primary CTA:* Pill-shaped (`9999px`), minimum `48px` height, filled with the `#8B5CF6` to `#06B6D4` linear gradient and crisp white `label-lg` text.
  - *Secondary / Ghost:* Pill-shaped with a `1px` subtle border (`rgba(255, 255, 255, 0.16)`) and `#FFFFFF` text.
  - *Icon / Transport Buttons:* `48px × 48px` touch target with a circular `#181B22` surface; active recording or playback states illuminate in `#8B5CF6` or `#06B6D4`.
- **Chips:** Pill-shaped (`9999px`) with `32px` visual height (padded to `48px` touch target). Unselected chips use `#181B22` with `#9CA3AF` text; selected genre/mood chips use `#8B5CF6` at 20% opacity with a `#8B5CF6` border and `#FFFFFF` text.
- **Cards:** `#181B22` background, `16px` (`1rem`) corner radius, `16px` internal padding, and a `1px` hairline border (`rgba(255, 255, 255, 0.06)`).
- **Lists:** Track and stem rows use a minimum `56px` height with `16px` horizontal padding, displaying a leading instrument icon, `title-md` track name, `body-sm` metadata, and trailing mute/solo toggles.
- **Input Fields:** `#181B22` background, `8px` corner radius, `48px` minimum height, and a `1px` border that transitions to `#8B5CF6` on focus.
- **Checkboxes & Radio Buttons:** `24px` visual control centered within a `48px` touch target, using `#8B5CF6` fill when selected.
- **Waveform & Timeline Viewers:** Render inactive audio peaks in `#9CA3AF` at 35% opacity, played/active regions in `#06B6D4`, and AI-regenerated selections highlighted with a `#8B5CF6` overlay.