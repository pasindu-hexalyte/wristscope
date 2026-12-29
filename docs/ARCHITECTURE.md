# Architecture

```
features/     Compose screens and view models, one package per feature
core/         design system, navigation, permissions, utilities
services/     monitoring sessions, foreground service, notifications
domain/       models, signal processing and export format; no Android imports
sensors/      microphone, location and motion sources as cold Flows
data/         Room sessions, DataStore settings, file export
```

`AppContainer` wires everything by hand. There is no dependency injection framework.

## Sessions

An `InstrumentMonitor` owns one instrument's session and publishes a `StateFlow<MonitorState>`. The three
monitors live in the application container, so navigation, appearance changes and activity recreation
do not affect them. Each does its work on a single-threaded dispatcher.

The sensor `Flow` is collected only while a session runs. Pausing cancels the collection, which releases
the microphone, location updates or sensor listener. A sensor error pauses the session and keeps its data.

Samples are reduced to at most 240 history buckets; when full, neighbours merge. Progress is saved to
Room every minute, so if the system kills the app the session stays in history, marked interrupted.

Sampling, filter, scale and exposure settings are fixed when a session starts and stored with it. Units,
appearance and alert levels apply immediately.

## Appearance

`InstrumentScaffold` receives the same state for both modes and swaps only the face. All text goes
through `Format`, and ticks and needle share `GaugeScale`, so the two modes cannot disagree.

## Background work

`MonitoringService` runs while any session exists and carries only the service types in use:

| Instrument | Type |
|---|---|
| Sound | `microphone` |
| Speed | `location` |
| Vibration | `specialUse` on Android 14+, none before |

Android has no service type for general motion sensing, and `health` is meant for fitness apps. Google
Play reviews `specialUse` declarations, so expect to justify it when publishing.

Sessions start only from the visible app, as Android requires for the microphone and location. If the
system ends the service it is not restarted, because Android would not return the microphone.

A partial wake lock is held only while sound or vibration is actively measuring.

## Saving power

- With the screen off or in ambient mode, publishing drops to once a second and the FFT to every 10 s.
- `collectWhileVisible` freezes the regular screens in ambient mode. The ambient screen is a static
  snapshot replaced when the system sends its update, about once a minute.
- Only the needle layer of a dial redraws. The printed face is cached.

## Not included

Phone companion and Data Layer sync. The watch app does not depend on either.
