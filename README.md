# 经脉导书

Minecraft 26.2 的客户端玩家指南。进世界按 **J**（可在「控制 → 经脉导书」改键），翻阅今日指引、修炼入门、医疗与伤势、身体与真元、行走江湖。开卷提示每次启动最多出现一次，不会自动弹书。

> 当前 `main` 分支为跨平台纯 Java 稳定版（`0.1.2`）；Windows x64 Rust + JNI 实验版（`0.2.0-rust.1`）见 [`rust-experiment`](https://github.com/JiYe9178/MeridianGuide/tree/rust-experiment) 分支。

把 `meridian-guide-0.1.2.jar` 放到客户端 `mods`，替换旧版导书。导书已内置 SilkScrollUI 0.2.0，不用另装 UI 库。仍需要 Java 25、Fabric Loader 0.20.1 或更高、Fabric API、经脉进度客户端、经脉 UI 和 Inventory UI。保留现有经脉模组，专用服务器不用安装导书。导书不发网络包、不存玩家进度，也不会修炼、治疗或完成剧情。

按服务器已同步的权限推荐下一步。其中内观以原生入口为准，开脉要求以原生开脉卡为准。医疗页只显示八种明确的同步伤势效果；没有效果不代表没有内部伤势。炼药和村钟章节按客户端可选附属显示，多人服仍以服务端实际玩法为准。

## 构建

先在 SilkScrollUI 工程发布 `0.2.0` 到其 `build/local-maven`。使用 Java 25，然后在导书目录运行：

```powershell
.\gradlew.bat test build
```

默认从相邻的 SilkScrollUI 本地 Maven 仓库解析 UI 库，且从现有「经脉」实例只读取得 Inventory UI 和进度客户端编译依赖。可用 `-PsilkScrollRepo=...` 和 `-PmeridianModsDir=...` 覆盖路径。输出在 `build/libs`，仅将 SilkScrollUI 作为 Fabric 嵌套模组打入导书 JAR。隔离客户端验证见 [验收](docs/acceptance.md)，缺图清单见 [图稿](docs/art-backlog.md)。
