# 轻转 · Qingzhuan

在 Android 手机上转换图片、整理 PDF、提取文档正文与处理音视频。使用系统文件选择器，结果保存在你选的位置。无需账号，不申请网络权限。

**[下载轻转 1.1.1 APK](https://github.com/nacho-shiro/Qingzhuan/releases/download/v1.1.1/Qingzhuan-1.1.1.apk)** · **[Android 下载与版本说明](https://github.com/nacho-shiro/Qingzhuan/releases)** · [English](README.en.md) · [隐私说明](PRIVACY.md) · [变更记录](CHANGELOG.md) · [反馈](https://github.com/nacho-shiro/Qingzhuan/issues)

<p align="center">
<img src="docs/home.png" width="30%" alt="轻转首页，图片转换与常用工具">
<img src="docs/toolbox.png" width="30%" alt="本地图片、文档、表格和音视频工具">
<img src="docs/bulk.png" width="30%" alt="批量转换与合并工具">
</p>

## 安装与第一次使用

**1.1.1 修复了带声音的 AVI 开头短暂停顿的问题。** 已安装 1.1.0 正式版的用户可直接覆盖升级。若之前导出的 AVI 有停顿，请从原片重新导出。

1. 轻转 1.1.1 适用于 Android 8.0 及以上的 **64 位 ARM 或 x86_64 系统**，不提供 32 位安装包。建议更新 Android System WebView。标有 Pre-release 的版本是预览版。请先核对版本，再选择 Release 附件里的 `.apk`，核对同页 `SHA256SUMS.txt`。源码压缩包和 CI 未签名产物不用于直接安装。
2. 在首页选「视频转换」「音频转换」或「转换图片」，也可到「工具」和「批量」选择其他操作。音视频设置底部有「核对导出详情」，确认后用系统选择器打开文件。
3. 导出前核对实际大小和相关参数，再选择一个新文件名。打开「记录」查看、分享或移除条目。移除记录不会删除输出文件。
4. 处理时请保持前台，保留原件并预留空间。多选后可以在读取文件名时取消。写入失败时，若临时结果仍有效，可尝试「另存为」。请检查原位置是否有不完整的文件。

**保存核对**　应用在保存前复核临时文件长度，能取得普通文件的实际长度时再核对目标字节数。流式输出或云盘可能不提供长度，云端同步状态请在相应服务中确认。

**预览版用户**　正式版 `app.qingzhuan` 与预览版 `app.qingzhuan.preview` 可并存。预览版的文件留在原位置，应用内记录、模板、参数和文件授权不会自动迁移。后续正式版将使用同一发布证书。

## 手机上转换音视频

想把视频里的声音保存为 MP3，在首页选「音频转换」，打开「声音」选音轨和采样率。想截取第 12.5 秒到第 42 秒，就在「剪辑」输入 12.5 和 42。确认参数并选视频。转换后可先试听，再选保存位置。

压缩视频可先用 MP4、H.264、长边 1280 px 和 3 Mbps。点击各选项可比较适用场景。单文件转换与同类批量工具共用模板，合并单独保存模板。轻转会复读成品轨道并试解码开头。实际大小、时长、画面和声音规格在保存前显示。内置试听与预览依赖系统播放器，动图和 ZIP 请保存后查看。

<p align="center">
<img src="docs/video.png" width="38%" alt="视频转换设置与当前编码说明">
<img src="docs/audio.png" width="38%" alt="音频转换与参数模板入口">
</p>

转码时源文件会临时复制到应用私有缓存。合并需同时容纳多个片段。用 H.265 导出 MKV 时还需要一份中间文件的空间。请为副本和输出留足空间。对于长视频、4K、H.265 或 VP9，建议先转一小段核对画质与耗时。不处理受保护内容或网络播放列表。

## 真实文件处理范围

| 功能 | 支持范围 | 注意事项 |
|---|---|---|
| 图片转换与模板 | 静态图 → JPG、PNG、WebP。旋转、镜像、调色、长边和质量预设 | 大图先降采样，长边最高 2048 px。JPG 透明区域填白。模板可在单图和批量间复用 |
| 批量处理 | 多图统一转换为 ZIP、横竖拼图、图片转多页 PDF、UTF-8 文本拼接、ZIP 打包 | 可排序。任一项失败需重试，不支持后台断点续转 |
| PDF | 逐页输出 PNG 压缩包、多份 PDF 合并 | 需要可随机读取、无密码的文件。合并后页面为图像，不保留搜索、链接和表单 |
| 文档 | DOCX、PPTX、ODT 提取正文为 TXT 或重排 PDF。TXT 转 PDF 或基础 DOCX | 不保留原始排版或图片。无 OCR |
| 表格与字幕 | CSV 和 TSV 互转、导出二维 JSON、二维 JSON → CSV。SRT 和 VTT 互转或提取台词 | UTF-8 文本或文档正文 XML 合计最多 8 MiB。表格上限 30 万字段。复杂字幕样式可能丢失 |
| 音频转码 | 音频或视频 → MP3、M4A（AAC）、WAV、FLAC、Opus、OGG（Vorbis）、AAC、AIFF、ALAC（M4A）、WMA | 前 4 条音轨中选一条，选择单声道、立体声或单独左右声道。可调音量、动态均衡、淡入淡出、速度、时长及相应格式的位深与码率 |
| 视频转码 | MP4、MOV、MKV、WebM、AVI，按容器选择 H.264、H.265、VP9、VP8 或 MPEG-4 Part 2 | 调整帧率、码率、尺寸、旋转、镜像和色调。取首条非封面视频和一条指定音轨，可静音。输出 8 位，不保留 HDR、字幕、章节和原标签 |
| 视频转动图 | GIF、APNG，可选循环次数，GIF 可调色数 | 无声，长边最多 720 px，时长最多 30 秒且不超过 600 帧 |
| 批量转码与合并 | 逐份转换最多 100 份文件并打包 ZIP。合并最多 16 份音频或 8 段视频 | 可排序。合并音频可从视频中取声。视频合并统一画布，有声和无声片段混合时自动补静音 |
| 系统音视频工具 | 提取兼容 AAC 为 M4A，导出 H.264 / HEVC 无声 MP4，或解码为 16 位 WAV | 可直接复用兼容轨道。系统解码能力影响可用性 |
| 音视频拼接 | 相同配置的 AAC，或尺寸、方向和配置一致的 H.264 / HEVC 视频片段 | 视频须全部含兼容 AAC 或全部无音轨。不会重新编码改变码率或分辨率 |

「实验室」中的格式库、模拟队列和参数演示只使用示例数据。可演示的格式数量不代表实际转换能力。

## 核验与构建

发布证书 SHA-256 为 `01c099a67eb22ce534ce74b68d59404594c9ff2ea1244f1f982d5dbeabc54bb2`。可使用 Android SDK 的 `apksigner verify --verbose --print-certs` 核对。每个版本 APK 的文件摘要单独提供。

Windows 构建需要 PowerShell 7、Python 3.10 及以上、JDK 17、Android SDK Platform 36 和 Build Tools 35.0.0。首次构建从 Maven Central 获取固定版本的组件，逐项核对 SHA-256。设置 `JAVA_HOME` 与 `ANDROID_HOME`，然后在仓库根目录执行以下命令。

```powershell
./build.ps1                 # 独立开发包 build/dev.apk
./build.ps1 -Unsigned       # 供维护者签名的 build/unsigned.apk
python -m pip install playwright
python -m playwright install chromium
python tests/ui.py --apk build/unsigned.apk
python tests/package.py --apk build/unsigned.apk
```

`./tests/device.ps1 -Serial <序列号>` 需要 adb、支持 libx264 和 AAC 的 FFmpeg 与获准使用的测试设备。使用独立包 `app.qingzhuan.qa`，创建合成样本，测试结束后移除测试包。开发版、自动化测试版和正式版使用不同的应用 ID。

[音视频运行库、源码和许可](docs/media-runtime.md) · [验收和发布说明](RELEASE-CHECKLIST.md) · [贡献指南](CONTRIBUTING.md) · [Apache License 2.0](LICENSE)
