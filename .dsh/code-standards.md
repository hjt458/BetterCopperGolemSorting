# Better Copper Golem Sorting · 代码规范
> 生成: 2026-12-06 14:41 · 依据: 现有代码/README；改动后同步刷新

## 分层
| 层 | 位置 | 规则 |
| --- | --- | --- |
| 入口/配置 | `BetterCopperGolemSorting`、`SortingConfig` | 只做注册、事件、配置绑定；不写业务分支 |
| 规则 | `rule/` | 数据包解析/校验；纯数据，不碰世界状态 |
| 勇气数据/计算 | `courage/` | `CourageData`/attachment 持久化；`CourageCalculator` 纯计算，不扫描世界；`CourageService` 唯一读写入口 |
| 决策/放置 | `sort/`、`mixin/TransportItemsMixin` | 目标选择与放置只在这里；别在 behavior 里复制 |
| 表现 | `mixin/CopperGolemModelMixin`（client） | 只读 render state；不改服务端数据 |
| 行为壳 | `mixin/CopperGolemAiMixin`、`PickupGroundItems` | 只挂 Brain behavior；一个 tick 源 |

## 硬规则
1. 客户端类只能进 `bettercoppergolemsorting.mixins.json` 的 `"client"` 列表；服务端代码不得 import 客户端类。
2. 目标容器决策的唯一入口是 `TransportItemsMixin.getTransportTarget` + `TargetFinder`；新增容器来源接在 `TargetFinder`。
3. 不新增第三方依赖；只用 Minecraft/NeoForge/Java 标准库。
4. 用户可调参数进 `SortingConfig`，逻辑里不写死开关/数值；内部动画常量可写死并注释来源。
5. 不另起 tick 循环；新行为挂在 Brain 的 ActivityData 里，和 transport 共享 tick。
6. `CopperGolemState` 是 5 值表现枚举，不扩展；新表现用独立同步字段/客户端 mixin。
7. 铜傀儡主手 = transport 货物缓冲；副手 = 非货物（工具/展示）。改主手逻辑必须同时处理 transport。
8. 不整体 `@Overwrite` 原版方法；优先 `@Inject`/`@ModifyVariable`/小范围 `@Redirect`，保留其他 mod 的兼容。
9. 分支：新功能必须从 `<mc_version>-main` 拉 `<mc_version>-feature-<slug>`；`*-main` 只接受合并/发布提交，发布 tag 只打在 `*-main` 上；旧 `main` 不再用于开发或发布。

## 改动协议
1. 先确认当前分支：功能改动必须在 `<mc_version>-feature-*`；`*-main` 只做合并/发布。
2. 先读 `workspace-brief.md` 和本文件，确认改哪层、是否会动 transport/规则语义。
3. 新文件/新包同步更新 brief 的目录树、模块表、改哪里、指纹。
4. 每次改完跑 `./gradlew build`；涉及渲染/动画再进 `runClient` 目视。
5. 用户可见变化写 `CHANGELOG.md`；配置/规则格式变化写 README。
6. 不提交 `build/`、`run/`、`.gradle/`；源文件 UTF-8 无 BOM。

## 变更索引
| 日期 | 文件 | 摘要 |
| --- | --- | --- |
| 2026-12-06 | `mixin/CopperGolemModelMixin.java`、`bettercoppergolemsorting.mixins.json` | 第1档：副手工具单手托举姿态（纯客户端，分支 `26.3-feature-one-hand-tool`） |
| 2026-12-06 | `docs/design/one-hand-tool.md`、`event/ToolUseEvents.java`、`network/ToolUsePayload.java`、`client/ToolUseClient.java`、`mixin/CopperGolemRendererMixin.java`、`mixin/CopperGolemRenderStateMixin.java` | 第2档：事件+payload 触发，客户端 1s 正弦单手使用动画；已实机验收 |
| 2026-12-06 | `state/`、`mixin/CopperGolemAiMixin.java`、`mixin/TransportItemsBetweenContainersAccessor.java`、`sort/PickupGroundItems.java`、`docs/design/combat-state.md` | 3a：状态机骨架，SORTING/PICKUP/DELIVERING 接管 IDLE 的搬运/拾取；600t 无容器丢物品；分支 `26.3-feature-state-machine` |
| 2026-12-06 | `courage/`、`event/CourageEvents.java`、`command/SortingCommand.java`、`BetterCopperGolemSorting.java` | 3b-1：勇气数据/attachment/自身 A 计算/调试命令；B/C 待接 |
| 2026-12-06 | `courage/ThreatScanner.java`、`courage/EnvironmentCourage.java`、`courage/CourageCollector.java`、`state/alert/`、`GolemStateBehavior.java`、`combat-state.md` | 3b-2：B 威胁/目标过滤、C 环境/友军、A/B/C 聚合、ALERT 外层/内层扫描；不接战斗 |
| 2026-12-06 | `state/combat/`、`state/flee/`、`mixin/CopperGolemAttributesMixin.java`、`courage/ThreatScanner.java`、`GolemStateMachine.java`、`AlertState.java`、`combat-state.md` | 3b-3：最小 COMBAT/FLEE，补 ATTACK_DAMAGE 属性与 ATTACK_TARGET 注册检查；进入战斗力量 II 20s、进入逃跑迅捷 II 10s |
| 2026-12-06 | `sort/TargetFinder.java` | 修复“无可用容器”调试日志每 tick 刷屏，改为每傀儡每 200 tick 最多一条 |
| 2026-12-17 | `debug/DebugProbe.java` | 新增反射调试探针：按名读写字段/调方法，沿父类链查找并缓存，仅 `debug_logging=true` 时可用（方案 B） |
| 2026-12-17 | `courage/CourageModel.java`、`CourageRefreshReason.java`、`CourageScheduler.java`、`CourageService.java`、`event/CourageEvents.java`、`command/SortingCommand.java`、`state/combat/CombatState.java`、`state/flee/*`、`mixin/CopperGolemStatueBlockEntityMixin.java` | 初步方案收口：勇气惰性刷新/缓存、击杀成长、主目标提升、阈值与 FLEE_MIN_TICKS、雕像 CourageData 往返、`/bcgs state/force` 调试命令 |
