# UtaFormatixPlus

A web app for converting singing-synthesis project files between formats.  
Based on [sdercolin/utaformatix3](https://github.com/sdercolin/utaformatix3).

## Changes in this fork

- Renamed/rebranded as **UtaFormatixPlus** (`v1.0.0`)
- Dark theme by default (original palette) + light theme toggle
- UI redesign and easier step navigation (back to previous step / completed steps)
- Keeps upstream format support and conversion features

## Features

- Import/export many singing synthesizer project formats (VSQX/VPR/VSQ/UST/USTX/CCS/SVP/S5P/DV/MID/MusicXML/UfData and more, depending on upstream support in this build)
- Preserve tracks, notes, tempo labels, time signatures (format-dependent)
- Lyrics tools: Japanese lyrics conversion, find/replace, lyrics mapping
- Phoneme conversion/mapping (supported formats only)
- Pitch conversion (supported formats only)
- Project zoom, slight-rest filling, project splitting

## Development

```bash
# run web app (dev)
./gradlew :jsBrowserDevelopmentRun

# build web distribution
./gradlew :jsBrowserDistribution
```

## Credits

- Upstream project: [sdercolin/utaformatix3](https://github.com/sdercolin/utaformatix3)
- Original contributors: [sdercolin](https://github.com/sdercolin), [ghosrt](https://github.com/ghosrt), [shine5402](https://github.com/shine5402), [adlez27](https://github.com/adlez27), [General Nuisance](https://github.com/GeneralNuisance0), [sevenc-nanashi](https://github.com/sevenc-nanashi)
- Original localization helpers: [白糖の正义铃](https://twitter.com/Yun_Shigure), [KagamineP](https://github.com/KagamineP), [Exorcism0666](https://github.com/Exorcism0666)
