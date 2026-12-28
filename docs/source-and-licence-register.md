# Source and licence register

Checked 25 December 2026. "Open" means nobody has confirmed it yet, so the app must not rely on it.

## Data

| Source | Use | Terms | Status |
|---|---|---|---|
| OpenStreetMap | Roads, `maxspeed`, base map | [ODbL](https://www.openstreetmap.org/copyright): visible credit, share-alike on derived databases | Usable. See the mixing rule below |
| Geofabrik Kenya extract (20261224) | How the OSM roads are downloaded | OSM terms above | Usable |
| Protomaps daily build (20261225) | Base map tiles, cut from OSM | OSM terms above. Fair-use terms for repeated downloads: open | One download for each pack built. Phones never contact it |
| OpenStreetMap towns (28 December 2026, through the Overpass API), `app/src/main/assets/sim/places.csv` | Names and places of 302 towns to choose from for simulated trips | OSM terms above | Usable. Towns without a usable main road close by are left out |
| Thika Road shape, `app/src/main/assets/sim/thika_road_outbound.csv` | Path of the screen examples only | OSM terms above | Usable. All speeds, limits and cameras on it are invented |
| Barlow typeface | Interface text | SIL OFL 1.1, text in `core/designsystem/src/main/assets/licences/` | Usable |
| Noto Sans glyphs | Map labels | SIL OFL 1.1, text in `app/src/main/assets/map/fonts/OFL.txt` | Usable |
| Traffic Act, Cap. 403 | Legal default limits | Reuse terms open | **Open: 2012 text read, current text not confirmed. See below** |
| Traffic (Speed Limits) Rules | Limits per vehicle class | Reuse terms open | **Open: 2012 text read, current text not confirmed. See below** |
| NTSA camera locations | Cameras | No official published list or reuse terms found, searched again for Phase 3 | **Open: ask NTSA** |
| Press camera lists | Leads for checking only | Copyright of each publisher; lists disagree with one another | Do not import as verified |
| KeNHA and Kenya Roads Board road data | Limits, restrictions | Only copies on other sites found, with no licence stated and no limits | **Do not import. Ask KeNHA** |

### Mixing our limits with OpenStreetMap

The OSM Foundation's [collective database guideline](https://osmfoundation.org/wiki/Licence/Community_Guidelines/Collective_Database_Guideline_Guideline)
treats two datasets as independent when each data type in a region is either all OSM or all non-OSM.
Adding our own speed limits to OSM's in the same region would probably fall outside that, and
share-alike could then apply to our limits. The Phase 3 pack holds only OSM data,
so it is simply under ODbL and says so in its manifest. Decide before adding limits of our own whether to
publish the combined limits under ODbL. This is a reading of the guideline, not legal advice.

### Limits set by law

The [2012 revision of the Act](https://kta.co.ke/wp-content/uploads/2024/10/TRAFFIC-ACT_CAP-403.pdf), an
unofficial copy, says:

- Section 42(3): 50 km/h on any road within a trading centre, township, municipality or city, where the
  highway authority must put up signs showing where that begins and ends.
- Section 42(4): the Minister may set lower limits, shown by signs.
- The Speed Limits Rules, page 238:

| Vehicle | km/h |
|---|---|
| Cars and motorcycles, dual carriageway highways | 110 |
| Cars and motorcycles, single carriageway highways | 100 |
| Commercial vehicles, buses, matatus and other PSVs, any road | 80 |
| Articulated vehicles, any road | 80 |
| Any motor vehicle drawing one trailer | 65 |

Whether this is still the law is **not confirmed**. The
[official current Act](https://new.kenyalaw.org/akn/ke/act/1953/39/eng@2024-04-26) does not open for
automated reading. A [2014 bill](http://kenyalaw.org/kl/fileadmin/pdfdownloads/bills/2014/Traffic_Amendment_Bill2014No32.pdf)
proposed 30 km/h near schools, and no source found shows whether it passed. Someone must read the current
section 42 and Rules in a browser. Until then the app works out no limit from the law. This is a reading of
the text, not legal advice.

## Libraries

| Library | Licence |
|---|---|
| MapLibre Native Android | BSD 2-Clause |
| AndroidX, Hilt, Kotlin, coroutines, Material icons | Apache 2.0 |
| Roborazzi (tests only) | Apache 2.0 |
| Robolectric (tests only) | MIT |
| Gson, SQLite JDBC (desktop tool and tests only) | Apache 2.0 |
| OSM-binary `osmpbf` (desktop tool and tests only) | LGPL 3.0 |

## OpenStreetMap coverage in Kenya

Road segments (OSM ways, not kilometres), counted through Overpass on 25 December 2026.

| Roads | Segments | With `maxspeed` |
|---|---|---|
| Motorway and trunk | 3,759 | 783 (21%) |
| Primary | 1,264 | 137 (11%) |
| Motorway to tertiary | 15,944 | 2,307 (14%) |

`highway=speed_camera` nodes: 6. Enforcement relations: 0. By length, see the [coverage report](coverage-kenya.md).
