# 轻转 · Qingzhuan

Android 本地文件工具，支持图片转换、PDF 逐页导出、音视频轨道提取和文件合并。无需账号，应用不申请互联网权限。

**0.7.0 预发布** · Android 8.0+ · [English](README.en.md) · [隐私说明](PRIVACY.md) · [版本说明](CHANGELOG.md)

<p align="center">
<img src="docs/home.png" width="30%" alt="首页">
<img src="docs/toolbox.png" width="30%" alt="本地工具">
<img src="docs/bulk.png" width="30%" alt="批量工具">
</p>

[下载 0.7.0 预览版](https://github.com/nacho-shiro/Qingzhuan/releases/tag/v0.7.0-preview) · [反馈问题](https://github.com/nacho-shiro/Qingzhuan/issues)

## 可实际导出的内容

| 入口 | 输出与限制 |
|---|---|
| 首页 → 转换图片 | JPG、PNG、WebP。支持长边上限和有损质量预设。仅处理静态图，较大图片可能先降采样 |
| 批量 → 批量图片转换 | 多选图片，按序转换为相同格式并写入一个 ZIP。任何一项失败都需重试 |
| 工具 → PDF 转图片 | 可随机读取且无密码的 PDF，每页转为白底 PNG，按页码打包 ZIP |
| 工具 → 提取音频 | 复制视频中第一条兼容 AAC 轨道到 M4A |
| 工具 → 导出无声视频 | 复制第一条兼容 H.264 或 HEVC 视频轨道到 MP4，舍弃声音等其他轨道 |
| 批量 → 文件合并 | UTF-8 文本拼接、图片合成多页 PDF、横向或纵向拼图、ZIP 打包 |
| 工具 → 文档与文字 | DOCX、PPTX、ODT 正文提取为 TXT 或重排 PDF；TXT 转 PDF 或基础 DOCX。不保留原版式 |
| 工具 → 表格与字幕 | CSV、TSV、二维 JSON 数组互转（JSON 导出到 CSV），SRT 与 VTT 互转及字幕转纯文字。UTF-8 文本或解压正文 XML 合计最多 8 MiB |
| 批量 → 合并 PDF | 无密码 PDF 逐页渲染后合并，链接和可搜索文字会丢失 |
| 工具 → 解码为 WAV | 系统解码器支持的音频轨道转单声道或立体声 16 位 PCM |
| 批量 → 拼接音视频 | 编码配置一致的 AAC，或尺寸方向和配置一致的 H.264 / HEVC 片段，所有片段须同时含兼容 AAC 或均无音轨 |
| 记录 | 查看最近 100 项本地输出，打开、分享、移除或清空记录 |

视频提取和拼接仅重新封装兼容轨道，不更改分辨率或码率。图片支持旋转、镜像、灰度、鲜艳与负片。源格式支持取决于设备和文件提供方。实验室、示例队列和格式库只演示交互，不处理实际文件。演示参数组合数不代表可转换格式数。

## 安装与使用

选择发布附件中的 APK，核对 SHA256SUMS.txt 后再安装。自行构建的体验证书与其他构建者不同，可能不能直接覆盖。请保留原始文件，选择新的输出位置。处理期间保持前台并预留缓存空间。遇到失败请检查剩余空间和输入格式，取消或写入中断后请检查目标位置。

## 从源码构建

使用 Windows、PowerShell 7、JDK 17、Android SDK Platform 36、Build Tools 35.0.0。配置 JAVA_HOME 和 ANDROID_HOME，在项目根目录执行：

```powershell
./build.ps1
./build.ps1 -Unsigned
```

第一条产生体验 APK，首次运行会生成仅用于本地测试的密钥。第二条生成 build/unsigned.apk，用于独立签名。不要把体验密钥当成生产密钥。GitHub Actions 仅上传未签名构建，不发布、不接触生产密钥。

## 测试

```powershell
python -m pip install playwright
python -m playwright install chromium
python tests/ui.py
```

真机测试另需 adb 和支持 libx264、AAC 的 FFmpeg。执行 `./tests/device.ps1 -Serial <序列号>` 会安装同签名测试 APK，生成临时样本并在结束时装回普通体验 APK。仅在获准的测试设备上运行，保持屏幕解锁。测试不读取个人文档。

[发布和验收清单](RELEASE-CHECKLIST.md) · [反馈问题](CONTRIBUTING.md)

## 授权

源码采用 [Apache License 2.0](LICENSE) 授权。
