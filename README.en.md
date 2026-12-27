# Qingzhuan for Android

[简体中文](README.md) · Android 8+ · Chinese UI · 0.7.0 preview

Offline image conversion (JPEG, PNG, WebP), batch image conversion into ZIP, PDF rendering into PNG pages, image stitching, image-to-PDF, UTF-8 joining and ZIP creation. Extract the first compatible AAC track as M4A or copy H.264/HEVC video into a silent MP4. Additional tools include plain text extraction from DOCX/PPTX/ODT, text to PDF or DOCX, rasterized PDF merging, CSV/TSV/JSON tables, basic SRT and VTT subtitles, PCM WAV decoding and compatible AAC or MP4 stream joining. No general video transcoding or OCR. The format lab and simulated queue do not write files.

Use the system document picker and keep the app in the foreground. Large images may be downsampled. The app keeps up to 100 recent output references on the device. Clearing records leaves files intact. The app requests no internet access. External providers and share targets operate independently.

## Build

On Windows install PowerShell 7, JDK 17, Android SDK Platform 36 and Build Tools 35.0.0. Set JAVA_HOME and ANDROID_HOME. Run `./build.ps1` for a locally signed preview or `./build.ps1 -Unsigned` for an aligned unsigned APK. Never distribute a local test signing key. See the Chinese README for UI and device smoke tests.

Preview builds are for evaluation. Source is licensed under [Apache-2.0](LICENSE).
