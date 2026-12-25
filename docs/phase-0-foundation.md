# Phase 0: foundation

## Modules

| Module | Holds | Android |
|---|---|---|
| `:app` | Screens, navigation, dependency wiring | Yes |
| `:core:designsystem` | Theme and driving components | Yes |
| `:core:data` | Room, preferences, data packs, sync | Yes |
| `:core:platform` | GPS and the driving session; later speech, audio, Bluetooth | Yes |
| `:core:domain` | Models and rules | No |
| `:vehicle-api` | Read-only vehicle boundary, disabled | No |
| `:tools:datapack` | Desktop tool that will build Kenya data packs | No |

## Offline map

MapLibre draws a local PMTiles file with a bundled style and fonts, tested in airplane mode.
Estimated size of a map of all Kenya:

| Maximum zoom | Size |
|---|---|
| 12 | 50 MB |
| 13 | 114 MB |
| 14 | 228 MB |
| 15 | 629 MB |

Debug builds bundle a 3.9 MB map of central Nairobi. Release builds bundle none. To rebuild it with
[go-pmtiles](https://github.com/protomaps/go-pmtiles) (daily builds expire, so use a recent date):

```
pmtiles extract https://build.protomaps.com/YYYYMMDD.pmtiles \
  app/src/debug/assets/map/dev-nairobi.pmtiles --bbox=36.75,-1.34,36.92,-1.20 --maxzoom=14
```

## Version limits

- Compose stays at BOM 2026.09.00. Later ones tried need compile SDK 37.1; the project uses 37.0.
- R8 optimises the whole app. The template's `packageScope` setting made release builds crash at launch
  with `IllegalAccessError`, so do not restore it without launching a release build.

## Checks

```
./gradlew :core:domain:test :vehicle-api:test :tools:datapack:test :app:lintDebug :app:assembleRelease
./gradlew :app:connectedDebugAndroidTest :core:data:connectedDebugAndroidTest   # needs a device
```
