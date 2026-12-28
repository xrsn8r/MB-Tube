# How MB Tube looks

The same as MaterialBox 2: Material 3 Expressive, calm, dark first, a little hazy. The videos bring the colour.

## The page's light
- Every page is lit by its first picture (`LitBy` in `ui/PageLight.kt`): brighter at the top right, darker at the foot. A page without one keeps the light of the page before it (`KeepLight`).
- The open video has a light of its own, for the watch page, the small player and their menus.
- With pure black the page stays black. Only bars and small things take the colour.
- Accents (progress, links, rings, section labels) are `glowColour()`. Cards and quiet buttons are a `veil()` over the page, never a grey of their own.

## Pages
- `GlassPage` has the header. It's clear at the top, and becomes glass once something is behind it. `PageHead` is the title with its round buttons.
- Thumbnails are always whole, in 16:9.
- Lists show one big video first and the rest as lines (`bigThenLines`). Home goes one big, two halves, nine lines, over and over.
- What narrows a list is behind the tune button, not in a row that's always there.
- A channel's banner and a playlist's first picture go up to the edges and `melt` into the page.
- The search box is at the bottom, by the thumb.

## Controls (`ui/Controls.kt`)
- One `MainButton` a page: white in the dark, black in the light. Everything else is a `QuietButton` or a `RoundButton`.
- `Pick` for one of a few, `Toggle` for on and off.
- Touch targets are at least 40 high, and icons without words say what they do.

## Glass
- Haze blurs on Android 16 and later, and not in battery saver. Then the same things are plain, tinted surfaces.
- It can't see a `SurfaceView`, so the player's picture is a `TextureView` where glass is over it.

## Corners and text
- 12 inside cards, 20 for cards, 28 for sheets, and pills for buttons and chips.
- MB Round everywhere (`ui/Theme.kt`), bold for titles.
