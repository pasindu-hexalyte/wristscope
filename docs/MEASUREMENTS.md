# Measurements and limits

WristScope is not a certified instrument. Do not use it for safety, legal or occupational health
decisions.

## Sound

Audio is captured as 16-bit mono at 48 kHz (44.1 or 16 kHz if the watch refuses), from the
`UNPROCESSED` source where supported and `VOICE_RECOGNITION` otherwise. Samples stay in memory for
one 50 ms block and are never stored.

| Value | Calculation |
|---|---|
| Weighting | A or C curve from IEC 61672-1 as first-order digital filters, 0 dB at 1 kHz. Z is unfiltered. |
| dBFS | `20 log10(RMS)`, where an RMS of 1.0 is 0 dBFS. A full-scale sine reads -3.01. |
| Level | Exponential time weighting of the squared signal: Fast 125 ms or Slow 1 s. |
| LAeq | Mean of the squared signal over the session, then converted to dB. |
| Peak (C) | Largest C-weighted sample. |
| Dose | `100 x sum(t / T)`, `T = Tc x 2^(-(L - Lc) / ER)`, for levels at or above the threshold. |
| TWA | `Lc + ER / log10(2) x log10(dose / 100)`. Assumes the rest of the shift is quiet. |

`Tc` is criterion time, `Lc` criterion level and `ER` exchange rate. All are configurable.

The first 0.3 s of a session is discarded because microphones thump when they open.

### Which scale is shown

- **Calibrated**: dBFS plus the offset you saved against a reference meter.
- **Estimated**: dBFS plus 112.35 dB. This assumes the microphone follows Android's recommendation
  that 90 dB SPL at 1 kHz gives an RMS of 2500. Many do not, so expect errors of 10 dB or more. These
  readings are labelled `UNCAL EST` and have no decimals.
- **dBFS**: relative to digital full scale. Dose and TWA are hidden because they need absolute levels.

### Limits

- One offset corrects the level at the sound you calibrated with. It cannot correct an uneven
  microphone response.
- Watch microphones often compress or clip loud sound. Clipping shows "Input overload".
- The digital weighting falls below the standard curve above about 8 kHz, so very high-pitched sound
  reads low.
- Sleeves, wind and wrist movement all change the reading.

## Speed

Location updates run only during a session. Speed is the value in the location fix. If a fix has none,
speed is derived from two positions, but only when the distance between them exceeds their uncertainty.

A fix is rejected when it is older than 5 s (or three update intervals, if longer), out of order, less
accurate than 50 m, or impossible. When fixes stop, the speed disappears; the old value is not kept.

- **Smoothing** is an exponential average of 0.8 s (Light) or 2.5 s (Strong). Off shows raw values.
- **Distance** adds a step only when it exceeds 3 m and half the fix uncertainty, so standing still
  adds nothing. Gaps over 30 s are not bridged, so a long tunnel is missing from the total.
- **Average speed** is distance divided by time with a position, including stops.
- After 30 s standing still, updates slow to every 4 s until you move.

Satellite speed lags sudden acceleration and is unreliable indoors and between tall buildings. A watch
without its own GPS depends on a paired phone for fixes.

## Vibration

1. The accelerometer is read at up to 200, 100 or 50 Hz depending on battery mode. The rate shown is
   measured from sensor timestamps.
2. Gravity is estimated per axis with a 0.3 Hz low-pass filter and subtracted. The first 1.5 s is
   discarded while this settles.
3. An optional 40 Hz low-pass filter reduces noise. It is gentle: a 20 Hz vibration reads about 10% low.
4. RMS is taken over a sliding window of 0.5, 1, 2 or 5 s on all three axes together.
5. Peak is the largest instantaneous magnitude in the window and in the session.
6. Frequency comes from a Hann-windowed FFT of about 2.6 s (or the RMS window, if longer), with the power
   of the three axes added. Analysis starts at 1 Hz and stops at 45% of the sampling rate.

A dominant frequency is shown only when at least 35% of the energy sits around one peak and the
vibration is above the noise floor. "Tonal share" is that percentage. It is not an accuracy figure.

**Motion type** is a rule of thumb. Rotation above 1 rad/s, or a dominant frequency below 4 Hz, is
called wrist movement. A clear higher frequency is called vibration.

### Limits

- The watch measures a wrist. Skin and strap damp high frequencies, and arm movement adds low ones.
- Vibration above half the sampling rate can appear as a false lower frequency, because watch sensors
  do not all filter it out first.
- The app keeps its own haptics off during a vibration session. It cannot stop other apps or the system
  from buzzing, so turn on Do Not Disturb for careful measurements.
- The rest check records sensor noise to set the level below which vibration is ignored. It does not
  correct the accelerometer's scale.
