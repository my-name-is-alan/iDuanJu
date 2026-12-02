# 911爆料 idj1 插件

目标站点：<https://bet.fvbxhiqw.cc/>

首页和「今日大瓜」由插件声明为两个顶层标签：

- `home`：站点首页
- `jrgb`：`/category/jrgb/`

详情解析顺序直接来自 `.post-content`：

1. 文本与标题
2. AES-128-CBC 加密图片
3. 一个或多个 `.dplayer[data-config]` 视频卡片

视频卡片只显示封面和播放按钮；点击后由 App 交给统一播放模块，不在详情页自动播放。

## 本地打包

`.idjplugin` 是未压缩的 JSON 文件：

```json
{"manifest": {...}, "files": {"main.js": "..."}}
```

发布包位于 `my-name-is-alan/idj-plugins` 仓库的 `packages/911bl.idjplugin`。
