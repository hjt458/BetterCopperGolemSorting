# Better Copper Golem Sorting · 工作区简介
> 生成: 2026-12-06 14:40 · 覆盖: src/main、build.gradle、mixins.json、README

## 一句话
Minecraft 26.3 / NeoForge 26.3.0.76 的铜傀儡分拣模组：保留原版“从铜箱取货、走到目标、放下”的搬运行为，只替换“放到哪个容器、怎么放”的决策，并额外提供冷却期捡地面掉落物的兜底行为。

## 分支与发布
- 版本主线：`26.3-main`（由旧 `main` 重命名）；**只有 `*-main` 版本主线可以发布**。
- 功能开发：从对应版本主线拉 `<mc_version>-feature-<slug>`，当前 `26.3-feature-state-machine`（3a）；功能不直接提交到 `26.3-main`。
- 新 MC 版本：从上一版本主线拉 `<new_version>-main`，旧版本主线保留，不混版本。
- 旧 `main` 不再接收功能或发布；远端若仍有 `main`，只作历史分支。
- 发布 tag/Release 只打在 `<mc_version>-main` 上。

## 技术栈与运行
- Java 25、NeoForge 26.3.0.76、ModDevGradle 2.0.148；Mixin（`bettercoppergolemsorting.mixins.json`）。
- 构建：`./gradlew build`；客户端：`./gradlew runClient`；服务端：`./gradlew runServer`。
- 模组入口：`dev.bettercoppergolemsorting.BetterCopperGolemSorting`；配置 `SortingConfig`（LOCAL）。
- 没有独立测试源码；验收以 `./gradlew build` + 游戏内/客户端目视为准。

## 目录结构
```text
src/main/java/dev/bettercoppergolemsorting/
├─ BetterCopperGolemSorting.java   入口/事件
├─ SortingConfig.java              NeoForge 配置
├─ command/                        /bettercoppergolemsorting 命令（strategies/courage）
├─ debug/                          DebugProbe 反射调试探针（仅 debug_logging=true 可用）
├─ courage/                        3b 勇气数据/attachment/A/B/C 计算/威胁/环境/服务
├─ event/                          CourageEvents（铜傀儡出生初始化）
├─ mixin/                          服务端 AI/搬运 + 客户端模型补丁
├─ state/                          3a 状态机 + 3b-2 ALERT + 3b-3/4a COMBAT/FLEE（IDLE/SORTING/PICKUP/DELIVERING/ALERT/COMBAT/FLEE_*）
├─ rule/                           数据包规则解析、校验、自动创造栏规则
└─ sort/                           目标搜索、策略解析、放置、回送、地面拾取
src/main/resources/
├─ bettercoppergolemsorting.mixins.json
└─ data/.../rules/creative_tabs.json
src/main/templates/META-INF/neoforge.mods.toml
docs/design/one-hand-tool.md      第2档整体方案（已实现）
docs/design/combat-state.md       3a+ 状态机完整设计（已评审，3a 已实现）
```

