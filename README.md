# 玉佩老爷爷 · Rust 实验版

Minecraft 26.2 的纯客户端「玉佩里的老爷爷」新人传音指引模组（模组 ID 仍为 `meridian_guide`）。进世界按 **J**（可在「控制 → 玉佩传音」改键），唤醒玉佩中的残魂前辈，查看今日指点、吐纳开脉、伤势诊脉、体魄真元与江湖问道，也可「轻叩玉佩」聆听前辈自述。开卷提示每次启动最多出现一次，不会自动弹书，也不会向背包塞入额外物品。

实验版只支持 Windows x64。把一个 `meridian-guide-0.2.0-rust.2*.jar` 放到客户端 `mods`，**不要安装 `-smoke.jar`**。Rust DLL 和 SilkScrollUI 0.2.0 均已内置，玩家不用装 Rust、单独的 DLL 或 UI 库。仍需要 Java 25、Fabric Loader 0.20.1 或更高、Fabric API、经脉进度客户端、经脉 UI 和 Inventory UI。

与 Java 版 `0.1.3` 使用同一个模组 ID，二选一；要回退，只需把实验版 JAR 换回 `0.1.3`。专用服务器不用安装，模组不新增游戏内道具、不发网络包、不存玩家进度，也不更改玩法规则。JVM 会将 DLL 解包到游戏目录的 `.fabric/meridian-guide/`，不写入世界存档。在 Java 25 的默认设置下不需要改 JVM 参数；Java 可能记录 native access 警告。如果启动器显式禁用原生访问，需允许 `--enable-native-access=ALL-UNNAMED` 或改用 Java 版。

按服务器已同步的权限推荐下一步。其中内观以原生入口为准，开脉要求以原生开脉卡为准。医疗页只显示八种明确的同步伤势效果；没有效果不代表没有内部伤势。炼药和村钟章节按客户端可选附属显示，多人服仍以服务端实际玩法为准。

## 构建

先在 SilkScrollUI 工程发布 `0.2.0` 到其 `build/local-maven`。安装 Java 25、Rust 1.91 或更高及 `x86_64-pc-windows-msvc` 标准库，并在有 MSVC C++ 工具和 Windows SDK 的环境中运行：

```powershell
cargo test --locked --manifest-path native/Cargo.toml --target-dir build/rust
.\gradlew.bat test build
```

Gradle 调用 Cargo 构建并打包 Rust DLL，同时把 SilkScrollUI 作为 Fabric 嵌套模组打入 JAR。Rust 依赖许可和版权声明随外层 JAR 打包，见 `META-INF/licenses/meridian-guide-rust/`。默认从相邻的 SilkScrollUI 本地 Maven 仓库解析 UI 库，从现有「经脉」实例只读取得 Java 编译依赖。可用 `-PsilkScrollRepo=...`、`-PmeridianModsDir=...` 和 `-PguideCargo=...` 覆盖路径。

MSVC 构建固定使用静态 CRT 选项，不采纳外部的 `RUSTFLAGS` 或 `CARGO_ENCODED_RUSTFLAGS`。打包前会扫描实际 DLL 的 PE 导入表，拒绝动态 CRT 或未允许的 DLL。`-PguideRustTarget=x86_64-pc-windows-gnu` 可构建仅供本地验证的 `-gnu-preview.jar`；它允许引用 Windows 自带的 `msvcrt.dll`，不会覆盖默认 MSVC 发布包，也不能代替 MSVC 实机验证。

Rust 根据只读快照决定推荐、伤势、页面内容与按钮；Java 注册按键、读取 Minecraft 状态、构造 `PageSpec`，并在点击时复核原生窗口权限。JNI 仅在书签或采样输入变化时收发 JSON，不参与逐帧渲染。隔离客户端验证见 [验收](docs/acceptance.md)。
