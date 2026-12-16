# Changelog

## Unreleased

### Added
- 3a 状态机骨架：新增 `state/` 包与 `GolemStateBehavior`，把 transport 与地面拾取从 IDLE 行为列表移入手动状态机；`IDLE`/`SORTING`/`PICKUP`/`DELIVERING`/`ALERT` 可用，`COMBAT`/`FLEE_*` 仅占位。`SORTING`/`PICKUP` 分别 600/200 tick 超时，失败/超时设 140 tick transport 冷却；手里有物品时进入 `DELIVERING`，600 tick 仍找不到容器则丢下物品回 `IDLE`，并给丢出的物品设置 thrower，避免自己立刻捡回。3a 不做战斗、勇气与客户端状态同步。
- 3b-1 勇气基础：新增 `courage/` 包（`CourageData`/`CourageStage`/`CourageTuning`/`CourageResult`/`CourageCalculator`/`DefaultCourageCalculator`/`CourageAttachment`/`CourageService`）与 `event/CourageEvents`。每个铜傀儡用 NeoForge attachment 保存 `baseCourage/killGrowth/threatSensitivity`，出生按 `N(0,0.2²)` clamp 到 `[-0.5,0.5]`；`A` 只算自身血量/空手伤害，`B`/`C` 暂为 0。新增 `/bcgs courage`、`/bcgs courage set <v>`、`/bcgs courage add <v>` 调试命令（最近 16 格铜傀儡；输出 base/A/B/C/combat/stage/hp/dmg）。铜傀儡没有 `ATTACK_DAMAGE` 属性时按 1.0 处理。
- 3b-2 威胁/环境与 ALERT：新增 `ThreatScanner`/`ThreatSnapshot`/`EnemyThreat`/`EnvironmentCourage`/`CourageCollector`/`CourageInputs`/`AlertPathProbe`/`AlertWatcher`。`B` 只统计目标为铜傀儡的敌人，主目标优先 `alertCandidate`；`C` 计维度/群系、天气、时间、16 格内友军；`ALERT` 由 32 格/200 tick 外层与 20 格/20 tick 内层扫描触发，只认能寻路到铜傀儡的 `Enemy`，威胁消失回 `returnState`。3b-2 不接战斗/逃跑，`COMBAT`/`FLEE_*` 仍是占位。
- 3b-3 最小战斗/逃跑：`AlertState` 按 `combatCourage` 分支 `COMBAT`/`FLEE_START`；`CombatState` 锁定目标、近战 `doHurtTarget` 并按 20 tick 冷却挥手，进入时给力量 II 20 秒；`FleeStartState` 给迅捷 II 10 秒并扣勇气，`FleeRetreatState` 远离 400 tick→`EXIT_FLEE`。补 `CopperGolemAttributesMixin` 给铜傀儡 `ATTACK_DAMAGE=1.0`，否则 `Mob.doHurtTarget` 会因原版没有该属性崩溃；`ThreatScanner` 取 `ATTACK_TARGET` 前先 `checkMemory`，避免无该 memory 的敌人触发 `Unregistered memory fetched`。3b-3 不含武器搜索/装备/归还、装死与客户端战斗动画。
- 3b-4a 武器搜索/战斗/归还：新增 `WeaponItems`、`WeaponSource`、`TargetFinder.findWeaponSource`（32×8 内所有箱子，铜箱优先）；`CombatState` 改为“找武器→开箱取武器→靠近/攻击→无目标归还”的阶段机，20 tick 攻击一次，无武器空手战斗；主手非武器 cargo 按策略 A 进入战斗时丢脚下、不自动收回；归还优先原槽、其次空槽，失败保留主手并写 debug 日志；`IdleState` 不把借来的武器送进 `DELIVERING`，`FLEE_START` 清武器来源，`ToolUseEvents` 在战斗锁定期间拦截空手右键。实测铁剑箱+僵尸 `SORTING -> ALERT -> COMBAT -> IDLE`；客户端战斗动画/装死仍待后续。
- 3b-4b 客户端战斗姿势/同步：新增 `CombatStatePayload`/`CombatStateClient`，状态机在 start/transition/stop 时向跟踪玩家发送高层状态；`CopperGolemModelMixin` 在 `COMBAT` 用主手单臂战斗姿势和 `swingAnimation` 正弦挥动，`FLEE_*` 复用副手工具抬起姿势，`IDLE` 保留副手工具托举。放弃实体数据 mixin 方案（启动期 `ExceptionInInitializerError`），改用 payload 同步；不新增 `COMBAT_ARMED`。实测服务端 `SORTING -> ALERT -> COMBAT`，客户端无异常。
- 3d 逃跑/装死：`FLEE_START` 按血量≤25% 选择 `FLEE_PLAY_DEAD` 或 `FLEE_RETREAT`；装死 100 tick、不无敌、挨打立即转撤退、不调用 `turnToStatue`；`FLEE_RETREAT` 8 方向 12–16 格候选点、最多 3 次重选、单轮总上限 400 tick；`EXIT_FLEE` 威胁仍在回 `ALERT`，否则回 `IDLE`，并修复 `AlertState` 把 `EXIT_FLEE` 当返回状态导致的 `ALERT ↔ EXIT_FLEE` 循环。实测 `FLEE_PLAY_DEAD -> FLEE_RETREAT -> EXIT_FLEE -> IDLE`，无异常。
- 第2档“单手使用动画”：空手右键副手带工具的铜傀儡，服务端发 `tool_use` payload，客户端播放 1.0 秒副手平滑正弦挥动并回到托举姿态；20 tick 冷却，不造成伤害/挖掘/耐久消耗。动画按实体 `tickCount` 连续计算，不使用关键帧/`AnimationState`，避免首尾跳变和鬼畜。
- 副手工具朝向可在 `ItemInHandLayerMixin` 的 `TOOL_ROT_X/Y/Z` 调整，当前默认 `0°/0°/90°`；只影响“主手空、副手工具、IDLE”的铜傀儡，不影响主手货物和其他生物。
- 调试辅助 `debug/DebugProbe`：仅在 `debug_logging = true` 时启用，可按名字反射读取/写入字段、调用方法（沿父类链查找并缓存句柄）；关闭时入口直接抛 `IllegalStateException`。不注册命令、不改现有逻辑，属纯测试/开发期工具。
- 初步方案收口：新增 `CourageModel`/`CourageRefreshReason`/`CourageScheduler`，勇气改为只在触发点采集、按需计算缓存；`COMBAT` 接入半血/可补刀/主目标丢失刷新与 `COMBAT_MIN_ENGAGE_TICKS`、`COMBAT_LEAVE`，`AlertState` 接入 `COMBAT_REENTER`；`EXIT_FLEE` 用 `FLEE_MIN_TICKS` 防止立刻重新开战。击杀敌人时按 `killGrowth` 倍率增长 `baseCourage`（普通 1.0、boss 2.0）；主目标失效后从 secondary 提升最高威胁目标；铜傀儡与雕像往返时通过 `CUSTOM_DATA` 保存/恢复完整 `CourageData`。调试命令新增 `/bcgs state`、`/bcgs force <state>`（需 `debug_logging=true`），攻击力访问统一走缓存。战斗命中补充 5 tick 命中帧延迟（先 swing、延迟结算 `doHurtTarget`，目标离开范围/失去视线/换目标则取消）与 `ParticleTypes.CRIT` 粒子，并更新 3c 表现说明。

### Fixed
- `TargetFinder` 的“没有可用容器”调试日志改为每傀儡每 200 tick 最多一次；`debug_logging` 保持默认关闭。此前分拣找不到空箱时每个 tick 打一条 INFO，一分钟可刷出数十万字节日志。

## 1.0.0
- 首个发布版：数据包规则分拣、策略容器保护、未分类箱、回送来源铜箱、创造栏自动规则、地面掉落物兜底拾取。
