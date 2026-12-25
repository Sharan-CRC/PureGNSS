# PureGNSS

Pure OLED black (`#000000`), 100% offline Android GPS/GNSS telemetry app built with Kotlin and Jetpack Compose. No internet permission is requested.

## Features
1. **Tandem Altimeter (Pane 1)**
   - Fuses barometric pressure altitude (`Sensor.TYPE_PRESSURE`) with GNSS altitude (MSL when available via API 34+ or NMEA GGA, otherwise WGS84 ellipsoid).
   - Displays active source (`FUSED · BARO + GPS`, `BARO · GPS HOLD`, `BAROMETER ONLY`, `GPS ONLY`) plus exact filter weights, vertical speed, QNH calibration, `SYNC GPS`, and full GNSS precision/position telemetry (lat/lon, PDOP/HDOP/VDOP, TTFF, UTC fix time, geoid separation, fix age).
2. **GNSS Satellite Skyplot (Pane 2)**
   - Real-time polar skyplot distinguishing **used-in-fix** (filled + halo) vs **in-view** (hollow outline) satellites.
   - North-Up / Heading-Up toggle, constellation country mapping (GPS · USA, GLONASS · Russia, Galileo · EU, BeiDou · China, NavIC/IRNSS · India, QZSS · Japan, SBAS incl. GAGAN/WAAS/EGNOS/MSAS/BDSBAS/KASS/SDCM), filter pills, C/N0 bars, elevation/azimuth, carrier frequency/band, and ephemeris/almanac flags.
3. **Velocity & Compass Heading (Pane 3)**
   - GPS velocity readout with persistent `m/s` or `km/h` toggle, speed accuracy, trip distance, max/average moving speed, GPS track/bearing, and trip reset.
   - Onboard compass heading displayed strictly in numeric degrees (no graphic), with `TRUE NORTH` / `MAGNETIC` toggle using `GeomagneticField` declination correction.
4. **Persistent Battery Readout**
   - Top-right battery percentage displayed on every pane, including charging indicator (`+`).

## How to Build the `.apk` in Android Studio
1. Extract `PureGNSS-AndroidProject.zip`.
2. Open **Android Studio** -> **Open** -> select the extracted `PureGNSS` folder.
3. Wait for Gradle Sync to finish (it downloads Gradle 8.13 and dependencies automatically on first sync).
   - If your Android Studio uses a newer AGP version and prompts to upgrade, you can either keep AGP 8.13.0 or follow Method B below (creating a fresh **Empty Activity** project and copying `app/src/main/`).
4. In the top menu bar, go to **Build > Generate Bundle(s) / APK(s) > Generate APK(s)** (on older Android Studio versions: **Build > Build Bundle(s) / APK(s) > Build APK(s)**).
5. When finished, click **locate** in the bottom-right notification popup to grab `app/build/outputs/apk/debug/app-debug.apk`.
6. Transfer `app-debug.apk` to your Android phone and install it (enable *Install unknown apps* if prompted).
