# Pattern Hatch — Nomi-CEu Edition

> 本仓库是 [mmmmomo123/PatternHatch](https://github.com/mmmmomo123/PatternHatch) 的**官方 GTCEu 2.8.x 移植版**。
> 上游面向 Technological Journey 的 **GTCEu fork**；本仓库面向 **Nomifactory CEu 1.7.7（官方 GTCEu 2.8.10-beta）**。
> 两边 API 差异是**双向**的（例如 `ICubeRenderer` 分别在 `gregtech.api.render` 与 `gregtech.client.renderer`），
> 一份源码无法同时编译，因此拆为独立仓库维护，业务逻辑完全共享。

“样板仓”：把样板直接塞进仓室，仓室直连 ME 网络，每个样板槽独立隔离缓存（物品 + 流体），
多方块机器自动按样板执行配方，不再需要每台机器额外挂一个 ME 接口。

> 当前版本：**v0.1.50**（2026-12-12）

## 功能

- **36 个样板槽**（4×9），只允许放入 AE2 已编码样板；每槽独立隔离缓存（物品 + 流体，每槽 9 罐），按样板优先级逐个执行、互不串料
- **9 个催化剂槽 + 电路槽**（`notConsumed` 只匹配不消耗；编程电路支持 NBT 配置）
- **ME 直连**：样板即插即用、样板终端可见；放新样板即时刷新，无需重连网络
- **物品 / 流体 / 复合样板全支持**：含 ae2fc 扩展样板（Cnt 长整型数量）
- **缓存查看**：GUI 右侧整列显示各槽缓存明细（自动换行 + 滚动条），一键弹回 AE
- **NAE2 兼容**：多功能样板工具右键样板仓可打开工具界面；**Shift+右键**一键把工具里所有样板导入仓室（可选依赖）
- **并行安全**：摊平缓存视图按快照记账，大批量并行不漏扣、不增产；活动槽保持锁防缓存空档期吃普通总线
- **方块材质**：GTNH 风格深色机壳（自制贴图，含工作状态贴图）

## 机器支持

- **GTCEu 系多方块**（`RecipeMapMultiblockController`）：完整支持（本仓库的主要目标）
- 单方块机器：不支持（与 GTNH 一致，样板仓只服务多方块）

## 与上游（TJ 版）的差异

本版针对官方 GTCEu 重写了以下部分，功能对齐、实现不同：

| 项 | 上游（TJ fork） | 本仓库（官方 2.8.10） |
|---|---|---|
| 能力系统 | 自定义 `IMultiAbilityProvider`，一个部件声明 3 种能力 | 部件只声明 `IMPORT_ITEMS`，`PatternMachineLogic` 遍历 `getMultiblockParts()` 按类型收集 |
| 渲染器 | `gregtech.api.render.*` | `gregtech.client.renderer.texture.cube.*` |
| 配方查找 | `RecipeMap.searchRecipe(...)` | `RecipeMap.findRecipe(voltage, inv, tank)` |
| 配方缓存清理 | `workable.previousRecipe.clear()` | `PatternHatchReflect.clearPreviousRecipe()`（反射，兼容两种 `previousRecipe` 形态） |
| 机器注册 | `GregTechAPI.registerMetaTileEntity(int, mte)` | `GregTechAPI.MTE_REGISTRY.register(id, rl, mte)` |
| 电路槽 0 | `GhostCircuitWidget`（虚拟电路） | `GhostCircuitSlotWidget` + `GhostCircuitItemStackHandler`（同为虚拟电路，点击/滚轮调配置） |
| TJ 平行机 | 支持 28 台 | 不适用 |

## 稳定性 / 防护

- 并行大批量不增产：FlattenedCacheView 切片按构造快照记账，模拟抽取与真实抽取一致
- 配方缓存自动清理：活动槽切换 / 模式切换 / 槽内材料种类变化时强制重搜，避免跑旧配方
- 空闲自动弹回：缓存残余超过 5 秒自动退回 AE（也可 GUI 手动弹回）

## 配置（config/patternhatch.cfg）

- `recipe.*`：组装机配方（材料、数量、时长、EU/t；各材料可用 `xxxItem` 覆盖，格式 `modid:item:meta@count`）
- `cache.busyThreshold` / `cache.cacheCapItems`：缓存上限（默认最大，可调小限流）
- `debug.enabled`：调试日志开关（默认 false；排查问题时开 true）

注意：组装机配方最多 9 个输入，材料总数量 ≤9。

## 依赖

- Minecraft 1.12.2 + Forge 14.23.5.2860
- **官方 GTCEu 2.8.10-beta**（Nomifactory CEu 1.7.7 内置版本）
- AE2（AE2UEL v0.56.x）
- ae2fc（流体样板解码与流体包投递；Nomifactory CEu 用 AE2FluidCraft-Rework-Unofficial **2.7.9**）
- NAE2（可选：多功能样板工具兼容）
- MixinBooter 10.x

## 构建

环境：JDK 8 + Gradle 5.6.4 + ForgeGradle 3.0.197。

```bash
gradle build --offline --no-daemon
```

产物：`build/libs/patternhatch-0.1.48.jar`

`build.gradle` 里的 `modsDir` 默认指向本机 Nomifactory CEu 实例的 `mods` 目录，
换机器时用参数覆盖：

```bash
gradle build --offline -PmodsDir="D:/你的路径/nomi-ceu-1.7.7-client/minecraft/mods"
```

离线构建注意：
- FG3 会在配置期检查 `build/downloadMCMeta/version.json` 与 `manifest.json`，离线环境需从 Gradle 缓存 `forge_gradle/minecraft_repo/versions/` 复制；
- `gradle.properties` 已加 `-Dnet.minecraftforge.gradle.test_certs=false` 跳过证书校验。

## 已知边界

- GUI 背景使用 `GuiTextures.BACKGROUND`，280×236 尺寸下会被拉伸
- 方块被破坏时样板、催化剂、电路与缓存物品全部掉落
- 无活动样板槽时机器回退普通输入，手动合成照常

## 项目文档

- `CHANGELOG.md`（完整更新日志）
- 上游设计文档见 [mmmmomo123/PatternHatch](https://github.com/mmmmomo123/PatternHatch) 的 `docs/` 目录

## 致谢与许可

- 上游项目：[mmmmomo123/PatternHatch](https://github.com/mmmmomo123/PatternHatch)（原作者 TJ player + Codex）
- 方块贴图参考 GTNH（GT5-Unofficial，LGPL-3.0）：https://github.com/GTNewHorizons/GT5-Unofficial
- 使用 AE2（LGPL-3.0）与 ae2fc 的公开 API
- 本 mod 以 **LGPL-3.0** 开源：https://www.gnu.org/licenses/lgpl-3.0.html
