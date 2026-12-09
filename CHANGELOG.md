# Changelog

The notable changes of each release, in the format of [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
From 1.0.0 on the versions follow [docs/STABILITY.md](docs/STABILITY.md); the upgrade steps are in
[docs/DEPLOYMENT.md](docs/DEPLOYMENT.md#upgrading-to-the-current-version).

## [Unreleased]

### Fixed

- Map of several drives: a drive on the other carriageway (e.g. a motorway, about 15 m apart) pulled the line back
  and forth into zigzags. Drives are merged into one line only up to 8 m apart across their direction.

## [1.0.1] - 2026-12-05

### Fixed

- Map matching of trackers with more than one point per second (e.g. 5 Hz): the points went to Valhalla with whole
  seconds, so points of the same second had no time to drive between them and the line zigzagged between the roads.
  The points matched before are matched again with `UPDATE track_point SET tk_match = 'P' WHERE tk_match IN ('M', 'U')`
  and the time of those drives.

## [1.0.0] - 2026-11-16

The first stable release, for own installations (owner, family and friends). From here on the API, the backups, the
CSV formats, the chart values and the device API of the trackers stay compatible within 1.x
([docs/STABILITY.md](docs/STABILITY.md)). An upgrade from 0.3.0 or later is expected to work; back up the database
first. The changes before are in the releases [0.2.0 to 0.11.0](https://github.com/3thr3n/car-ledger/releases).

### Added

- Links to an Impressum and a privacy policy for installations other people use: `carLedger.legal.imprintUrl` and
  `carLedger.legal.privacyUrl` show them on the landing page, in the sidebar and in the mails, answered by the public
  `GET /api/legal`. A draft of the privacy policy in English and German lists what CarLedger processes
  ([docs/PRIVACY_TEMPLATE.md](docs/PRIVACY_TEMPLATE.md)). ([#609](https://github.com/3thr3n/car-ledger/pull/609))
- Map matching with tiles built on another machine: `hack/map-matching/build-tiles.sh` builds them into an image of a
  registry, the chart `map-matching` 0.2.0 serves them with `tiles.volume` (Kubernetes 1.33+) and `imagePullSecrets`,
  in seconds and with about 150 MB of memory. ([#602](https://github.com/3thr3n/car-ledger/pull/602))

### Changed

- With map matching, the line between two matched points follows the road instead of cutting the curves: migration
  1.38.0 stores the road and sets the matched points to be matched once again. The distances of the track, its drives
  and the suggested trips are measured along the road. ([#608](https://github.com/3thr3n/car-ledger/pull/608))
- The map of a month is calculated in about half the time with a fraction of the memory, most of all how often the
  roads were driven. ([#606](https://github.com/3thr3n/car-ledger/pull/606))
- The default extract of the map matching is Germany, Austria and Switzerland in one file (`dach-latest`).
  ([#602](https://github.com/3thr3n/car-ledger/pull/602))
- The charts `car-ledger` and `stack` are 1.0.0.

### Fixed

- *Install firmware* of a tracker asks first when the partitions on the tracker are others than the ones of the
  firmware, since the points it hasn't sent yet are lost; before only *Update firmware only* asked, and called the
  install safer. ([#611](https://github.com/3thr3n/car-ledger/pull/611))
- A firmware manifest of spec 1 stays supported for all of 1.x, also once a newer spec is current, as
  [docs/STABILITY.md](docs/STABILITY.md) promises. ([#611](https://github.com/3thr3n/car-ledger/pull/611))
- The tiles of the map matching failed to build after about 30 minutes (`vector::_M_range_check`) from the three
  extracts of Germany, Austria and Switzerland that overlap at their borders.
  ([#602](https://github.com/3thr3n/car-ledger/pull/602))

[Unreleased]: https://github.com/3thr3n/car-ledger/compare/1.0.0...develop
[1.0.0]: https://github.com/3thr3n/car-ledger/compare/0.11.0...1.0.0