## 核心模块
| 路径 | 职责 | 关键入口/符号 |
| --- | --- | --- |
| `courage/CourageData.java` | 持久勇气数据（base/killGrowth/threatSensitivity），codec + 高斯初始 | `CODEC`、`DEFAULT`、`initial`、`withBaseCourage` |
| `courage/CourageService.java` | 勇气唯一入口：读/写/加 base、击杀成长、惰性刷新与结果缓存 | `get`、`set`、`addBaseCourage`、`addKillGrowth`、`refresh`、`result` |
| `courage/CourageModel.java` | 每傀儡运行时勇气输入与缓存结果，不持久化 | `inputs`、`candidate`、`update`、`result` |
| `courage/CourageRefreshReason.java` | 勇气刷新触发原因枚举 | `ALERT`、`FLEE_INTERVAL`、`HALF_HEALTH`、`PRIMARY_FINISHABLE`、`PRIMARY_LOST`、`DEBUG` |
| `courage/CourageScheduler.java` | 战斗/逃跑刷新时机与半血/可补刀武装状态 | `onCombatStart`、`onFleeStart`、`pollCombat`、`pollFlee` |
| `courage/DefaultCourageCalculator.java` | 3b-2 完整 A/B/C、五阶段 | `calculate` |
| `courage/ThreatScanner.java` | 半径 20 主/次威胁扫描，primary 优先 alertCandidate | `scan` |
| `courage/EnvironmentCourage.java` | 维度/群系/天气/时间/16 格友军环境值 | `compute` |
| `courage/CourageCollector.java` | 采集 data/health/damage/threat/environment | `collect` |
| `courage/CourageAttachment.java` | NeoForge attachment 注册 | `ATTACHMENTS`、`COURAGE` |
| `event/CourageEvents.java` | 服务端实体加入初始化、离开清理、击杀成长 | `onEntityJoin`、`onEntityLeave`、`onLivingDeath` |
| `command/SortingCommand.java` | strategies/courage/state/force 命令 | `courageCommand`、`stateCommand`、`forceState`、`show/set/addCourage` |
| `debug/DebugProbe.java` | 按名读/写字段、按名调方法（沿父类链查找+缓存）；仅 `debug_logging=true` 可用，关闭时直接抛 `IllegalStateException` | `field`、`fieldOf`、`setField`、`invoke`、`invokeStatic`、`resolveField`、`resolveMethod` |
| `event/ToolUseEvents.java` | 副手工具右键触发；战斗锁定期间拦截空手右键 | `onInteract` |
| `mixin/TransportItemsMixin.java` | 替换目标选择、容器合法性、放下判定、放置实现 | `getTransportTarget`、`isWantedBlock`、`matchesLeavingItemsRequirement`、`putDownItem` |
| `mixin/CopperGolemModelMixin.java` | 客户端：副手工具单手托举、COMBAT 主手单臂姿势与正弦挥动 | `setupAnim`、`poseHeldItemArmsIfStill`、`poseCombatArms` |
| `mixin/CopperGolemRendererMixin.java` / `CopperGolemRenderStateMixin.java` | 每帧把工具使用进度、客户端战斗状态写入渲染状态 | `extractRenderState` |
| `client/CombatStateClient.java` / `network/CombatStatePayload.java` | 跟踪玩家之间同步高层 GolemState 的 payload 与客户端缓存 | `CombatStatePayload`、`stateFor` |
| `mixin/ItemInHandLayerMixin.java` | 副手工具朝向微调 | `TOOL_ROT_X/Y/Z` |
| `mixin/CopperGolemAiMixin.java` | 把 IDLE 的 transport/pickup 换成状态机行为 | `getActivities` |
| `state/GolemStateBehavior.java` | 3a/3b-2/3b-3/3b-4a 状态机唯一 Brain 行为；手动 tick transport/pickup；外层 ALERT 扫描；维护 active 表与 combat lock | `GolemStateMachine`、`tryStartSorting`、`tryStartPickup`、`AlertWatcher`、`isCombatLocked` |
| `state/combat/CombatState.java` | 3b-4a 战斗阶段机：找武器→开箱取武器→靠近/攻击→无目标归还；无武器空手 | `onEnter`、`tick` |
| `state/combat/WeaponItems.java` / `WeaponSource.java` | 武器判定、主手武器/工具识别、武器来源内存记录 | `WeaponItems`、`WeaponSource` |
| `state/flee/FleeStartState.java` | 进入逃跑扣 0.04 勇气、丢主副手、清武器来源；≤25% 血进装死，否则撤退 | `onEnter` |
| `state/flee/FleeRetreatState.java` | 8 方向 12–16 格远离，最多 3 次、总上限 400t，失败转装死/退出 | `onEnter`、`tick` |
| `state/flee/FleePlayDeadState.java` | 静止 100t，挨打切撤退，威胁消失退出，不调用 `turnToStatue` | `onEnter`、`tick` |
| `state/flee/ExitFleeState.java` | `FLEE_MIN_TICKS` 内不重进战斗；有威胁回 `ALERT`，否则清锁回 `IDLE` | `onEnter` |
| `mixin/CopperGolemStatueBlockEntityMixin.java` | 雕像 `createStatue` 保存 `CourageData` 到 `CUSTOM_DATA.courage`，`removeStatue` 恢复 | `createStatue`、`removeStatue` |
| `mixin/CopperGolemAttributesMixin.java` | 给铜傀儡补 `ATTACK_DAMAGE=1.0`，避免 `doHurtTarget` 崩溃 | `createAttributes` |
| `state/alert/AlertWatcher.java` | 32 格/200t 外层、20 格/20t 内层，只认可达 Enemy | `tickOuter`、`findInner` |
| `state/alert/AlertPathProbe.java` | 直接 PathFinder 探测，不写敌人导航 | `canReach` |
| `state/alert/AlertState.java` | ALERT 停工作、每 20t 复查、回 returnState | `onEnter`、`tick` |
| `state/GolemStateMachine.java` | 每傀儡状态切换、携带计时与超时 | `transitionTo`、`ticksInState`、`carryingTicks` |
| `state/normal/DeliveringState.java` | 手里有物品时找容器；600 tick 无目标丢下物品 | `MAX_CARRY_TICKS`、`dropCarried` |
| `state/normal/IdleState.java` / `SortingState.java` / `PickupState.java` | IDLE/SORTING/PICKUP 的进入与收尾 | `tryStartSorting`、`tryStartPickup` |
| `mixin/TransportItemsBetweenContainersAccessor.java` | 读取 transport 当前目标以标记不可达 | `golemsortingplus$currentTarget` |
| `sort/TargetFinder.java` | 按策略/未分类/回送找目标容器；3b-4a 找武器箱 | `find`、`findReturnChest`、`findWeaponSource` |
| `sort/StrategyResolver.java` | 由箱内内容判定容器策略 | `containerStrategy`、`accepts` |
| `sort/PlacementEngine.java` | merge_first 放置、槽位上限 | `canAccept`、`place`、`placeLoose` |
| `rule/RuleLoader.java` / `RuleParser.java` | 数据包规则加载与校验 | `RuleLoader`、`RuleParser` |
| `sort/PickupGroundItems.java` | 冷却期捡地面掉落物 | `PickupGroundItems` |
| `SortingConfig.java` | 全局开关、未匹配策略、地面拾取参数 | `enabled`、`unmatched`、`pickupGroundItems` |
| `docs/design/one-hand-tool.md` | 第2档“单手使用动画”的方案与最终实现说明：事件+payload 触发、1s 正弦动画、测试、回滚 | 顶部最终实现说明、5.2 触发、5.4 动画 |

