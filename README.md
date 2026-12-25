# Eldorado Robux Sniper

Native Android app that watches the public Robux listings on Eldorado.gg and alerts you when one is at or below
your target price. The default target is €0.00250 per Robux.

The app never signs in, never asks for an Eldorado or Roblox password, and never buys anything. It is not
affiliated with Eldorado or Roblox.

## Download

**[Download the app, version 1.0.1 (APK, 14 MB)](https://github.com/rhenoboy/eldorado-robux-sniper/raw/main/download/EldoradoRobuxSniper-1.0.1-debug.apk)** for Android 6.0 and later.

Open the file on your phone and allow installing from that source. This is a debug build, signed with a temporary test
key, so a later version may ask you to uninstall this one first.

SHA-256: `b8963f3040a8cb8d417f3ecb19f449d6a413d3ab0d6c125899626de132ca6cbb`

## Read this first

- **Eldorado's terms.** Section 5.1 of the [terms](https://www.eldorado.gg/terms-of-service) (read on 25 December 2026)
  forbids systematically extracting content without permission. Repeated automatic checks may fall under that. The app
  explains this before the first start. Ask Eldorado for permission if you want to be sure.
- **The market is above the default target.** On 25 December 2026 the cheapest of 146 listings was €0.00334, and the
  next one was €0.00401. At €0.00250 you may see no alerts for a long time.
- **"Cheapest" is not the whole price.** Eldorado adds a payment fee (published as 8% + $0.30). Roblox keeps 30% of
  game pass sales, and many sellers do not make up for it. The app shows both.
- Buying Robux outside Roblox is against Roblox's terms and can put your account at risk.

## Build the APK

You need Android Studio (or JDK 17 or newer plus the Android SDK with platform 36).

**Android Studio:** open this folder, wait for the sync, then choose *Build > Generate App Bundles or APKs > Generate APKs*.

**Command line:**

```bash
./gradlew :app:assembleDebug        # Windows: gradlew.bat :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Install it with `adb install -r app/build/outputs/apk/debug/app-debug.apk`, or copy it to the phone, open it and allow
installing from that source.

### Signed release

Create a key once, and keep it safe:

```bash
keytool -genkeypair -v -keystore release.jks -alias sniper -keyalg RSA -keysize 4096 -validity 10000
```

Create `keystore.properties` in the project root. Git ignores it and the key.

```properties
storeFile=release.jks
storePassword=...
keyAlias=sniper
keyPassword=...
```

`./gradlew :app:assembleRelease` then writes `app/build/outputs/apk/release/app-release.apk`. Without that file the
result is `app-release-unsigned.apk`, which Android does not install.

## Tests

```bash
./gradlew :core:test :app:testDebugUnitTest
LIVE_ELDORADO_TEST=1 ./gradlew :core:test --tests '*LiveListingsTest*' -i   # one real scan
```

The Android tests also render every screen to `app/build/screenshots`.

## How it works

| Part | Where |
|---|---|
| Reading listings, prices, fees, deal rules, back-off | `core/` (plain Kotlin, no Android) |
| One scan: fetch, compare, save, alert | `app/.../scan/ScanEngine.kt` |
| Live scanning in a foreground service | `app/.../scan/ScannerService.kt` |
| Start, stop and the 15-minute background check | `app/.../scan/ScannerController.kt` |
| Android notifications and channels | `app/.../notify/Notifier.kt` |
| Database and settings | `app/.../data/` |
| Screens (Jetpack Compose, Material 3) | `app/.../ui/` |

**Data source.** `GET https://www.eldorado.gg/api/v1/currency-management/offers`, the public address that
Eldorado's own Robux page uses. It is not officially documented and can change. Only the listing id, unit price and
currency are required. Other missing fields are shown as "Not stated". If the format changes, the app says so and
keeps the last prices marked with their age. Eldorado's official API is meant for sellers managing their own offers and orders.

**What counts as a deal.** The price is in EUR and at or below the target, the stock covers the seller's minimum
order and your own minimum, and the seller does not want your Roblox login (you can allow those). You can include the
payment fee in the comparison. Prices are exact decimals, so €0.0025001 never passes as €0.00250.

**Alerts.** A listing alerts once, and again only at a lower price. That also holds after a restart or after clearing
the history. Alerts are saved before they are shown, so a crash in between does not lose them.

**Being a polite client.** Each scan is normally one or two requests, at most four. The interval is 2 minutes by default and 1 minute at the
least. Errors double the wait, up to 30 minutes. `Retry-After` is always respected, also by CHECK NOW. The app identifies
itself honestly, and stops after three refusals in a row. It does not try to get past blocks or CAPTCHA.

## Background limits

- Live scanning is a `dataSync` foreground service with a visible notification.
- From Android 15, Android allows 6 hours per day of this in the background. The app then tells you, and a WorkManager
  job continues about every 15 minutes. Opening the app makes it live again.
- After a phone restart the 15-minute checks continue by themselves. Open the app once to go live.
- Battery optimisation, battery saver or a manufacturer's own app killer can delay checks. The dashboard warns about
  the ones Android reports.

## Permissions

| Permission | Why |
|---|---|
| Internet, network state | Load listings, notice when you are offline |
| Notifications | Deal alerts (Android 13 and later ask you) |
| Foreground service, data sync | Live scanning |
| Wake lock | Keep checking with the screen off (can be switched off in Settings) |
| Vibrate | Alert vibration |

WorkManager adds the permission to restore the 15-minute check after a phone restart.

## Licences

The code is open source under the MIT licence, see `LICENSE`.

The IBM Plex typeface is included under the SIL Open Font License, see `licenses/IBM-Plex-OFL.txt`.

## Changes

- **1.0.1**: listings now come from the address that Eldorado's site uses today. The older one gave outdated prices,
  missed listings, and led to pages that no longer exist (404).
- **1.0.0**: first version.
