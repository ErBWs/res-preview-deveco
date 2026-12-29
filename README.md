# HM Resource Preview

[![Build](https://github.com/ErBWs/res-preview-deveco/actions/workflows/build.yml/badge.svg)](https://github.com/ErBWs/res-preview-deveco/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/ErBWs/res-preview-deveco)](https://github.com/ErBWs/res-preview-deveco/releases/latest)

在 DevEco Studio 的行号栏(Gutter)中直接预览 HarmonyOS 资源的插件，支持 ArkTS 与仓颉代码中的 `$r(...)` / `@r(...)` 资源引用。

![](docs/1.png)

## 功能特性

- 支持预览 `sys.symbol.*` 所对应的 HM Symbol。
- 支持预览 `sys.color.*`, `app.color.*`, `[hsp].color.*` 所对应的颜色，包含 `base` 与 `dark`，同时支持后两种颜色资源的内联修改。
- 支持预览 `sys.media.*`, `app.media.*`, `[hsp].media.*` 所对应的媒体文件缩略图，点击缩略图可以跳转至文件所在位置。

## 安装方式

1. 前往 [GitHub Releases](https://github.com/ErBWs/res-preview-deveco/releases/latest) 下载最新的 `.zip` 安装包。
2. 在 DevEco Studio 中 [安装插件](https://www.jetbrains.com/zh-cn/help/idea/managing-plugins.html#install_plugin_from_disk)。

## 本地开发与构建

```bash
# 打包插件（产物输出到 build/distributions/）
./gradlew buildPlugin

# 使用本机 DevEco Studio 启动调试沙盒
./gradlew runIde -PdevecoPath=/path/to/your/deveco
```

也可以将 `devecoPath` 写入本机 `~/.gradle/gradle.properties`，之后直接运行 `./gradlew runIde` 即可。