## 功能清单
- 3b-1/3b-2：每个铜傀儡持久 `baseCourage`（出生高斯，范围 -1..1），`/bcgs courage [set|add]` 可查/改；A 自身、B 目标为铜傀儡的敌人、C 环境/友军；ALERT 只认能寻路到铜傀儡的 `Enemy`。
- 3b-3：ALERT 后按 `combatCourage` 进 `COMBAT`（近战 `doHurtTarget`、20t 冷却）或 `FLEE_START -> FLEE_RETREAT -> EXIT_FLEE`；不做武器搜索/装备/归还，`FLEE_PLAY_DEAD` 占位。
- 3b-4a：COMBAT 内按阶段找箱子武器、开箱取到主手、靠近攻击、无目标归还原箱；无武器空手战斗；主手非武器 cargo 进入战斗时丢脚下（策略 A，不自动收回）；战斗锁定期间空手右键不丢物品；`IdleState` 不把借来的武器送进 `DELIVERING`。
- 3b-4b：状态机高层状态通过 `CombatStatePayload` 同步给跟踪玩家；客户端 COMBAT 显示主手单臂战斗姿势并用主手 swing 正弦挥动，FLEE_* 复用副手工具姿势；不改 `CopperGolemState`、不挂实体数据。
- 3d：`FLEE_PLAY_DEAD` 100 tick 静止、挨打转撤退；`FLEE_RETREAT` 8 方向 12–16 格、最多 3 次、单轮 400 tick；`EXIT_FLEE` 有威胁回 `ALERT`、无威胁回 `IDLE`。
- 3b-5 初步方案收口：勇气惰性采集/缓存（`CourageModel`/`CourageScheduler`，六个刷新触发），半血/可补刀/主目标丢失触发；击杀成长走 `killGrowth` 倍率；主目标失效后从 secondary 提升最高威胁；`COMBAT_MIN_ENGAGE_TICKS`/`COMBAT_LEAVE`/`COMBAT_REENTER`/`FLEE_MIN_TICKS` 已接入；雕像往返保存完整 `CourageData`；`/bcgs state`/`/bcgs force` 走 `DebugProbe` 反射。
- 按数据包规则把物品分拣到指定容器，避免污染别的策略箱。
- 空箱/混装箱视为未分类，先到先得；`protect_strategy_containers` 可只填已分类箱。
- 自动把模组创造栏变成低优先级规则（`auto_modded_tabs`）。
- 找不到目标时按 `fallback`：`keep` / `drop` / `return_to_source`。
- 搬运冷却期（无目标）才捡地面掉落物，优先级低于分拣。
- 拾取到物品或分拣中途停下时进入 `DELIVERING`；手里有物品不会直接回 `IDLE`，600 tick 仍找不到容器就丢下，并跳过自己丢的物品。
- `/bettercoppergolemsorting` 查询规则/策略。
- 调试期按名字反射读/写铜傀儡等对象的字段、调方法：`DebugProbe`，只有 `debug_logging = true` 才启用。

## 主流程
1. `CopperGolem` 原版 transport 空手从铜箱取货。
2. 手持物品时 `TransportItemsMixin.getTransportTarget` 调 `RuleManager` + `TargetFinder` 选容器。
3. 到达后 `matchesLeavingItemsRequirement` 复核策略，`putDownItem` 用 `PlacementEngine` 放置。
4. 找不到目标写 140 tick 冷却；`PickupGroundItems` 在冷却窗口内捡地面物品。

