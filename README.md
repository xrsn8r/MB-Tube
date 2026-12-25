# MB Tube

YouTube for Android in the MaterialBox style. It's early: for now it searches, plays videos and keeps its core up to date.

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
- `app/`: the app. `core/CoreStore.kt` decides which core to use.

Clone with `git clone --recurse-submodules`. How to release: [RELEASING.md](RELEASING.md).

## Credits
See [NOTICE.md](NOTICE.md). MB Tube isn't connected to YouTube or Google.
