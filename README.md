# Valetudo Companion WG (Android)

> **This is an unofficial fork of [Hypfer/valetudo-companion](https://github.com/Hypfer/valetudo-companion).**
> It is not supported by the Valetudo project; please don't report its issues upstream.

The original app finds robots through mDNS and opens them in your browser. That doesn't work when you
reach your home network through a per-app VPN such as WireGuard:
mDNS doesn't cross the tunnel, and the browser's traffic isn't routed through it.

This fork adds:

- **Add by address:** save a robot by IP, hostname or URL. Saved robots show whether they are
  online and remember their name and Valetudo version.
- **In-app WebView:** robots open inside the app, so the traffic belongs to this app and a
  per-app VPN routes it. Long-press a robot for the option to open it in the browser instead.

It installs next to the original app (application id `cloud.valetudo.companion.wg`).
There are no prebuilt releases; build it with `./gradlew assembleDebug`.

The original README follows.

---

# Valetudo Companion (Android)

This app listens for Bonjour broadcasts of recent (2021.07.0++) Valetudo instances on your network
and will display each one in a list to make it easy to access them without needing to set up
static DHCP leases or looking into your routers webinterface.

Furthermore, it allows for easy provisioning of new instances without having to mess with mobile data settings.

Note that this app is completely optional and only exists to make Valetudo more accessible.


This app will not provide any UI to interface with Valetudo during normal operation.
Basically, you can think of it as an automatically updating bookmark + some wizard stuff.

## How to Install

The preferred way of obtaining the App is of course [F-Droid](https://f-droid.org/repository/browse/?fdid=cloud.valetudo.companion).

You can also find it on the [Google Play Store](https://play.google.com/store/apps/details?id=cloud.valetudo.companion), however do note that even though this App itself doesn't contain any tracking,
the Play Store will in fact collect anonymous usage data. This applies to all Apps downloaded from there btw.


## Screenshots

[<img src="https://github.com/Hypfer/valetudo-companion/raw/master/fastlane/metadata/android/en-US/images/phoneScreenshots/screenshot-01.png" width=250>](https://github.com/Hypfer/valetudo-companion/raw/master/fastlane/metadata/android/en-US/images/phoneScreenshots/screenshot-01.png)
[<img src="https://github.com/Hypfer/valetudo-companion/raw/master/fastlane/metadata/android/en-US/images/phoneScreenshots/screenshot-02.png" width=250>](https://github.com/Hypfer/valetudo-companion/raw/master/fastlane/metadata/android/en-US/images/phoneScreenshots/screenshot-02.png)
[<img src="https://github.com/Hypfer/valetudo-companion/raw/master/fastlane/metadata/android/en-US/images/phoneScreenshots/screenshot-03.png" width=250>](https://github.com/Hypfer/valetudo-companion/raw/master/fastlane/metadata/android/en-US/images/phoneScreenshots/screenshot-03.png)
[<img src="https://github.com/Hypfer/valetudo-companion/raw/master/fastlane/metadata/android/en-US/images/phoneScreenshots/screenshot-04.png" width=250>](https://github.com/Hypfer/valetudo-companion/raw/master/fastlane/metadata/android/en-US/images/phoneScreenshots/screenshot-04.png)
[<img src="https://github.com/Hypfer/valetudo-companion/raw/master/fastlane/metadata/android/en-US/images/phoneScreenshots/screenshot-05.png" width=250>](https://github.com/Hypfer/valetudo-companion/raw/master/fastlane/metadata/android/en-US/images/phoneScreenshots/screenshot-05.png)

## Immensely stupid legal attribution

*Google Play and the Google Play logo are trademarks of Google LLC.*