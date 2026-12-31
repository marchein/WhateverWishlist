# WhateverWishlist for Android

Native app in Kotlin and Jetpack Compose with the same features as the [iOS app](../ios/README.md): own and followed
lists, the wish editor with link lookup and picture upload, guest view with purchases, profiles, German and English.
It needs Android 9 or newer and talks to the same API as the web app.

## Install

Open <https://github.com/marchein/WhateverWishlist/releases/latest/download/WhateverWishlist.apk> on the phone and
allow the browser to install apps when Android asks. Later versions are installed over it the same way.

- **Account:** "Create account" only appears when the server accepts new accounts (`ALLOW_REGISTRATION`, reported by
  `/api/health` since 1.7.0). Until the server has answered once, only the login is shown.
- **Share links in the app:** Android opens links in the browser unless the user allows the app to:
  account menu → App status → *Open wishlist links in this app*. Pasting a link works without that.
- **Add from shops:** Share → Wishlist in a browser or shop app.

## Development

Needs JDK 21, the Android SDK and Gradle (version in `gradle/wrapper/gradle-wrapper.properties`; the wrapper itself
isn't checked in). Android Studio brings all of it: open this folder.

```bash
cd android
gradle testDebugUnitTest                  # unit tests
gradle assembleDebug                      # installable next to the released app
node scripts/generate-translations.mjs    # after changing frontend i18n (en.ts/de.ts)
```

The server is set in [gradle.properties](gradle.properties). For a local backend in the emulator use
`-Pwishlist.serverUrl=http://10.0.2.2:3000` (only the debug and minified builds may use HTTP). The version comes from the root
`package.json`.

The tests in `app/src/androidTest` drive the app against real backends; see the `ui-test` job in the
[workflow](../.github/workflows/android.yml), which also uploads screenshots. `scripts/smoke-test.sh` then signs in with the `minified` build, which is the release
build for a local backend, and starts the finished APK.

## Build on GitHub

The [Android app workflow](../.github/workflows/android.yml) builds an APK for every push that touches the app (artifact
`WhateverWishlist-apk`) and attaches it to each published GitHub Release. To add it to an existing release, run the
workflow manually with that release's tag:

```bash
gh workflow run android.yml -f release=v1.7.0
```

### Signing key

Android only installs updates signed with the same key. `scripts/create-signing-key.sh` creates it in
`~/.whateverwishlist-android` and stores it in the repository's Actions secrets. **Back up that folder:** GitHub
doesn't give secrets back, and without the key everyone has to uninstall the app before installing a new version.
Forks need their own key.
