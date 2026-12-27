# 轻转 · Qingzhuan

Android 本地文件工具，支持图片转换、PDF 逐页导出、音视频轨道提取和文件合并。无需账号，应用不申请互联网权限。

**0.6.0 预发布** · Android 8.0+ · [English](README.en.md) · [隐私说明](PRIVACY.md) · [版本说明](CHANGELOG.md)

<p align="center">
<img src="docs/home.png" width="30%" alt="首页">
<img src="docs/toolbox.png" width="30%" alt="本地工具">
<img src="docs/bulk.png" width="30%" alt="批量工具">
</p>

## 可实际导出的内容

| 入口 | 输出与限制 |
|---|---|
| 首页 → 转换图片 | JPG、PNG、WebP。支持长边上限和有损质量预设。仅处理静态图，较大图片可能先降采样 |
| 批量 → 批量图片转换 | 多选图片，按序转换为相同格式并写入一个 ZIP。任何一项失败都需重试 |
| 工具 → PDF 转图片 | 可随机读取且无密码的 PDF，每页转为白底 PNG，按页码打包 ZIP |
| 工具 → 提取音频 | 复制视频中第一条兼容 AAC 轨道到 M4A |
| 工具 → 导出无声视频 | 复制第一条兼容 H.264 或 HEVC 视频轨道到 MP4，舍弃声音等其他轨道 |
| 批量 → 文件合并 | UTF-8 文本拼接、图片合成多页 PDF、横向或纵向拼图、ZIP 打包 |
| 记录 | 查看最近 100 项本地输出，打开、分享、移除或清空记录 |

音视频仅重新封装兼容的轨道，不更改编码、分辨率或码率。源格式支持取决于设备和文件提供方。实验室、示例队列和格式库只演示交互，不处理实际文件。演示参数组合数不代表可转换格式数。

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
