# Product & UX Backlog (Post-MVP)

Items intentionally kept out of the current minor-project (MVP) scope (`docs/product/SCOPE.md`) so the core offline-first Gram Panchayat workflows stay small, fast (`< 30 MB` APK), and verified.

- **Web Admin Multi-Language Toggle:** Localize `web-admin/` official dashboard chrome into Hindi alongside English for GP operators comfortable only in Hindi.
- **Offline Audio Compression Codec (Opus/AAC-LC):** Replace uncompressed 16-kHz WAV voice notes (`~1.9 MB/min`) with hardware AAC/Opus encoding where supported to further reduce cellular upload bandwidth.
- **Map Preview for Ward Pinpoint:** Lightweight static tile / boundary overlay in Grievance Step 3 & Field Inspections so citizens/workers can visually confirm pin inside GP boundary without external map SDK bloat.
- **Batch Photo Upload Progress Bar:** Per-attachment progress bar in My Complaints when 3–5 photos queue simultaneously on slow 2G/3G networks.
- **Dark Theme Colour Palette:** High-contrast OLED-friendly dark `ColorScheme` counterpart to `GramSetuLightColors` for evening official & field-worker usage.
- **On-Device Whisper / IndicASR Integration (`M7`):** Plug in quantized on-device ASR pack download flow for `>= 3 GB` RAM devices once model size fits within optional feature delivery budget.
