# Source and licence register

Checked 25 December 2026. "Open" means nobody has confirmed it yet, so the app must not rely on it.

## Data

| Source | Use | Terms | Status |
|---|---|---|---|
| OpenStreetMap | Roads, `maxspeed`, base map | [ODbL](https://www.openstreetmap.org/copyright): visible credit, share-alike on derived databases | Usable. See the mixing rule below |
| Protomaps daily build (20261225) | Base map tiles, cut from OSM | OSM terms above. Fair-use terms for repeated downloads: open | Development only |
| Thika Road shape, `app/src/main/assets/sim/` | Path of the simulated drive only | OSM terms above | Usable. All speeds, limits and cameras on it are invented |
| Barlow typeface | Interface text | SIL OFL 1.1, text in `core/designsystem/src/main/assets/licences/` | Usable |
| Noto Sans glyphs | Map labels | SIL OFL 1.1, text in `app/src/main/assets/map/fonts/OFL.txt` | Usable |
| Traffic Act, Cap. 403 | Legal default limits | Reuse terms open | **Open, see below** |
| Traffic (Speed Limits) Rules | Limits per vehicle class | Full text not obtained | **Open** |
| NTSA camera locations | Cameras | No official published list or reuse terms found | **Open** |
| Press camera lists | Leads for checking only | Copyright of each publisher; lists disagree with one another | Do not import as verified |
| KeNHA road data | Limits, restrictions | Not yet researched | **Open** |

### Mixing our limits with OpenStreetMap

The OSM Foundation's [collective database guideline](https://osmfoundation.org/wiki/Licence/Community_Guidelines/Collective_Database_Guideline_Guideline)
treats two datasets as independent when each data type in a region is either all OSM or all non-OSM.
Adding our own speed limits to OSM's in the same region would probably fall outside that, and
share-alike could then apply to our limits. Decide before Phase 3 whether to publish the combined
limits under ODbL. This is a reading of the guideline, not legal advice.

### The 50 km/h town rule

An unofficial copy of section 42 applies 50 km/h in any "trading centre, township, municipality or
city". Search excerpts of the 2022 and 2024 official versions suggest that wording was replaced by one
about schools. The official site did not serve the text to an automated download. Someone must read the
[current Act](https://new.kenyalaw.org/akn/ke/act/1953/39/eng@2024-04-26) before any limit is inferred.

## Libraries

| Library | Licence |
|---|---|
| MapLibre Native Android | BSD 2-Clause |
| AndroidX, Hilt, Kotlin, coroutines, Material icons | Apache 2.0 |
| Roborazzi (tests only) | Apache 2.0 |
| Robolectric (tests only) | MIT |

## OpenStreetMap coverage in Kenya

Road segments (OSM ways, not kilometres), counted through Overpass on 25 December 2026.

| Roads | Segments | With `maxspeed` |
|---|---|---|
| Motorway and trunk | 3,759 | 783 (21%) |
| Primary | 1,264 | 137 (11%) |
| Motorway to tertiary | 15,944 | 2,307 (14%) |

`highway=speed_camera` nodes: 6. Enforcement relations: 0.
