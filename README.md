# MonPlayer

A Live TV and Sports app for Android TV and Google TV. You add your own IPTV playlist; the app
doesn't come with any channels or streams.

MonPlayer is a trimmed-down, modified version of
[Nuvio + IPTV](https://github.com/homelessbrian/NuvioPlusIPTV), which is itself based on
[Nuvio](https://github.com/NuvioMedia/NuvioTV). Most of the code here is their work. MonPlayer
isn't made, endorsed or supported by either project, so please don't send them bug reports about it.

## What's different

- Cut down to Live TV and Sports. Movies and series, accounts and sync, add-ons, downloads of
  on-demand titles and the built-in VPN were removed.
- A TV guide showing about two hours at a time, with the highlight kept in the middle as you scroll.
- Games in the guide show the teams and their logos.
- Sports finds the channels showing a game, and checks them when you press Check.
- Playlist and guide updates show what they're doing and how far along they are.
- No telemetry or analytics.

The changes were made in December 2026; the commit history has the details.

## Building

You need JDK 17 and the Android SDK.

```
./gradlew :app:assembleFullDebug
```

Builds are for 32-bit ARM (`armeabi-v7a`) and are tested on one device, an onn 4K Plus. This is a
personal project: some unit tests are known to fail, and there are no ready-made downloads.

Some documents in this repository come from the original projects and describe features that
MonPlayer no longer has.

## Licence

[GPL-3.0](LICENSE), the same as the projects it's based on. Their copyright notices and commit
history are kept.
