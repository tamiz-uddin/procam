# ProCam

A flagship Android camera app built on **Kotlin + Jetpack Compose + CameraX**, combining a **Liquid Glass** UI with runtime hardware capability gating so a single APK runs cleanly on every Android device (`minSdk 24` · `targetSdk 35`).

---

## Flagship Camera Benchmark Synthesis

ProCam integrates the strongest features across top mobile camera apps into one cohesive, device-adaptive pipeline:

| Inspiration | Features Built into ProCam |
|---|---|
| **Apple iOS / macOS Golden Gate 27** | Real-time **Pure Liquid Glass** engine (`GlassBackdrop.kt`) that samples, blurs, and refracts the live camera preview inside crystal-clear frosted pills with prismatic Fresnel specular rims, plus tap-to-focus + vertical Exposure Sun scrubber, long-press **AE/AF Lock**, and 3D blurred flip on lens switch |
| **Portrait Mode & Studio Lighting** | Dedicated **PORTRAIT** mode with face- and focus-aware computational optical bokeh (`f/1.4 – f/8.0` aperture scrubber) and 6 Studio Lighting effects (`Natural`, `Studio`, `Contour`, `Stage`, `Stage B&W`, `Warm Halo`) |
| **Computational ISP & Optical FX** | Memory-safe `AdvancedImageProcessor` with `Smart HDR`, `Crisp Pro`, `Ultra Vivid`, and `RAW-Like` modes (local-luminance shadow/highlight recovery, high-ISO chroma denoise, noise-cored sharpening, skin-safe vibrance) + `Halation`, `Pro-Mist`, `Vignette`, and `35mm Grain` |
| **Dynamic Multi-Lens Switching** | `LensCatalog` probes both fused `LOGICAL_MULTI_CAMERA` sub-sensors and standalone optical Camera IDs (`1×` Wide + `2×`/`3×` Optical), auto-switching lenses at optical zoom thresholds with a live **Active Optical Lens** telemetry pill |
| **Leica LUX / Hasselblad Master** | **Obsidian Frame** & **Gallery Ivory** exhibition border watermarks with 6-blade geometric aperture emblem, custom signature, vertical hairline rule, and real EXIF (`focal · aperture · shutter · ISO`), plus live GPU **Film Simulation Looks** (`Standard`, `Leica Natural`, `Vivid Chrome`, `Golden Hour`, `Teal Cinema`, `Silver B&W`) |
| **Halide Mark II / Sony Photo Pro** | Glass **Pro Manual Deck** (`ISO`, `Shutter`, `Manual Focus` with `AF`/`∞`, `EV ±`, `White Balance` presets), bezier-curve live Luminance Histogram with shadow/highlight clipping (`SHD`/`HLT %`), 4 composition grids (`3×3`, `Golden Phi`, `Square`, `Crosshair`), and haptic-latching Horizon Spirit Level |
| **Blackmagic / Pixel Camera** | Dynamic Video Quality selection (`SD` / `HD` / `FHD` / `4K` probed per lens), Video **Pause / Resume** & Mic Mute, framing mattes (`4:3`, `16:9`, `1:1`, `2.39:1`, `FULL`), smooth logarithmic servo zoom (`0.5×`–`10×`), live capture thumbnail squircle, and smooth counter-rotation of HUD icons between Portrait and Landscape |

---

## Build and run

```bash
# Unit tests
JAVA_HOME=/mnt/Work/mobile-apps/.toolchain/jdk ./gradlew :app:testDebugUnitTest

# Debug APK
JAVA_HOME=/mnt/Work/mobile-apps/.toolchain/jdk ./gradlew :app:assembleDebug
```

A verified debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`.

---

## Source map

```
app/src/main/java/com/mistral/procam/
├── MainActivity.kt                  edge-to-edge host; unlocked orientation
├── core/
│   ├── AdvancedImageProcessor.kt    Smart HDR, chroma denoise, cored sharpen, skin vibrance & optical FX
│   ├── CameraCapabilities.kt        per-lens HAL probe, LensCatalog, zoom presets, video qualities, WB
│   ├── CameraPrefs.kt               SharedPreferences persistence for user preferences
│   ├── FilmLook.kt                  GPU/JPEG 4x5 film simulation matrices & aspect-ratio cropping
│   ├── ImageFinisher.kt             single-pass mirror, crop, portrait, ISP, film look, watermark, thumbnail
│   ├── LevelSensor.kt               accelerometer roll, haptic level, cardinal hysteresis & counter-rotation
│   ├── LumaAnalyzer.kt              YUV luminance histogram + shadow/highlight clipping stats
│   ├── MediaSink.kt                 MediaStore (API 29+) / file + media scan (API 24-28)
│   └── PortraitProcessor.kt         face/focus-aware optical bokeh & 6 studio portrait lighting effects
├── camera/
│   └── ProCamera.kt                 CameraX wrapper: rebinding, Camera ID filter, active physical ID, pause/resume
└── ui/
    ├── CameraViewModel.kt           state, dynamic optical lens switching, servo zoom, portrait & ISP state
    ├── CameraScreen.kt              live GPU preview, pure glass backdrop provider, 3D lens flip, gestures
    ├── components/
    │   ├── Overlays.kt              grid, aspect matte, level, bezier histogram, portrait/FX live preview
    │   ├── Controls.kt              pure glass top pill, quick deck, look/FX strip, portrait deck, zoom dial
    │   └── StudioSheet.kt           live Watermark Studio, ISP selector & discovered optical lenses report
    └── theme/
        ├── Theme.kt                 dark obsidian, warm gold palette & optical glass text shadows
        ├── Glass.kt                 pureLiquidGlass refraction modifier, Fresnel rims & spring primitives
        └── GlassBackdrop.kt         real-time TextureView sampler + 3-pass separable frosted blur engine
```
