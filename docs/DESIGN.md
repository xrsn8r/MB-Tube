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

## The player's controls (`player/PlayerControls.kt`, `player/SeekLine.kt`)
- Nothing sits over the middle of the picture. A white round play button, what's playing and the line go together at the bottom; plain white icons at the top.
- White is for what you press, the video's own colour for how far it is.
- The line is cut into chapters and the one that's playing is thicker. Names go under their piece in fullscreen, and stay away where they don't fit. Above the page only the current one is named.
- With a finger on the line everything else fades, and pictures of the video roll past above it. The large one, outlined in white, is where it lands. Without pictures there's still the time and the chapter.

## Glass
- Haze blurs on Android 16 and later, and not in battery saver. Then the same things are plain, tinted surfaces.
- It can't see a `SurfaceView`, so the player's picture is a `TextureView` where glass is over it.

## Corners and text
- 12 inside cards, 20 for cards, 28 for sheets, and pills for buttons and chips.
- MB Round everywhere (`ui/Theme.kt`), bold for titles.

## On a TV
- White means "the remote is here", and nothing else is white. A main button is a lighter grey until the remote is on it.
- Something always has focus, and it can be seen from across the room: an outline, a little larger, and the picture's light around it. A button that's pressed doesn't go away under the remote; it changes what it says, or focus goes to what it opened.
- The app starts on the first video to carry on with, not on the side bar. Going back lands on the card you came from (`TvPlace`), one for every page that's open.
- Down follows what belongs together before what's nearest: from a channel's button to its open tab.
- Search never opens the keyboard by itself.
- A TV box is slow and has little memory: no live blur, and less of a video kept ready (`Playing.prepare`). The backdrop is a small picture that's drawn softly.
- In the player nothing is needed to pause (OK) or to go back and forward (left and right, faster while held). Up or down brings the controls, Back takes them away.
- Lists over the video open at the side and keep the remote until Back. Comments (`TvComments`) stay dark where other choices turn white, as a long one would light up the room, and the arrows go through a long one before leaving it.
- `TvTest` uses the whole app with only the keys of a remote.
