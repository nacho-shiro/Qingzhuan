# 提交问题与贡献代码

报告问题时请注明：

- 应用版本，以及正式版、开发版或预览版。
- 手机型号、Android 版本、WebView 版本，复现时使用的本地工具或演示页面。
- 文件类型、大致大小、处理参数、操作顺序、预期结果与实际情况。
- 失败发生在选择、处理、保存还是再次打开阶段。优先使用不含个人信息的自制小样本。

请勿公开个人文档、访问令牌、真实文件路径、签名材料、设备序列号或完整设备日志。

## 验证改动

修改原生处理逻辑请补充 `tests/Smoke.java`。音视频改动请同时更新 `tests/MediaSmoke.java` 和 `tests/verify_media.py`，让新增输出接受独立解码测试。修改交互请更新 `tests/ui.py`。运行 `./build.ps1 -Unsigned`，再执行 `python tests/package.py --apk build/unsigned.apk` 与 `python tests/ui.py --apk build/unsigned.apk`。界面测试依赖 Playwright 和 Chromium。

在获准的测试机上，使用 `./tests/device.ps1 -Serial <设备序列号>` 运行隔离测试。测试使用独立包名 `app.qingzhuan.qa`，启动样本转换后移除测试包。请勿在测试包内存储个人数据。正式版不包含自动测试入口。

不要提交密钥、证书、个人文档、设备标识或构建目录。
