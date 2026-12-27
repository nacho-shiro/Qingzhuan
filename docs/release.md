# 轻转 1.0.0 · Android 正式版

下载 **Qingzhuan-1.0.0.apk**。支持 Android 8.0 及以上，完整界面需要较新的 Android System WebView。应用在手机上处理文件，无需账号，不申请联网权限。

**从 0.7.0 预览版迁移**　正式版使用独立的应用 ID `app.qingzhuan` 和长期发布签名，安装后两个图标可共存。原来的文件留在原保存位置。记录、模板、参数和已授予的访问权限不会自动迁移。请先用文件管理器确认已有文件，再决定是否保留预览版。

## 可以做什么

- 图片转换为 JPG、PNG、WebP，可旋转、镜像、调色。为单图与批量转换创建共用模板。
- 批量图片转 ZIP，拼接长图，合成 PDF，PDF 逐页渲染或合并，文本拼接与 ZIP 打包。
- DOCX、PPTX、ODT 提取文本或重排 PDF，TXT 生成 PDF 或基础 DOCX。支持表格与字幕的常用转换。
- 提取 AAC，导出无声视频，解码为 WAV，拼接编码参数匹配的音频或视频。
- 保存前核对实际大小与规格。退出保存位置选择器后可重新选择。最近 100 项输出可打开、分享或从记录中移除，移除记录会保留已保存的文件。

## 使用前请留意

请保留原件、使用新的文件名并保持应用在前台。大图会降采样，PDF 合并后失去文字搜索与链接。Office 文档提取不还原原版式。文本或正文 XML 合计最多 8 MiB，CSV/TSV 和二维 JSON 表格最多 30 万个字段。不同设备解码能力和云盘行为有差异。实验室使用示例文件，不能生成真实输出。当前没有 OCR、任意格式转码或后台断点续转。

## 下载核对

APK 与源码的 SHA-256 见附件 `SHA256SUMS.txt`。Windows 可运行 `Get-FileHash .\Qingzhuan-1.0.0.apk -Algorithm SHA256`。发布证书 SHA-256 为 `01c099a67eb22ce534ce74b68d59404594c9ff2ea1244f1f982d5dbeabc54bb2`。

[功能与限制](https://github.com/nacho-shiro/Qingzhuan/blob/v1.0.0/README.md) · [隐私说明](https://github.com/nacho-shiro/Qingzhuan/blob/v1.0.0/PRIVACY.md) · [测试记录](https://github.com/nacho-shiro/Qingzhuan/blob/v1.0.0/RELEASE-CHECKLIST.md) · [反馈问题](https://github.com/nacho-shiro/Qingzhuan/issues)
