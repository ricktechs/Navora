# Phase 3: Kenya data pack

A pack holds the offline map and the road database for all of Kenya. A desktop tool builds it, and the app
downloads it. The pack of 24 December 2026 is a 176 MB download and takes 228 MB on the phone.

The road data is not used while driving yet. Matching the car to a road is Phase 4, so a real drive still
shows the limit as unknown.

## What is in it

| File | Holds |
|---|---|
| `manifest.json` | Version, date, licence, and the size and SHA-256 of each file |
| `map.pmtiles` | Map to zoom 13, which stays readable when driving zooms in further |
| `roads.db.gz` | Roads, segments, limits, cameras and school grounds |

OpenStreetMap is the only source so far. Coverage is thin: 1.7% of all road length has a limit, and 19% of
trunk roads. See the [coverage report](coverage-kenya.md).

## Rules

- Every limit, camera and zone keeps its source, the source's own identifier, the date the source last
  changed it, and its verification status. Limits also keep the exact words, even when they are not usable.
  The date is when the item was last edited, which does not prove anyone checked the sign.
- Records are never merged. `resolveLimit` in `:core:domain` compares them when a limit is needed, and the
  coverage report uses the same code.
- Sources that disagree give "Sources disagree", even when one is official. A recorded limit beats one worked
  out from a rule. Community reports count only when there is nothing else.
- A limit above 130 km/h, a range such as `80-110`, or a code such as `KE:rural` is kept but not used.
- No limit is worked out from the law. See the [register](source-and-licence-register.md).
- School grounds are not school speed zones, and are named so in the data.
- Limits can differ by direction and by vehicle type. OpenStreetMap has none of either in Kenya today.
- Tracks, driveways and car parks are left out.

## Building a pack

Download the [Kenya extract](https://download.geofabrik.de/africa/kenya.html) and check its MD5. Cut a map
from a [Protomaps build](https://maps.protomaps.com/builds/) of about the same date with
[go-pmtiles](https://github.com/protomaps/go-pmtiles). Then:

```
pmtiles extract https://build.protomaps.com/YYYYMMDD.pmtiles kenya-map.pmtiles \
  --bbox=33.90,-4.90,41.95,5.10 --maxzoom=13
./gradlew :tools:datapack:installDist
tools/datapack/build/install/datapack/bin/datapack kenya-latest.osm.pbf kenya-map.pmtiles OUTPUT_FOLDER
cp OUTPUT_FOLDER/coverage.md docs/coverage-kenya.md
```

The tool creates the database from the schema Room exports, so changing `RoadDatabase` and building the app
once is enough to keep the two in step. Raise the schema version in both when the tables change.

## Getting it onto a phone

The start screen has a **Kenya map and road data** card. It shows the size before downloading, continues an
interrupted download, and replaces the old pack only once the new one matches its checksums and opens.

The pack is hosted as the [`kenya-pack` release](https://github.com/ricktechs/Navora/releases/tag/kenya-pack) of
this repository. It is needed once per phone: the pack stays when the app is updated, and goes when the app is
uninstalled. To publish a new one, replace the files, with the manifest last, and update the release notes:

```
cd OUTPUT_FOLDER
gh release upload kenya-pack roads.db.gz map.pmtiles --clobber && gh release upload kenya-pack manifest.json --clobber
```

A phone downloading at that moment fails its checksums and keeps its old pack.

To try a pack before publishing it, build the app to look on your computer. Connect the phone by USB or wireless
debugging, start the server and tap **Get the Kenya map**:

```
./gradlew :app:installDebug -Pnavora.packUrl=http://127.0.0.1:8080/
tools/serve-pack.sh OUTPUT_FOLDER
```

Without a folder the script uses `tools/datapack/build/pack`, which a Gradle clean deletes. This simple server
cannot resume, so an interrupted file starts again.

Until the pack is installed, debug builds use a small bundled map of central Nairobi. The simulated drive stays
inside it, but a real drive may not. Outside the installed map the screen says that the place is not covered.

The same property moves the pack to another HTTPS host. One that supports range requests lets downloads resume.

## Checks

- `PackInstallerTest` builds small packs with the real tool, serves them and installs them. It covers
  interruption, stopping, damage, a bad manifest and updates.
- The importer's output was compared with a separate reader (pyosmium): the same 472,588 roads and 4,389
  written limits, with no differences.
- Lint can crash by itself on `DriveServiceTest.kt` when run in a large parallel build. Running it again works.
