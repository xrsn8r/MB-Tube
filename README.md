# MB Tube

YouTube for Android in the MaterialBox style.

- **Home:** "For you" is made on the phone, from what YouTube suggests next to videos you watched and new ones from your channels. Gaming, News, Sports and Live come from YouTube.
- **Your account:** sign in with a code on YouTube's own page, so the app never sees a password. That brings your recommendations, subscriptions, playlists and history, and lets you like and save videos. It's optional.
- **Subscriptions:** follow channels without an account too. They stay on the phone, and can be brought over from Google Takeout or NewPipe. They're listed by day, with a ring around channels that have something new, and can be narrowed to today, Shorts or live ones.
- **Shorts:** a tab of their own, swiped up and down. What comes next is based on those you liked or watched to the end, also without an account. Don't want them? One switch hides them everywhere but in search and on channel pages.
- **Queue:** press and hold a video, or tap its three dots, to play it next or add it to the queue. Playlists play from start to end.
- **Links:** YouTube links from other apps can open here, once Android's settings allow it. Sharing a link to MB Tube always works.
- **Comments:** read them and their replies right under the video, while it keeps playing. On TV they open from a button in the player.
- **Lit by what you watch:** every page takes the colour of its first video, and the player that of the one playing.
- **You:** carry on with the video you were in the middle of, with your playlists and the history by day.
- **Your look:** follow the system, or stay light or dark, with a pure black background for OLED screens.
- **Player:** nothing covers the middle of the picture. Swipe down for a small player, up for fullscreen, sideways to seek. Double tap jumps 10 seconds, holding plays at double speed, and the sides of a fullscreen video change brightness and volume.
- **The line:** cut into the video's chapters, with their names in fullscreen: tap one to go there. While you slide along it, little pictures of the video roll past and the large one is where you'll land.
- **Channels:** a page for each with its banner, links and everything it made: videos, Shorts, live streams, playlists and posts, newest, most watched or oldest first, and a search of its own.
- **Outside the app:** a small window or just the sound, with controls in the notification. The headphones button in the small window goes on with only the sound.
- **Downloads:** save videos in the size you pick and watch them without a connection, subtitles included. They wait for Wi-Fi unless you say otherwise, can be paused, and the ones you've watched can be cleared at once.
- **SponsorBlock:** skips the parts you choose, or offers a button.
- **New videos:** a notification when a channel has one, for all channels or those whose bell you turn on. It looks about once an hour.
- **Wi-Fi and mobile data:** a picture size for each. It only goes lower when the connection can't keep up.
- **DeArrow and Return YouTube Dislike:** clearer titles and pictures, and about how many dislikes a video has. Each can be turned off.
- **Speed:** remembered for each channel, so talks can play faster and everything else as usual.
- **Backup:** settings, bells, speeds, watch history and channels in one file, for another phone. The YouTube sign-in is never in it.
- **Sync:** the same watch history, places, followed channels, bells, speeds and settings on all your devices, through your own [MaterialBox server](https://github.com/xrsn8r/MaterialBox/tree/main/server) (1.19.0 or newer). Everything is locked on the phone first, so the server can't read it. Picture sizes and notifications stay per device, and the YouTube sign-in never leaves it. Clearing the history clears it on all of them.
- **On TV:** the same app on an Android TV or Google TV box, with pages made for a remote. It has your subscriptions, history and sync too.
- **Also:** chapters, subtitles, other spoken languages, quality, a sleep timer, what's up next, and carrying on where you left off, also after the app was closed.

## The core updates by itself
The part that talks to YouTube is [SmartTube](https://github.com/yuliskov/SmartTube)'s, used as it is. It isn't built into the app but comes as a small package of its own, so when SmartTube changes something, only that package has to be replaced:

1. GitHub looks for changes in SmartTube's core every six hours, builds it, and tries it on an Android emulator.
2. If it works, it's signed and added to the `cores` release.
3. The app downloads it, checks that it's signed with the app's own key, and uses it from the next start. Settings shows which one is in use.
4. A core that doesn't open, closes the app, or keeps failing is dropped for the one before it. The one that came with the app is always there.

An app update is still needed when the player itself has to change, or when SmartTube changes how its core connects to an app.

## The code
- `core/`: the package. `Entry.kt` is the only thing the app calls, with JSON in and out, so the two share no code.
- `smarttube/`: SmartTube's own code, as submodules. Nothing in it is changed.
- `smarttube-build/`: how it's built here.
- `materialbox/`: MaterialBox's repository, as a submodule. Only the code in its [common](https://github.com/xrsn8r/MaterialBox/tree/main/common) folder is used, which all three apps share.
- `app/`: the app. `core/CoreStore.kt` decides which core to use, `player/Playing.kt` is the one player, `player/PlayerHost.kt` shows it over the app, `sync/` keeps devices the same, and `tv/` is the app on a TV.

Clone with `git clone --recurse-submodules`. How to release: [RELEASING.md](RELEASING.md).

How it should look: [docs/DESIGN.md](docs/DESIGN.md). `LookTest` draws every page; with `MB_SHOTS` set to a folder the pictures are kept, and with `MB_ART` it uses the photos in that one.

`PlaybackTest` plays a made-up clip on a real Android, since YouTube turns GitHub's computers away.

## Credits
See [NOTICE.md](NOTICE.md). MB Tube isn't connected to YouTube or Google.