## 改哪里
| 想改什么 | 先看 | 注意 |
| --- | --- | --- |
| 分拣目标/容器类型 | `TransportItemsMixin`、`TargetFinder` | 别绕过 `StrategyResolver` 的“未分类”语义 |
| 战斗武器/归还/状态机 | `CombatState`、`WeaponItems`、`WeaponSource`、`GolemStateMachine`、`GolemStateBehavior` | 武器是主手临时借用；策略 A 下 cargo 丢弃不回收；`FLEE_START` 也会清 `WeaponSource` |
| 放置规则/槽位 | `PlacementEngine`、`SortingRule` | 保持 `merge_first` 与 `max_per_slot` |
| 规则文件格式 | `RuleParser`、`RuleLoader` | 校验失败只跳过该文件，不影响其它规则 |
| 地面拾取 | `PickupGroundItems`、`CopperGolemAiMixin` | 只在 transport 冷却期工作，别和 transport 抢 |
| 铜傀儡外观/动画 | `mixin/CopperGolemModelMixin`（client） | 只能进 `"client"` mixin 列表；不改 `CopperGolemState`；主手是货物/战斗武器，副手是工具 |
| 配置项 | `SortingConfig` | 用户可调数值不要写死在逻辑里 |
| 调试期读内部字段 | `debug/DebugProbe` | 仅 `debug_logging=true`；字符串按 Mojang 映射名，生产包混淆名不同，别放进正式逻辑 |

## 约定与坑
- 服务端逻辑只在 `mixin`/`sort`/`rule`；客户端模型代码必须放 `"client"` mixin 列表，服务端不能加载客户端类。
- `TransportItemsMixin` 是目标决策的唯一入口；新增目标来源要接在 `TargetFinder`，不要在 behavior 里另写一套。
- 铜傀儡主手是 transport 货物缓冲；副手不参与 transport，适合放纯展示/工具。
- `CopperGolemState` 只有 5 个表现状态，不要扩展它来做新 AI 状态。
- 构建会写 `build/`；源文件 UTF-8 无 BOM。

## 未确认
- 没有自动化测试；客户端动画只能进游戏目视验收。
- 第1档已用副手铁镐做过静态截图验收（`mc_acceptance.png`）；第2档已实机右键验收（1s 正弦，不再鬼畜），实现见 `docs/design/one-hand-tool.md` 顶部说明。
- 3b-1 已实机验证 `/bcgs courage`（base=-0.158/A=0.091）、`set 0.5`、保存退出重进后 `base=0.500/A=0.635/stage=brave` 仍持久。
- 3b-2 已实机验证：夜晚 C=-0.060、`combat=0.695`；僵尸可寻路时 `IDLE -> ALERT`，威胁离开后 `ALERT -> returnState`；无 `Unregistered memory`/Exception。
- 3b-3 已实机验证：铁剑 `ALERT -> COMBAT -> IDLE`（约 88 tick 击杀僵尸）；`ALERT -> FLEE_START -> FLEE_RETREAT -> EXIT_FLEE -> IDLE`（400 tick）；补 `ATTACK_DAMAGE` 属性与 `checkMemory` 后无 `Unregistered memory`/属性崩溃。
- 3b-4a 已实机验证：铁剑箱 + 僵尸 `SORTING -> ALERT -> COMBAT -> IDLE`，无异常；cargo 策略 A 与战斗期空手右键拦截尚未单独验收，武器归还失败/保留日志未触发。
- 3b-4b 已实机验证：`SORTING -> ALERT -> COMBAT`，payload 客户端无异常；主手战斗姿势可见；装死/命中特效未做。
- 3d 已实机验证：`FLEE_PLAY_DEAD -> FLEE_RETREAT`（100+60 tick），威胁消失后 `EXIT_FLEE -> IDLE`；`AlertState` 返回状态修正为只允许正常状态，避免 `ALERT ↔ EXIT_FLEE` 循环。无异常；低血量/威胁触发的最后一轮场景未单独复测。
- 3b-5 已实机验证：`/bcgs state` 输出 `State IDLE prev=SORTING ticks=... phase=- target=- weapon=-`；`/bcgs force SORTING` 成功；`/bcgs courage` 正常输出五段勇气；低血量/战斗/逃跑与缓存刷新仍需补一轮集成验收；雕像往返与击杀成长尚未单独在游戏内验收。
- 3c 表现已接入：攻击冷却 20 tick、主手 swing、5 tick 命中帧延迟、`ParticleTypes.CRIT` 命中粒子、`doHurtTarget` 工具伤害/音效；粒子与命中帧待目视验收。

## 指纹
`4973829`（功能分支 `26.3-feature-state-machine`；3a-3d + 3b-5 初步方案收口：状态机 + 勇气/威胁/ALERT + 战斗/逃跑 + 武器搜索/归还 + 客户端战斗姿势 + 装死/撤退 + 勇气惰性刷新/击杀成长/主目标提升/雕像往返/调试反射；分支起点 `45498e8`，主线 `26.3-main@ab14777`）
