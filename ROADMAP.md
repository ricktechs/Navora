# Navora roadmap

Last updated: 25 December 2026

**Now:** Phase 2 is built and tested on an emulator. **Next:** a real drive and battery measurement on a phone.

| Phase | Status |
|---|---|
| 0. Foundation and risk checks | Done |
| 1. Design system and driving screen | Built, look awaiting approval |
| 2. GPS and driving session | Built, real drive and battery test remaining |
| 3. Kenya data pack | Not started, has open questions |
| 4. Road matching and speed limits | Not started |
| 5. Alerts and voice | Not started |
| 6. Explore, details, history, data status | Not started |
| 7. Sync and community reports | Not started |
| 8. Car experience | Not started |
| 9. Hardening and release | Not started |

Phases 0 to 5 make a usable advisory app. Stop for review after each phase, especially Phase 4.

## Picking up again

- Latest work is on the `phase-2-gps` branch, which includes Phases 0 and 1. `main` still holds only the
  original template. Nothing has been merged or pushed, and no remote is set up.
- Run the app and tap **Start drive**, or **Try a simulated drive** and then the **SIMULATED** strip to see
  each state.
- Details: [Phase 0](docs/phase-0-foundation.md), [Phase 1](docs/phase-1-dashboard.md),
  [Phase 2](docs/phase-2-gps.md), [sources and licences](docs/source-and-licence-register.md).

All 75 tests pass (70 on the computer, 5 on an emulator), and the release build ran a drive on emulated
GPS. No real drive has been made yet.

## Open decisions

1. **Look:** are the colours, typeface, gauge and layout approved?
2. **Red threshold:** red starts 1 km/h over the limit and amber 5 km/h below it. Suggested: keep red strict.
3. **Real drive:** who will do the drive and battery test in [Phase 2](docs/phase-2-gps.md)?

## Settled

- App ID: `com.navora.app`.

Suggested in the plan and in use unless changed:

- Private cars first, with room in the data model for PSVs, trucks and trailers.
- Android 8.0 or later.
- No backend until Phase 7: hosted data files, with reports kept on the phone.
- Bluetooth offers a tap-to-start notification, which avoids asking for background location.

## Must be resolved before Phase 3

- [ ] Read the current Traffic Act and Speed Limits Rules. The 50 km/h town rule may have been replaced by
      one about schools. No limit is inferred until this is settled.
- [ ] Find an official camera source and its reuse terms. None has been found from NTSA.
- [ ] Research KeNHA road data and its terms.
- [ ] Decide whether our own limits can be published under OpenStreetMap's licence (ODbL), which mixing the
      two may require.

## Done

### Phase 0
- [x] Git repository, app ID, seven modules, Hilt and Room
- [x] Map of Nairobi drawn fully offline; all of Kenya estimated at 114 MB (zoom 13) or 228 MB (zoom 14)
- [x] OpenStreetMap coverage measured: 14% of main-road segments have a speed limit
- [x] Source and licence register
- [x] Release build crash fixed

### Phase 1
- [x] Night and day themes, typeface, icons and driving components
- [x] Map and Dashboard modes, in portrait and landscape
- [x] Unknown, conflicting and reported limits, and weak or lost GPS
- [x] Simulated drive, always labelled as not real
- [x] 32 screenshot tests
- [x] Black map after switching modes fixed

## Remaining

### Phase 2: GPS and driving session
- [x] Location permission, with a clear explanation first
- [x] Trip tracking that continues with the screen off
- [x] Speed smoothing that keeps real changes visible
- [x] Handling of GPS jumps, poor accuracy and lost signal
- [x] Trip recording and replay for tests
- [x] Replace the simulator as the main source of the driving screen
- [ ] Check speed, gaps and screen-off tracking on a real drive
- [ ] Measure battery use on a real phone, including the map's `TextureView`

Done when speed stays live with the screen off and the display admits when GPS is poor.

### Phase 3: Kenya data pack
- [ ] Import OpenStreetMap roads and limits with the desktop tool
- [ ] Database for road segments, limits per direction and vehicle type, cameras and zones
- [ ] Source, date and verification status on every record
- [ ] Rules for conflicting sources, keeping every original record
- [ ] Coverage report showing missing and conflicting limits
- [ ] Offline Kenya map file and how it reaches the phone

Done when every limit shows its source and conflicts are preserved.

### Phase 4: Road matching and speed limits
- [ ] Match the car to the right road and direction, with a confidence score
- [ ] Tell parallel roads and opposite carriageways apart
- [ ] Avoid flickering between roads or limits
- [ ] Look ahead along the likely road (uncertain at junctions, as there is no chosen route)

Done when test trips match correctly and low confidence shows "unknown".

### Phase 5: Alerts and voice
- [ ] Camera alerts for the driver's direction only
- [ ] Warning distance that adapts to speed and road
- [ ] Priority queue, cooldowns and no repeated alerts
- [ ] English speech, with Swahili where the phone supports it
- [ ] Voice settings and preview, and a working voice button
- [ ] Lower other audio while speaking, then restore it

Done when a replayed trip gives each alert once, in order, and none for the opposite carriageway.

### Phase 6: Explore, details, history and data status
- [ ] Map exploration, and camera and limit detail screens
- [ ] Data freshness and coverage screen
- [ ] Trip statistics, with controls to turn off, export and delete history
- [ ] In-app licence list

Done when any limit or camera can be traced to its source.

### Phase 7: Sync and community reports
- [ ] Incremental data updates and stale-data warnings
- [ ] Reports with optional photo, location, direction and notes, including withdrawal
- [ ] Backend and review process (needs a reviewer)

Done when a failed update keeps the old data and no report appears verified without review.

### Phase 8: Car experience
- [ ] Trusted car Bluetooth devices with tap-to-start
- [ ] Speech through the car's audio
- [ ] Android Auto feasibility note (its navigation category is for turn-by-turn apps)
- [ ] Vehicle boundary documentation; it stays read-only and disabled

Done when only chosen devices prompt and no code can write to a vehicle.

### Phase 9: Hardening and release
- [ ] Battery, accessibility, security and privacy checks
- [ ] Range of Android versions and phones
- [ ] Supervised road tests
- [ ] App icon, signing and Google Play disclosures
- [ ] Published list of known limitations

Done when the full test suite passes and the limitations are published.
