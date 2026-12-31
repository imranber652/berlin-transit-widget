# Berlin Transit Live Widget v2.0

Fixes from v1.0:
1. **Live clock & background sync:** Adds `TransitSyncService` (Foreground Service) using `ACTION_TIME_TICK` to redraw the StandBy Duo widget clock and countdown minutes **every exact minute**, plus periodic live BVG/VBB fetches with automatic fallback (`v6.bvg.transport.rest` -> `v6.vbb.transport.rest`).
2. **Multiple nearby stations from any street address:** Search accepts **both street addresses and stations** and automatically calls `/locations/nearby` (350m / 600m / 900m radius) to monitor up to **5 nearby stations** simultaneously (with trip deduplication and station name + distance shown on cards).
3. **Both directions ("bothway"):** Grouping key fixed from `product|line` to `product|line|direction`, so opposite directions appear as separate cards with their own countdowns.
4. **GeekMagic SmallTV-Ultra (`192.168.178.51`):** Continues pushing even when the app window is closed, adds a 30s option, and skips identical frames ("Upload only when clock/minutes change") to reduce NOR flash wear.

## Upgrade Steps (GitHub Actions)
1. Extract `BerlinTransitStandByWidget_v2.zip` and upload all files/folders inside it to the root of your GitHub repo (replacing v1 files, keeping `.github/workflows/build-apk.yml`).
2. Open **Actions -> Build Berlin Transit Widget APK -> Run workflow**.
3. Download **`BerlinTransitWidget-v2-debug-apk`**, unzip, and install **`app-debug.apk`** on your HTC 5G Hub (`versionCode 2` upgrades directly over v1).
4. Open the app -> tap **Battery Settings** -> set **Berlin Transit Widget** to **Don't optimize**.
5. Search your street address or station, choose walking radius (`600m` recommended), keep **Both ways per line**, and tap **Save & Start Live Sync**.
