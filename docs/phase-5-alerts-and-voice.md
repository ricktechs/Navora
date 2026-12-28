# Phase 5: alerts and voice

A drive now warns of speed cameras, of changes of the limit and of driving over it, on the screen and by voice. It needs
the Kenya pack ([Phase 3](phase-3-data-pack.md)). **It has only been tried on made-up trips.** Cameras come from
OpenStreetMap volunteers, not from NTSA. All of Kenya has 6, so most real cameras are missing.

## Which cameras concern the driver

- A camera drawn on a road belongs to that road. Otherwise every road about as near as the nearest could be meant.
- Each side of a dual carriageway is a road of its own, so a camera beside one side is not announced on the other.
- When the data does not say which road or direction is watched, the alert says "Possible camera". That is so beside a
  two-way road, in the median, and where the two sides nearly touch.
- The source's direction only rules out crossing roads. Contributors use it both for the way a camera looks and for the
  traffic it watches.
- A camera appears only once the app expects the car to pass it. After a junction where the driver may turn off, it waits.
- If the road becomes unclear after a warning, as beside an exit, the warning stays as "Possible camera" until the
  camera is passed or the car turns away.

## When it warns

| Alert | Time to react, on motorways and trunk roads | On other roads | Shortest distance |
|---|---|---|---|
| Camera | 15 s | 12 s | 200 m |
| Lower or first known limit | 12 s | 9 s | 120 m |
| Higher limit | 6 s | 6 s | 80 m |

The distance needed to slow down gently to the limit is added, up to 1 km in all.

## What is spoken

- One thing at a time. Cameras go first, then whatever is nearest.
- Nothing is repeated until 5 minutes after it was last ahead. A limit that returns after a gap in the data is not said
  again within 90 seconds.
- **Over the limit** is said after 4 seconds at 3 km/h or more above it, and again after 3 minutes at the earliest. The
  screen still turns red at 1 km/h over. The roadmap did not ask for this alert. It can be switched off by itself.
- Nothing is said while GPS is weak or lost, or the limit is unknown.
- **No school alerts.** The pack has school grounds, which do not show that the road has a signed school zone.

## The voice

- It uses the phone's own speech engine, and only voices that work without internet.
- Swahili needs an offline Swahili voice on the phone. Without one the app says so and speaks English.
- **The Swahili wording has not been checked by a fluent speaker.** It is in `Announcement.words` in `Announcer.kt`.
- Other audio is lowered while it speaks and restored afterwards. If the phone refuses, as during a call, it stays silent.
- **Voice alerts**, on the start screen and in the options of a drive or simulated trip, chooses the language and the
  kinds of alert and plays an example. The voice button turns speech on and off. The choices are kept.
- Simulated trips speak only at 1× playback.

## Results on made-up trips

```
tools/datapack/build/install/datapack/bin/datapack check-alerts roads.db 2400 21
```

This places invented cameras along random trips over the real roads, as the pack has too few real ones.

| Camera | GPS error | Passed | Said once | Not said | Said again | Stated as a fact |
|---|---|---|---|---|---|---|
| Drawn on this side of a dual carriageway | open, 2.5 m | 804 | 99.3% | 0.7% | 0.0% | 97.5% |
| Beside this side | open | 834 | 96.6% | 3.2% | 0.1% | 77.5% |
| Beside a two-way road | open | 4891 | 97.9% | 1.5% | 0.6% | 0.1% |
| Drawn on this side of a dual carriageway | poor, 12 m | 804 | 92.3% | 7.7% | 0.0% | 90.7% |
| Beside this side | poor | 834 | 90.8% | 9.1% | 0.1% | 74.0% |
| Beside a two-way road | poor | 4891 | 96.0% | 3.5% | 0.6% | 0.1% |

"Said once" means once each time it was passed. With good GPS 94 to 97% were said at least 5 seconds before.

Of 705 cameras beside the **opposite** side, 3 were announced with good GPS and 6 with poor GPS. The ones stated as a fact
came from cars at a junction or on a service road beside the camera, not from cars passing on the opposite side.
The others were "possible", where the two sides nearly touch.

After a warning, 3 to 5% disappeared more than 30 m before the camera with good GPS, and 7 to 8% with poor GPS.

`check-trip` lists everything said on a trip between two towns. From Nyeri to Nairobi at the dynamic speed that is 16
announcements in 106 minutes, 9 of them for driving over the limit.

## Known limits

- **Starting beside the Expressway.** A drive that begins on Uhuru Highway under the Nairobi Expressway can stay unsure of
  its road, and then says nothing. Trips that came there from elsewhere were matched: those on the Expressway stayed
  silent, and those on Uhuru Highway heard the camera.
- **A silent road is not a road without cameras.** The start screen says that they are known on few roads.
- **Mobile police checks** are not in the data.

## Checks

`AlertsTest` drives through small invented towns. Breaking each main rule on purpose makes at least one test fail.
`VoiceTest` uses the real speech engine of an emulator, with a test in the part of a music player. `TripSimulatorTest`
covers speech during simulated trips, and `PackInstallerTest` a camera from an installed pack.

## Still to do

1. Listen to it in a car, over the phone's speaker and over Bluetooth with music playing.
2. Have a fluent speaker check the Swahili, on a phone with a Swahili voice.
3. Compare the warnings with real cameras on a real drive.
