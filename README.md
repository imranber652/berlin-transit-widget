# Berlin Transit Live Widget (for StandBy Mode Duo + optional SmallTV-Ultra)

Zero-dependency Android App Widget that brings your bold, color-blocked **Transit-app style** Berlin/Brandenburg departures (`U-Bahn`, `S-Bahn`, `RE/RB` DB diamond, `M` MetroTram/MetroBus, and magenta `Bus`) straight into **StandBy Mode: Clock & Widgets** (Duo layout) — and can optionally push a `240x240` JPEG to your **GeekMagic SmallTV-Ultra (`192.168.178.51`)** with no Termux needed!

## Why your previous APK had no live data (fixed here)
- Includes `INTERNET`, `ACCESS_NETWORK_STATE`, and `RECEIVE_BOOT_COMPLETED` permissions.
- Enables `android:usesCleartextTraffic="true"` for Android 9 (HTC 5G Hub) local Wi-Fi push to `http://192.168.178.51/`.
- Runs all HTTPS API calls (`v6.bvg.transport.rest` + `api.open-meteo.com`) on a background thread via `goAsync()` instead of the main thread or `startService()`.
- Uses `AlarmManager.setAndAllowWhileIdle(...)` for 1–15 minute refreshes (Android caps `updatePeriodMillis` at 30 minutes).
- Draws crisp high-resolution `Canvas` cards into a compact `RGB_565` bitmap inside `RemoteViews` so StandBy Mode renders authentic pills, diamonds, colors, and live signal arcs smoothly.

## Option A: Build the APK online with GitHub (no Android Studio needed!)
1. Create a free account at [github.com](https://github.com) and create a **New Repository** (e.g., `berlin-transit-widget`).
2. Extract this zip and upload **all files and folders** (make sure `.github/workflows/build-apk.yml` is included — on GitHub web upload, you can drag-and-drop the files or push with git).
3. Open the **Actions** tab in your repository → select **Build Berlin Transit Widget APK** → click **Run workflow** (or wait for the automatic push build).
4. Once green (~1–2 min), click the completed run and download **`BerlinTransitWidget-debug-apk`** at the bottom → unzip it to get **`app-debug.apk`**.
5. Install `app-debug.apk` on your **HTC 5G Hub** (allow "Install unknown apps" when prompted).

## Option B: Build in Android Studio
1. Open the extracted `BerlinTransitStandByWidget` folder directly in Android Studio (JDK 17, AGP 9.1.1, Gradle 9.3.1, SDK 36).
2. Let Gradle sync, then choose **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
3. Grab `app/build/outputs/apk/debug/app-debug.apk` and install on your Hub.

## Adding the widget to StandBy Mode on your HTC 5G Hub
1. Open **Berlin Transit Widget** once from the app drawer, search your home stop (e.g. `Friedrichsfelde`), tap to select it, pick your lines, and tap **Save & Update Widget**.
2. Disable Android battery optimization for the app so refreshes keep running while plugged in:
   - **Settings → Apps & notifications → Advanced → Special app access → Battery optimization → All apps → Berlin Transit Widget → Don't optimize**
3. Open **StandBy Mode: Clock & Widgets → Duo** → tap a **Third-Party Widget** slot → choose **Berlin Transit Live**.
4. **Widget taps:**
   - Tap the **top magenta header strip** → opens Settings & Stop Search.
   - Tap the **departure cards** → forces an immediate live refresh.

## Optional: Sync to your GeekMagic SmallTV-Ultra (`192.168.178.51`)
Open **Berlin Transit Widget**, scroll to **GeekMagic SmallTV-Ultra Sync**, leave `192.168.178.51`, tap **Send Test Frame to Cube Now** to verify, then toggle **Auto-push to cube clock** ON (interval kept at 90–180s to protect the cube's flash memory).
