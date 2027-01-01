# Qingzhuan for Android

[Android downloads and release notes](https://github.com/nacho-shiro/Qingzhuan/releases) · [简体中文](README.md) · [Privacy](PRIVACY.md) · [Changes](CHANGELOG.md)

Releases marked **Pre-release** are preview builds. Choose the APK for the intended version and verify it against the checksums on the same release page.

Qingzhuan 1.1.1 offers offline tools with a Chinese interface for Android 8.0 and later on 64-bit ARM and x86_64 systems. There is no 32-bit package in this release. Use an up-to-date Android System WebView for the full interface. No account or internet permission is required. External file providers and share targets may communicate independently.

Version 1.1.1 fixes a brief pause at the start of AVI exports with MP3 audio. Install the update over 1.1.0 to keep your settings. If an existing export has this issue, convert the original video again.

The stable app ID is `app.qingzhuan`. The preview stays installed separately. Its files remain in their original folders. Settings, history, templates and document permissions are not migrated.

You can cancel while batch file names load. Before saving, the app checks that the temporary output still has the reviewed length. It also checks the written length for whole files when the provider exposes it. If a save fails, check the destination for a partial file and use Save As while the temporary result is available. Confirm remote sync in your storage service.

- Static image conversion to JPEG, PNG or WebP with reusable presets, rotation, mirroring and filters. Large images are downsampled. Batch output uses ZIP.
- Image stitching and PDF creation, rasterized PDF merging and PDF pages to PNG in ZIP. No encrypted PDF support. PDF merging loses selectable text and links.
- DOCX, PPTX or ODT body text to TXT or reflowed PDF. TXT to basic DOCX or PDF. CSV, TSV, two-dimensional JSON, SRT and VTT tools. The text or extracted body XML limit is 8 MiB. Tables support up to 300,000 fields.
- Convert music or a selected audio track from video to MP3, M4A (AAC), WAV, FLAC, Opus, OGG Vorbis, AAC, AIFF, ALAC (M4A) or WMA. Adjust channels, sample rate, depth, bitrate, volume, normalization, speed, fades and trim points as supported by each format.
- Export MP4, MOV, MKV, WebM or AVI video with H.264, H.265, VP9, VP8 or MPEG-4 Part 2 depending on the container. Set dimensions, frame rate, bitrate, rotation, mirroring and color. Silent GIF and APNG clips are limited to 30 seconds and 600 frames.
- Reuse templates and batch-convert up to 100 items to ZIP. Combine up to 16 audio files or 8 video clips. Clips of different sizes share a canvas. Silent segments are padded when mixed with clips containing sound.
- Review the converted media and preview single supported audio or video outputs before saving. Direct AAC extraction, track removal, system WAV decoding and concatenation of compatible tracks remain available.
- UTF-8 text joining, ZIP creation and up to 100 local output records.

Keep the app in the foreground and save to a new file. Confirm completed output before discarding any original. Device codecs and file providers affect compatibility. Allow room for private temporary copies and the output. Transcoded video is 8-bit with up to one audio track. HDR, subtitles, chapters and input tags are omitted. No protected content, OCR or resumable background queue. The lab only uses examples.

## Build and verify

Windows, PowerShell 7, Python 3.10+, JDK 17, Android Platform 36 and Build Tools 35.0.0 are required. Set JAVA_HOME and ANDROID_HOME. Run `./build.ps1` for a separate development installation or `./build.ps1 -Unsigned` for an unsigned production package. See [the test guide](RELEASE-CHECKLIST.md).

Compare the downloaded file with SHA256SUMS.txt. The release signing certificate SHA-256 is `01c099a67eb22ce534ce74b68d59404594c9ff2ea1244f1f982d5dbeabc54bb2`.

The application is licensed under [Apache-2.0](LICENSE). See [media sources and third-party licenses](docs/media-runtime.md) for the bundled shared libraries.
