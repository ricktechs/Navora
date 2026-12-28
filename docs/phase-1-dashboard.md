# Phase 1: design system and driving screen

Tap **See screen examples** to see it on invented data, which a strip at the top always points out. Tap the
strip to pick a state or switch between night and day. [Phase 2](phase-2-gps.md) added real GPS.

## Rules the screen follows

- Red means above the limit, with no hidden allowance. Amber starts 5 km/h below it, and that margin can
  be changed without moving the limit.
- Speed is judged only against limits from official, road-sign, OpenStreetMap or documented-rule sources.
  Reported or conflicting limits stay grey, with a dashed sign unlike a real one.
- With weak or lost GPS the limit is withdrawn, and a GPS notice replaces the next event.
- Status is always in words as well as colour. Text and status colours meet 4.5:1 contrast (tested).
- Night is the default whatever the phone's setting.
- Driving text grows up to 1.3 times with the phone's text setting. Beyond that it would push the speed
  and limit off small screens. Those digits are sized by the layout instead.
- Screens under 640 dp tall drop the small map in Dashboard mode so the gauge stays large.
- The map ignores touch while driving. The voice button turns spoken alerts on and off ([Phase 5](phase-5-alerts-and-voice.md)).

## Screenshots

`app/src/test/screenshots` holds the approved images: every state in both modes, plus landscape, small
phones, large text and day. They use a plain block in place of the map.

```
./gradlew :app:verifyRoborazziDebug   # compare with the approved images
./gradlew :app:recordRoborazziDebug   # replace them after an intended change
```

## Known limits

- The map uses a `TextureView`. The default `SurfaceView` left most of the map black after switching
  modes (`ModeSwitchTest`). `TextureView` can cost more battery, so measure it on a real phone in Phase 2.
- On a 16 GB Mac, booting the emulator during a full build ran out of memory. Run them in turn.
