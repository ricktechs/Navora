# Phase 2: GPS and driving session

The driving screen now runs on the phone's GPS. The simulator is still there, from the start screen, and a
real drive always takes priority over it. There is no limit, road name or camera data on a real drive until
Phase 4, so those show as unknown.

## How a drive works

- The start screen explains the use of location before Android asks. Precise location is required.
- **Start drive** starts a foreground service, which keeps GPS running with the screen off. **End drive** is
  on the screen and in the notification. A drive never starts by itself.
- Background location permission is not requested. If Android kills the app mid-drive, the drive ends and
  must be started again.
- Readings come from the GPS receiver itself, about one a second, without Google Play services.

## Rules for speed and position

These live in `DriveTracker` and are tested without a phone.

| Situation | What is shown |
|---|---|
| Accuracy worse than 25 m, or speed accuracy worse than 9 km/h | Speed, marked less accurate |
| Accuracy worse than 75 m | Reading ignored |
| No reading for 2.5 s | Last speed, marked less accurate |
| No reading for 5 s | No speed, "GPS signal lost" |
| Impossible jump in place or speed | Ignored, unless three readings in a row agree |
| First reading after a loss, such as a tunnel | Accepted at once |
| Below 1.8 km/h | 0 |

Small wobble is damped, but changes over about 5 km/h pass straight through. In tests the shown speed stays
within 1 km/h of steady acceleration and hard braking. The limits above are starting values, not yet tuned
on a real drive.

## Recording and replay

Debug builds have a **Record raw GPS** switch on the start screen, off by default. Recordings show where
someone went: they stay in the app's private storage, are left out of backups, and must not be committed.

```
adb shell run-as com.navora.app ls no_backup/trips
adb exec-out run-as com.navora.app cat no_backup/trips/trip-NUMBER.csv > trip.csv
adb shell run-as com.navora.app rm no_backup/trips/trip-NUMBER.csv
```

`TripLog.replay` runs a recording through the same rules in a test. The committed one is synthetic.

## Still to do on a real phone

1. Drive with recording on: some of it with the screen off, some past tall buildings or under a bridge.
   Compare the speed with another GPS app and check the recording for gaps while the screen was off.
2. Measure battery, unplugged, for 30 minutes each: screen off, Dashboard mode and Map mode.

```
adb shell dumpsys batterystats --reset     # before; clears the phone's battery history
adb shell dumpsys batterystats com.navora.app   # after
```

Map mode against Dashboard mode on a tall phone does not isolate `TextureView`, as both draw a map.
Compare a build with `textureMode(false)` for that.

## Checks

`DriveServiceTest` feeds test readings to the GPS provider, turns the screen off and checks the speed stays
live, then that silence is reported as a lost signal. `OfflineMapTest` could fail depending on test order
because it only looked at the map when a frame finished; it now asks the map until the names appear.
