# Releasing

## The app
Change `version.txt` on `main`. GitHub Actions tests it, builds a signed APK and publishes a release, which the app then offers as an update.

## The YouTube core
`Core` (in Actions) looks for changes in SmartTube's core every six hours. When there are some, it builds a new core, tests it on an Android emulator, signs it and adds it to the release called `cores`. The app downloads it from there and uses it from its next start. Nothing is published when a test fails.

Run it by hand to build one right away, or to withdraw one that turned out to be bad: enter its number, and apps stop using it.

If SmartTube changes how its core connects to an app, the core stops building here. Fix `core/` and, only if the app has to change as well, raise `core/contract.txt` and release a new app.

## Secrets
Four repository secrets are needed (Settings → Secrets and variables → Actions), the same as for MaterialBox:

| Secret | What it is |
| --- | --- |
| `MB_KEYSTORE_BASE64` | The keystore file, as base64 text |
| `MB_KEYSTORE_PASSWORD` | The keystore's password |
| `MB_KEY_ALIAS` | The key's name in the keystore |
| `MB_KEY_PASSWORD` | The key's password |

`Signing secrets` (in Actions) checks that they work and hold the key of MaterialBox or MB Music.

The app and its cores have to be signed with the same key: the app refuses any other core, and phones refuse any other update.

The repository has to be public, because the app reads its releases without signing in.
