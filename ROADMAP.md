# Navora roadmap

Last updated: 28 December 2026

**Now:** Phase 5 works on made-up trips and is ready for review. **Next:** a real drive, to check Phases 2, 4 and 5.

| Phase | Status |
|---|---|
| 0. Foundation and risk checks | Done |
| 1. Design system and driving screen | Built, look awaiting approval |
| 2. GPS and driving session | Built, real drive and battery test remaining |
| 3. Kenya data pack | Done, from OpenStreetMap |
| 4. Road matching and speed limits | Built, real drive remaining |
| 5. Alerts and voice | Built, review and real drive remaining |
| 6. Explore, details, history, data status | Not started |
| 7. Sync and community reports | Not started |
| 8. Car experience | Not started |
| 9. Hardening and release | Not started |

Phases 0 to 5 make a usable advisory app. Stop for review after each phase, especially Phase 4.

## Picking up again

- Phase 5 is on the branch `phase-5-alerts`. `main` holds Phases 0 to 4, and is public on [GitHub](https://github.com/ricktechs/Navora).
- On a new phone, tap **Get the Kenya map** first. Without it, debug builds only have a map of central Nairobi.
- Run the app and tap **Start drive**, or **Simulate a trip** to drive between two towns on made-up GPS. **See screen
  examples** and then the **SIMULATED** strip shows each state.
- Details: [Phase 0](docs/phase-0-foundation.md), [Phase 1](docs/phase-1-dashboard.md),
  [Phase 2](docs/phase-2-gps.md), [Phase 3](docs/phase-3-data-pack.md),
  [Phase 4](docs/phase-4-road-matching.md), [Phase 5](docs/phase-5-alerts-and-voice.md),
  [coverage](docs/coverage-kenya.md), [sources and licences](docs/source-and-licence-register.md).

All 174 tests pass (166 on the computer, 8 on an emulator), and the full Kenya pack was downloaded, installed
and used in airplane mode on an emulator. No real drive has been made yet.

## Open decisions

1. **Look:** are the colours, typeface, gauge and layout approved?
2. **Red threshold:** red starts 1 km/h over the limit and amber 5 km/h below it. Suggested: keep red strict.
3. **Real drive:** who will do the drive and battery test in [Phase 2](docs/phase-2-gps.md)?
4. **Missing limits:** 98% of road length has no limit, and trunk roads 81%. Should we survey signs, ask
   KeNHA and NTSA, or both?

## Settled

- App ID: `com.navora.app`.
- The pack is hosted as a GitHub release of the public repository.

Suggested in the plan and in use unless changed:

- Private cars first, with room in the data model for PSVs, trucks and trailers.
- Android 8.0 or later.
- No backend until Phase 7: hosted data files, with reports kept on the phone.
- Bluetooth offers a tap-to-start notification, which avoids asking for background location.

## Questions for people outside the project

None blocks Phase 4. The findings so far are in the [register](docs/source-and-licence-register.md).

- [ ] Read the current section 42 and Speed Limits Rules on the Kenya Law site in a browser. Only the 2012
      text could be read here. No limit is worked out from the law until this is settled.
- [ ] Ask NTSA for an official camera list and its reuse terms. None is published. OpenStreetMap has 6 cameras.
- [ ] Ask KeNHA for road and limit data and its terms. None is published with a licence.
- [ ] Decide whether our own limits can be published under OpenStreetMap's licence (ODbL), before adding any.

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
- [x] Import OpenStreetMap roads and limits with the desktop tool
- [x] Database for road segments, limits per direction and vehicle type, cameras and zones
- [x] Source, date and verification status on every record
- [x] Rules for conflicting sources, keeping every original record
- [x] Coverage report showing missing and conflicting limits
- [x] Offline Kenya map file and how it reaches the phone
- [x] Choose a host for the pack and set it in release builds

Done when every limit shows its source and conflicts are preserved.

### Phase 4: Road matching and speed limits
- [x] Match the car to the right road and direction, with a confidence score
- [x] Tell parallel roads and opposite carriageways apart
- [x] Avoid flickering between roads or limits
- [x] Look ahead along the likely road (uncertain at junctions, as there is no chosen route)
- [x] Simulated trips between Kenyan towns in the app, at a dynamic or custom speed, with a score at the end
- [ ] Check matching on recorded real drives, and limits against road signs

Done when test trips match correctly and low confidence shows "unknown".

### Phase 5: Alerts and voice
- [x] Camera alerts for the driver's direction only
- [x] Warning distance that adapts to speed and road
- [x] Priority queue, cooldowns and no repeated alerts
- [x] English speech, with Swahili where the phone supports it
- [x] Voice settings and preview, and a working voice button
- [x] Lower other audio while speaking, then restore it
- [ ] Check the voice in a car, and the Swahili wording with a fluent speaker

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
