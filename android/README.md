# 复变研习室 Android

离线 WebView 应用，最低安装版本 Android 6.0，包名 cn.lagom.fubian。
内置项目网页，草稿和复习清单保存在应用内；外部参考链接交给浏览器。
App 打开时使用 HTTPS 从 GitHub Pages 检查复习内容。校验通过后，App 保存新内容供离线使用。用户可以立即刷新，也可以下次启动再查看。构建时内置的版本在首次离线使用时可用。
修改仓库的 `index.html` 并部署到 GitHub Pages 后，App 即可获取更新。更改 Android 功能时需重新构建并发布 APK。
应用进度与网页浏览器进度独立，卸载应用会清除应用进度。

## 构建

需要 Python 3、JDK 17、Android SDK Platform 35、Build Tools 35.0.0。
设置环境变量 FUBIAN_ANDROID_TOOLS 为工具根目录，该目录下应有 jdk、platform、build-tools 三个子目录（可再嵌套实际版本目录），分别含 javac.exe、android.jar、aapt2.exe。
运行 `python build.py`，安装包生成于 `dist/`。包版本取自 AndroidManifest.xml。
首次构建自动创建 signing/release.jks 和 signing/password.txt；请私下备份，未来覆盖升级必须使用相同签名。不要提交 signing 目录。

## 已完成的检查

Java 编译、网页 JavaScript 语法检查、APK 签名验证、资源表未压缩和四字节对齐检查、ZIP 对齐验证、清单启动项及最低版本检查、内置网页逐字节一致性检查。
尚未在安卓真机或模拟器安装验证。
