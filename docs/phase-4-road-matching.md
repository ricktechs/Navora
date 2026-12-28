# Phase 4: road matching and speed limits

A real drive now shows the road's name, its speed limit, and the next change of limit. It needs the Kenya pack
([Phase 3](phase-3-data-pack.md)). **It has only been tried on made-up trips.** The settings below need checking
against real recordings before anyone relies on them.

## How the car is matched

`RoadMatcher` in `:core:domain` keeps every plausible place at once, each with a probability. A reading moves
them along connected roads by the distance driven, then weighs them by position and heading.

- **Connections matter most.** A highway and its service road are told apart by how the car got there.
- **"On no known road" is always possible.** A road missing from the data tends to show as unknown.
- **Small offsets are not evidence.** GPS can be wrong by the same few metres for half a minute, so roads within
  that distance count as equally likely.
- **Standing still teaches nothing.** Movement is judged by measured speed, as the position wanders by itself.
- **Drivers mostly stay on their road.** Leaving it needs some evidence.

## What is shown

- A road or limit appears at 90% probability and goes when it falls below 75%, which stops flicker.
- The two are judged separately. If two possible roads share a limit, it shows even when the road does not.
- Both are withdrawn while GPS is weak or lost.
- The next change is shown up to 500 m ahead. The app looks along the road until a junction where the driver could
  as well go another way, slip roads included, so changes at interchanges are often not announced.
- A missing or disputed limit is never announced, nor is any change while the current limit is unsure.

## Results on made-up trips

```
gzip -dc tools/datapack/build/pack/roads.db.gz > roads.db
./gradlew :tools:datapack:installDist
tools/datapack/build/install/datapack/bin/datapack check-matching roads.db 1000 11
```

This drives random routes over the real Kenyan roads with invented speeds, stops and GPS errors. Below are 122
hours at each GPS level, on trips not used to choose the settings. Percentages are of time spent moving.

| Trips | GPS error | Road right | Road wrong | Limit right | Limit withheld | Limit wrong | Longest wrong |
|---|---|---|---|---|---|---|---|
| Roads with limits | open, 2.5 m | 98.17% | 0.12% | 98.93% | 1.06% | 0.03% | 4 s |
| Roads with limits | city, 6 m | 96.78% | 0.30% | 97.91% | 2.08% | 0.08% | 27 s |
| Roads with limits | poor, 12 m | 90.99% | 0.91% | 93.78% | 5.81% | 0.36% | 80 s |
| Main roads | open | 99.18% | 0.06% | 99.03% | 0.97% | 0.00% | 3 s |
| Main roads | city | 98.53% | 0.18% | 98.50% | 1.50% | 0.04% | 39 s |
| Main roads | poor | 94.58% | 0.41% | 95.01% | 4.99% | 0.11% | 53 s |
| Slip and service roads | open | 98.66% | 0.07% | 99.47% | 0.51% | 0.01% | 7 s |
| Slip and service roads | city | 97.80% | 0.12% | 98.30% | 1.67% | 0.02% | 18 s |
| Slip and service roads | poor | 92.56% | 0.51% | 93.64% | 6.34% | 0.11% | 54 s |

"Limit right" and "withheld" are shares of the time on roads that have a limit. When the road itself was hidden from
the matcher, a wrong name showed 1 to 8% of the time and a wrong limit up to 2.2%.

"Right" means it agrees with the pack. It does not mean the sign on the road says so.

## Known limits

- **Stacked roads.** The Nairobi Expressway runs above Uhuru Highway and Mombasa Road with different limits. GPS
  cannot tell them apart, so the match relies on having seen the car take a ramp. The longest wrong spells while
  settings were being chosen were mostly there.
- **Invented errors are kinder than real ones.** Reflections between tall buildings can last longer, and the
  made-up drivers stay on their road about as often as the matcher expects.
- **Turn restrictions are not in the pack**, so an illegal turn counts as possible.
- **The car on the map is not moved onto the road.** It stays where GPS puts it.
- **Private cars only.** Limits for other vehicles are stored but not chosen.

## Checks

`RoadMatcherTest` and `RoadAheadTest` use small invented towns: service roads, dual carriageways, bridges, stacked
and missing roads, one-way roads, slow traffic, standing still and long silences. Breaking each main rule on
purpose makes at least one of them fail. `PackInstallerTest` drives over an installed pack.

The emulator's `geo fix` command always reports a heading of north, so matching fails there on most roads. Use a
test provider that sets the heading, as `DriveServiceTest` does.

## Still to do

1. Record real drives (**Record raw GPS**) that include a dual carriageway, a service road beside it, and the
   Expressway corridor. Replay them through `RoadMatcher` and adjust the settings.
2. Compare the limits shown with the signs along the way.
