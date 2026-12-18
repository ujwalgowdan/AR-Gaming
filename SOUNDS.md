# Sound credits

Every sound in `app/src/main/res/raw` is listed here with its source and licence, because this repo is public.

## Recorded

| File | Used for | Source | Author | Licence |
| --- | --- | --- | --- | --- |
| `glass_break.ogg` | glass impact | https://commons.wikimedia.org/wiki/File:Glass_breaking_(Gravity_Sound).wav | Gravity Sound | CC BY 4.0 |
| `glass_break_2.ogg` | glass impact, second variant | https://commons.wikimedia.org/wiki/File:Glass_breaking_2_(Gravity_Sound).wav | Gravity Sound | CC BY 4.0 |

Both were converted from the original WAV to mono Ogg Vorbis at 44.1 kHz and loudness normalised to -16 LUFS
with a -1.5 dB true peak ceiling. No other changes.

Attribution for CC BY 4.0: "Glass breaking" by Gravity Sound, via Wikimedia Commons, licensed under
Creative Commons Attribution 4.0 (https://creativecommons.org/licenses/by/4.0/).

## Generated

| File | Used for | How |
| --- | --- | --- |
| `ball_roll.ogg` | rolling loop | generated: low-passed noise with a 7 Hz wobble, 2 s loop, faded at both ends |
| `ball_impact.ogg` | roll start and stop, light contact | generated: short damped tone at 180 Hz and 95 Hz with a click transient |

These two are placeholders for a recorded wooden ball roll. They are ours, so no licence applies. Replace them
with a CC0 recording when one is found, and keep this file in step with the raw folder.

## Replay

The 0.5x replay plays the same break recording at 0.62x rate, so the sound slows with the picture rather than
sitting on top of it.
