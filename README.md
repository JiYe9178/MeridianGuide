# 玉佩老爷爷

Minecraft 26.2 的纯客户端「玉佩里的老爷爷」新人传音指引模组（模组 ID 仍为 `meridian_guide`）。进世界按 **J**（可在「控制 → 玉佩传音」改键），唤醒玉佩中的残魂前辈，查看今日指点、吐纳开脉、伤势诊脉、体魄真元与江湖问道，也可「轻叩玉佩」聆听前辈自述。开卷提示每次启动最多出现一次，不会自动弹书，也不会向背包塞入额外物品。

> 当前 `main` 分支为跨平台纯 Java 稳定版（`0.1.3`）；Windows x64 Rust + JNI 实验版（`0.2.0-rust.2`）见 [`rust-experiment`](https://github.com/JiYe9178/MeridianGuide/tree/rust-experiment) 分支。

把 `meridian-guide-0.1.3.jar` 放到客户端 `mods`，替换旧版模组即可。已内置 SilkScrollUI 0.2.0，不用另装 UI 库。仍需要 Java 25、Fabric Loader 0.20.1 或更高、Fabric API、经脉进度客户端、经脉 UI 和 Inventory UI。保留现有经脉模组，专用服务器不用安装本模组。本模组纯客户端运行，不新增游戏内道具、不发网络包、不存玩家进度，也不会替玩家修炼、治疗或完成剧情。

按服务器已同步的权限推荐下一步。其中内观以原生入口为准，开脉要求以原生开脉卡为准。医疗页只显示八种明确的同步伤势效果；没有效果不代表没有内部伤势。炼药和村钟章节按客户端可选附属显示，多人服仍以服务端实际玩法为准。

## 构建

先在 SilkScrollUI 工程发布 `0.2.0` 到其 `build/local-maven`。使用 Java 25，然后在导书目录运行：

```powershell
.\gradlew.bat test build
```

默认从相邻的 SilkScrollUI 本地 Maven 仓库解析 UI 库，且从现有「经脉」实例只读取得 Inventory UI 和进度客户端编译依赖。可用 `-PsilkScrollRepo=...` 和 `-PmeridianModsDir=...` 覆盖路径。输出在 `build/libs`，仅将 SilkScrollUI 作为 Fabric 嵌套模组打入导书 JAR。隔离客户端验证见 [验收](docs/acceptance.md)，缺图清单见 [图稿](docs/art-backlog.md)。
