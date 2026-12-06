# Changelog

## Unreleased

### Added
- 3a 状态机骨架：新增 `state/` 包与 `GolemStateBehavior`，把 transport 与地面拾取从 IDLE 行为列表移入手动状态机；`IDLE`/`SORTING`/`PICKUP`/`DELIVERING`/`ALERT` 可用，`COMBAT`/`FLEE_*` 仅占位。`SORTING`/`PICKUP` 分别 600/200 tick 超时，失败/超时设 140 tick transport 冷却；手里有物品时进入 `DELIVERING`，600 tick 仍找不到容器则丢下物品回 `IDLE`，并给丢出的物品设置 thrower，避免自己立刻捡回。3a 不做战斗、勇气与客户端状态同步。
- 副手工具的单手托举姿态（纯客户端 `CopperGolemModelMixin`）：主手为空、副手持有物品且傀儡处于 `IDLE` 时，只抬起副手臂，主手臂保持走路摆动；主手有货物时仍使用原版双手抱箱姿势。不改变 AI、transport、掉落，也不会让工具获得实际使用能力。
- 第2档“单手使用动画”：空手右键副手带工具的铜傀儡，服务端发 `tool_use` payload，客户端播放 1.0 秒副手平滑正弦挥动并回到托举姿态；20 tick 冷却，不造成伤害/挖掘/耐久消耗。动画按实体 `tickCount` 连续计算，不使用关键帧/`AnimationState`，避免首尾跳变和鬼畜。
- 副手工具朝向可在 `ItemInHandLayerMixin` 的 `TOOL_ROT_X/Y/Z` 调整，当前默认 `0°/0°/90°`；只影响“主手空、副手工具、IDLE”的铜傀儡，不影响主手货物和其他生物。

## 1.0.0
- 首个发布版：数据包规则分拣、策略容器保护、未分类箱、回送来源铜箱、创造栏自动规则、地面掉落物兜底拾取。
