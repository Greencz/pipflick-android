<h1 align="center">PipFlick for Android</h1>

<p align="center">The Android app for <a href="https://github.com/Greencz/pipflick">PipFlick</a>: films and series on your own server, watched alone or together.</p>

PipFlick for Android is a fork of [Jellyfin for Android](https://github.com/jellyfin/jellyfin-android), under the same
[GPL 2.0 licence](LICENSE.md). It is not made or supported by the Jellyfin project. Thank you to everybody who built it.

## Get it

[**Download PipFlick.apk**](https://github.com/Greencz/pipflick-android/releases/latest/download/PipFlick.apk) for Android 6 or newer. It needs a [PipFlick server](https://github.com/Greencz/pipflick), yours or
that of a friend, and asks for its address when it starts. Your phone asks once whether your browser may install apps.

The same file works on a TV with Android TV, Google TV or Fire TV: get the app Downloader on the TV and type the address of
your server with `/app.apk` behind it.

The PipFlick server gives out the same app on its page `/web/#/phone`, and the updates too.

## What it adds

- **Any PipFlick.** The app asks for the address of your server once. You can change it in the settings.
- **Messages** about invitations, plans, new episodes, requests and chat, also while the app is closed. Every kind has its
  own switch in Android. You can answer a chat or say that you are coming right from the message. The server encrypts what
  it sends, so Google, which carries it, cannot read it.
- **Links** to invitations, films and plans open in the app.
- **Sharing.** Share a link to a video from another app and watch it together.
- **A player** with a sleep timer, the next episode, swipes for brightness and sound, and a small window.
- **Home screen.** A widget with what you were watching, and shortcuts when you hold the icon.
- **Calendar.** A planned movie night goes into the calendar of the phone, without a permission for it.
- **On a TV** it looks for the PipFlick in your home, everything works with the remote control, and films play in the player of
  the TV, which knows more formats than a browser.
- **A lock** with your fingerprint or the PIN of the phone.
- **Updates from your own server.** Whoever runs the server gives out the app, no store needed.

## Build

You need the Android SDK and Java 21.

```sh
./gradlew assembleProprietaryDebug      # with Chromecast
./gradlew assembleLibreDebug            # without Chromecast
./gradlew testProprietaryDebugUnitTest
./gradlew bundlePlayRelease bundleAmazonRelease   # for a store, which brings the updates itself
```

## Give your people an app of your own

You only need this when https links to your server should open in the app, or when you changed something. Phones that have the
app from here do not take yours as an update, because it is signed with another key: they have to remove it first.

`scripts/publish.sh` builds a release and puts it into the folder `phone-app` inside the data folder of a PipFlick server. The
server then offers it on the page `/web/#/phone`, and phones that have the app hear about the new version within a day.

```sh
export KEYSTORE_FILE=… KEYSTORE_PASSWORD=… SIGNING_KEY_ALIAS=… SIGNING_KEY_PASSWORD=…
export LINK_HOST=films.example.com      # https links to this host open in the app
scripts/publish.sh /path/to/pipflick/config/phone-app
```

- Keep the key. Android accepts an update only when it is signed with the same key as the version before.
- Raise the version in `gradle.properties` and say what is new in `whatsnew/`, one file per language.
- Links that start with `pipflick://open?link=` work with any server. Plain https links open in the app only for the one
  host that the app was built with, because Android checks that the server and the app belong together.

## A new release here

Build it with `scripts/publish.sh` and without `LINK_HOST`. The release has two files: `PipFlick.apk`, and `app.json` with
`"File": "PipFlick.apk"`. Then raise the version and the two checksums in `pipflick/Dockerfile` of the server.

## Where things are

What belongs to PipFlick is in `app/src/main/java/io/github/greencz/pipflick`. The rest stays close to Jellyfin for Android, so
that its fixes can be merged.
