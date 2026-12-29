# 轻转 · Qingzhuan

在 Android 手机上转换图片、整理 PDF、提取文档正文与处理音视频。使用系统文件选择器，结果保存在你选的位置。无需账号，不申请网络权限。

**[Android 下载与版本说明](https://github.com/nacho-shiro/Qingzhuan/releases)** · [English](README.en.md) · [隐私说明](PRIVACY.md) · [变更记录](CHANGELOG.md) · [反馈](https://github.com/nacho-shiro/Qingzhuan/issues)

<p align="center">
<img src="docs/home.png" width="30%" alt="轻转首页，图片转换与常用工具">
<img src="docs/toolbox.png" width="30%" alt="本地图片、文档、表格和音视频工具">
<img src="docs/bulk.png" width="30%" alt="批量转换与合并工具">
</p>

## 安装与第一次使用

1. Android 8.0 及以上，建议更新 Android System WebView。标有 Pre-release 的版本是预览版。请先核对版本，再选择 Release 附件里的 `.apk`，核对同页 `SHA256SUMS.txt`。源码压缩包和 CI 未签名产物不用于直接安装。
2. 在首页选「转换图片」，选择格式和参数。也可以到「工具」选择其他处理方式。在系统文件选择器中选取文件。
3. 导出前核对实际大小和相关参数，再选择一个新文件名。打开「记录」查看、分享或移除条目。移除记录不会删除输出文件。
4. 处理时请保持前台，保留原件并预留空间。多选后可以在读取文件名时取消。写入失败时，若临时结果仍有效，可尝试「另存为」。请检查原位置是否有不完整的文件。

**保存核对**　应用在保存前复核临时文件长度，能取得普通文件的实际长度时再核对目标字节数。流式输出或云盘可能不提供长度，云端同步状态请在相应服务中确认。

**预览版用户**　正式版 `app.qingzhuan` 与预览版 `app.qingzhuan.preview` 可并存。预览版的文件留在原位置，应用内记录、模板、参数和文件授权不会自动迁移。后续正式版将使用同一发布证书。

## 真实文件处理范围

| 功能 | 支持范围 | 注意事项 |
|---|---|---|
| 图片转换与模板 | 静态图 → JPG、PNG、WebP。旋转、镜像、调色、长边和质量预设 | 大图先降采样，长边最高 2048 px。JPG 透明区域填白。模板可在单图和批量间复用 |
| 批量处理 | 多图统一转换为 ZIP、横竖拼图、图片转多页 PDF、UTF-8 文本拼接、ZIP 打包 | 可排序。任一项失败需重试，不支持后台断点续转 |
| PDF | 逐页输出 PNG 压缩包、多份 PDF 合并 | 需要可随机读取、无密码的文件。合并后页面为图像，不保留搜索、链接和表单 |
| 文档 | DOCX、PPTX、ODT 提取正文为 TXT 或重排 PDF。TXT 转 PDF 或基础 DOCX | 不保留原始排版或图片。无 OCR |
| 表格与字幕 | CSV 和 TSV 互转、导出二维 JSON、二维 JSON → CSV。SRT 和 VTT 互转或提取台词 | UTF-8 文本或文档正文 XML 合计最多 8 MiB。表格上限 30 万字段。复杂字幕样式可能丢失 |
| 音视频 | 从视频提取兼容 AAC 为 M4A，或导出 H.264 / HEVC 无声 MP4。支持的音轨解码为 16 位单声道或立体声 WAV | 由系统解码器和文件提供方决定兼容性，无通用视频转码 |
| 音视频拼接 | 相同配置的 AAC，或尺寸、方向和配置一致的 H.264 / HEVC 视频片段 | 视频须全部含兼容 AAC 或全部无音轨。不会重新编码改变码率或分辨率 |

「实验室」中的格式库、模拟队列和参数演示只使用示例数据。可演示的格式数量不代表实际转换能力。

## 核验与构建

发布证书 SHA-256 为 `01c099a67eb22ce534ce74b68d59404594c9ff2ea1244f1f982d5dbeabc54bb2`。可使用 Android SDK 的 `apksigner verify --verbose --print-certs` 核对。每个版本 APK 的文件摘要单独提供。

Windows 构建需要 PowerShell 7、JDK 17、Android SDK Platform 36 和 Build Tools 35.0.0。设置 `JAVA_HOME` 与 `ANDROID_HOME`，然后在仓库根目录执行以下命令。

```powershell
./build.ps1                 # 独立开发包 build/dev.apk
./build.ps1 -Unsigned       # 供维护者签名的 build/unsigned.apk
python -m pip install playwright
python -m playwright install chromium
python tests/ui.py --apk build/unsigned.apk
python tests/package.py --apk build/unsigned.apk
```

`./tests/device.ps1 -Serial <序列号>` 需要 adb、支持 libx264 和 AAC 的 FFmpeg 与获准使用的测试设备。使用独立包 `app.qingzhuan.qa`，创建合成样本，测试结束后移除测试包。开发版、自动化测试版和正式版使用不同的应用 ID。

[验收和发布说明](RELEASE-CHECKLIST.md) · [贡献指南](CONTRIBUTING.md) · [Apache License 2.0](LICENSE)
