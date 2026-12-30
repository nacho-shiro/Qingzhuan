# Qingzhuan Android media runtime

轻转 1.1.0 在设备上使用 FFmpegKit Full 的动态库。应用本身采用 Apache-2.0 许可。FFmpegKit 和 FFmpeg 采用 LGPL v3，其他依赖适用各自的许可。「帮助与隐私」中的「查看音视频开源组件与许可」提供离线文本。APK 的 `assets/media-notices.txt`、音视频组件源码附件中的 `media-notices.txt` 包含上游声明、许可全文及 Smart Exception 声明。

## Distribution

- [Application and media source downloads](https://github.com/nacho-shiro/Qingzhuan/releases/tag/v1.1.0) include the complete application tree, a separate media source bundle, the signed APK and file checksums. Install only the APK.
- [FFmpegKit Full 8.1.9 for Android](https://github.com/ffmpegkit-maintained/ffmpeg/releases/tag/v8.1.9-lts-android) is the maintained Full build without the optional GPL encoders. The selected [Maven Central AAR](https://repo.maven.apache.org/maven2/dev/ffmpegkit-maintained/ffmpeg-kit-full/8.1.9/) is pinned by SHA-256 in `scripts/media_deps.py`. Its shared objects for arm64-v8a and x86_64 are packaged unmodified. The Java classes and Smart Exception 0.2.1 are compiled to DEX. No desktop FFmpeg binary or QA media ships with the APK.
- The upstream notice is included verbatim. For this version use [the tagged build tree](https://github.com/ffmpegkit-maintained/ffmpeg/tree/469e560b89a9ba4cab357d2c306c676b0c611745) in place of the generic repository link in that notice. FFmpeg n8.1.3 in the FFmpeg and arthenica repositories resolves to [the same commit](https://github.com/FFmpeg/FFmpeg/commit/1041abdc962f4cc4f394aa8de9dc5236c0c3b9e7). The upstream tree includes its Android patches and configuration. See also [FFmpeg license information](https://ffmpeg.org/legal.html).
- The media archive contains 35 source tarballs, the Java and Common source JARs for Smart Exception, individual checksums, the source index and notices. `media-sources.json` lists filenames, revisions, download URLs and expected SHA-256 values. Verify the contents in the extracted directory using `sha256sum -c SHA256SUMS.txt`. The Android SDK, NDK and other build tools are separate prerequisites.

## HEVC encoding on Android

Each Kvazaar job runs in a fresh, non-exported `:hevc` process under the same Android application UID. Only the main app manages document access. The worker uses the staged files and exits when the app unbinds. This avoids reusing process-wide synchronization objects that Kvazaar releases on encoder shutdown. In the supplied source see `src/encoder.c` and `src/rdo.c` for the lifetime of the RD sampling state.

The muxer obtains HEVC parameter sets from the first encoded frame. This avoids generating a picture parameter set before Kvazaar initializes the frame's rate-control state. For Matroska output, the app uses a temporary MP4 and copies the encoded streams to MKV. The app checks the header and tests initial decoding before presenting the export. The QA suite also decodes complete HEVC outputs on a separate host.

## Native rebuild

Unpack `sources/ffmpeg-kit-8.1.9.tar.gz` and follow the included BUILD.md and `.github/workflows/build-81-free-full.yml`. The upstream Linux workflow uses Android NDK r27c. Inside `android-8.1-lts` use the upstream source selection in `scripts/source.sh`. The corresponding component archives are in `sources/`. When supplying those sources locally, unpack each archive in its component directory with its leading directory stripped, keeping the upstream patch and configure steps.

```sh
./android.sh --full --enable-android-media-codec --enable-android-zlib \
  --disable-lib-gnutls --disable-lib-tesseract --disable-lib-leptonica \
  --disable-lib-srt --disable-lib-chromaprint \
  --disable-arm-v7a --disable-arm-v7a-neon --disable-x86
```

## Replacing or modifying the libraries

Use the separate application source ZIP. For a local development build, place your compatible rebuilt AAR at `.tools/media/ffmpeg-kit-full-8.1.9.aar` and set the AAR entry in `scripts/media_deps.py` to its new SHA-256. Update the notices and library list if your build changes them. On Windows with PowerShell 7, Python 3.10+, JDK 17, SDK Platform 36 and Build Tools 35.0.0, set `ANDROID_HOME` and `JAVA_HOME` and run `./build.ps1`. The resulting `build/dev.apk` uses a local development key and a separate application ID. It can be installed next to the official build. Modifying, relinking and debugging changes to the LGPL components does not require the official signing key.

To reproduce just the source bundle, run `python scripts/media_sources.py --output build/media-sources.zip` from the application source tree. Use `--cache <directory>` with the extracted `sources` folder to reuse the tarballs. The script verifies the archives before packaging. Maven artifacts are cached separately under `.tools/media`. See the application README and RELEASE-CHECKLIST.md for verification steps.
