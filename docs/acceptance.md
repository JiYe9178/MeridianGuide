# 玉佩老爷爷验收

## 自动测试与隔离客户端

生产构建和测试用 Java 25：

```powershell
.\gradlew.bat test build smokeJar
.\tools\Run-Smoke.ps1 -RunName integrated-new
.\tools\Run-Smoke.ps1 -RunName integrated-minimal -MinimalClient
```

脚本支持 Windows PowerShell 5.1 和 PowerShell 7，从本机 Fabric 26.2 安装只读获取 JAR、资源和启动类路径，创建 `build/smoke/integrated-new`。如需用其他实例，传 `-MinecraftRoot` 和 `-Version`。测试不安装独立的 SilkScrollUI，客户端必须从导书发布包内加载 UI 库。验收驱动是单独的 `-smoke.jar`，只用于隔离实例，**不要安装到正常客户端**。它通过真实世界、进度同步、游戏操作和原生命令设置测试场景，检查：

- 中文本地化、J 开卷、键盘书签、正文滚动和 Esc 合卷；
- 首次同步后，开卷提示等到 HUD 可见且没有加载遮罩才显示，仅显示一次；
- 开新档、先右键读聚气卷再读札记、随后读内观残卷，打开原生窗口；
- 普通失明和反胃不计入伤势，多伤势组合、红心已满时显示同步效果、效果清除后更新；
- 炼药与村钟章节随可选模组出现或隐藏。当前上游组合的 Human 控制入口需要通过人形模组加载炼药，实际精简实例仅卸下 Story；单元测试覆盖炼药也缺席的页面。
- 独立世界重开时恢复已读进度，撤权时旧按钮拒绝跳转，重连不残留旧读数；
- 完整整合包用出身附属调试命令设置「重生者」，由 Human 正常同步基础吐纳，仍未解锁札记。

截图在对应验收目录的 `acceptance/`，日志在 `logs/latest.log`；成功会打印 `MERIDIAN GUIDE SMOKE PASSED`。
当前伤势 smoke 用真实游戏效果做显示层验证，不替代对服务器伤害与治疗结算的独立检验。

UI 库的真实演示可在 SilkScrollUI 运行 `gradlew.bat -p demo runClient -Pcapture`；三种逻辑视口会分别产出原账册和含图片的截图，另有滚动过的 `illustrations-fallback-320x240.png` 展示窄屏缺图图注。

## 专用服务器

脚本启动的是只绑定到 `127.0.0.1:25577` 的测试专服，不安装导书和 SilkScrollUI，也不从已有存档加载。先自行阅读并同意 Minecraft EULA，准备一份已同意的 `eula.txt`；脚本不会代为接受条款。使用两个终端，并设置相同的 Java 25 配置：

```powershell
$env:MERIDIAN_GUIDE_EULA_FILE = '自行同意后的 eula.txt 绝对路径'
.\tools\Run-Smoke.ps1 -Mode server -RunName server-new -ServerJar '原版 26.2 专服 JAR 绝对路径' -ServerModsDir '现有专服的 mods 目录'
```

看到 `Done` 后，再开第二个终端：

```powershell
.\tools\Run-Smoke.ps1 -Mode dedicated -RunName dedicated-new
```

仍需手动验收：不借助命令找到札记、观察真实受伤角色回满红心后的限制，并验证实际专服和不同整合包的配键、服务端玩法差异。
