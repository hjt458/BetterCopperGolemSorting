# 铜傀儡单手工具 · 整体方案

> 状态：第 1、2 档已实现并实机验收  
> 适用：Minecraft 26.3 / NeoForge 26.3.0.76 / Better Copper Golem Sorting 1.0.0  
> 当前分支：`26.3-feature-one-hand-tool`  
> 日期：2026-12-06

## 0. 结论

- **第 1 档**：副手持有工具时，铜傀儡只抬副手臂，主手臂保持走路摆动；主手有货物时仍走原版双手抱箱。纯客户端模型姿态，不改 AI、不改同步。
- **第 2 档**：玩家空手右键铜傀儡，触发一次 **1.0 秒（20 tick）** 的副手正弦挥动；只做表现，不造成伤害、不挖掘、不消耗耐久。
- **第 3 档**：真正使用工具（目标、冷却、耐久、伤害/挖掘、与 transport 互斥）尚未实现。

最终实现没有采用早期草案里的 `SynchedEntityData`、`AnimationState` 或关键帧动画。原因和替代方案见第 5、6 节。

## 1. 背景

原版 `CopperGolemModel` 把“手里有物品”统一当成双手抱箱：

- 主手或副手只要有一只手非空，就播放 `COPPER_GOLEM_WALK_ITEM`，然后 `poseHeldItemArmsIfStill()` 把双臂抬起。
- 主手在 AI 里是 transport 的货物缓冲：`TransportItemsBetweenContainers.isPickingUpItems()` 只判断主手是否为空。
- 副手不参与 transport，`ItemInHandLayer` 会正常渲染副手物品，因此副手适合放工具或展示物。

第 1 档利用了这个空档：副手有工具、主手为空、傀儡处于 `IDLE` 时，只把副手臂摆成托举姿态。第 2 档在此基础上补一个“使用一下”的动作。

## 2. 目标与非目标

### 2.1 目标

1. 空手右键副手带工具的铜傀儡，播放一次单手使用动画。
2. 动画对所有能看到该傀儡的客户端同步，不只对触发玩家可见。
3. 动画结束后回到第 1 档托举姿态，不出现 T-pose、手臂卡住或物品错位。
4. 不改变主手 cargo、transport、分拣规则、`CopperGolemState`。
5. 第 2 档的触发入口可被第 3 档复用。

### 2.2 非目标

- 不做真实攻击、挖掘、范围效果。
- 不消耗耐久，不产生掉落，不改变方块。
- 不新增 AI Goal/Behavior，不让铜傀儡自动找目标。
- 不扩展 `CopperGolemState`。
- 不新增第三方依赖。

## 3. 最终架构

```text
[服务端]
玩家空手右键
  -> PlayerInteractEvent.EntityInteract
  -> 条件检查：主手空、非潜行、傀儡 IDLE、傀儡主手空、副手是工具、冷却结束
  -> ToolUsePayload(entityId) 发给跟踪该傀儡的玩家
  -> 取消事件，跳过原版空手“丢货”路径

[客户端]
ToolUseNetwork 注册 playToClient
  -> ToolUseClient 记录 entityId -> 实体 tickCount 起点
  -> CopperGolemRenderer.extractRenderState TAIL
       ticks   = ToolUseClient.ticksFor(entity)
       progress= ToolUseClient.progressFor(entity, state.ageInTicks)
  -> CopperGolemModel.setupAnim TAIL
       第 1 档托举姿态
       progress > 0 时叠正弦摆动
  -> ItemInHandLayer 渲染副手工具
```

关键点：

- 不 mixin `CopperGolem`。早期尝试在 `CopperGolem` 上挂 `SynchedEntityData`，会提前触发它的 `<clinit>`，导致 `EntityDataSerializers` 未初始化而 bootstrap 崩溃。
- 不逐 tick 同步。payload 只传“开始”，客户端用自己的实体 tick 推导 20 tick 窗口。
- 冷却在服务端，客户端只负责表现。

## 4. 触发规则

入口：`event/ToolUseEvents.java` 的 `PlayerInteractEvent.EntityInteract`。

同时满足才触发：

- 目标是 `CopperGolem`，且存活。
- 服务端侧，玩家不是旁观者。
- 事件手是 `MAIN_HAND`（原版右键会同时发主手/副手两个事件，只认主手）。
- 玩家不潜行，且玩家主手为空。
- 铜傀儡 `getState() == CopperGolemState.IDLE`。
- 铜傀儡主手为空（有货物时保留原版“空手右键丢货”）。
- 铜傀儡副手是工具。
- 该傀儡 20 tick 冷却已结束。

工具判定：

```java
stack.is(ItemTags.PICKAXES)
    || stack.is(ItemTags.SWORDS)
    || stack.is(ItemTags.AXES)
    || stack.is(ItemTags.SHOVELS)
    || stack.is(ItemTags.HOES)
    || stack.has(DataComponents.TOOL)
```

冷却：

- `ConcurrentHashMap<UUID, Long> COOLDOWNS`，值为 `gameTime + 20`。
- 触发时顺手清理 `<= now - 200` 的旧条目，避免长期积累。
- 冷却内直接返回，不取消事件，保证原版交互仍可用。

触发成功：

```java
PacketDistributor.sendToPlayersTrackingEntity(golem, new ToolUsePayload(golem.getId()));
event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
event.setCanceled(true);
```

## 5. 客户端状态

### 5.1 网络

`network/ToolUsePayload.java`：

```java
public record ToolUsePayload(int entityId) implements CustomPacketPayload {
    public static final Type<ToolUsePayload> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath(MOD_ID, "tool_use"));
    public static final StreamCodec<ByteBuf, ToolUsePayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, ToolUsePayload::entityId, ToolUsePayload::new);
}
```

`client/ToolUseNetwork.java` 在 `Dist.CLIENT` 注册 `playToClient`，专用服务端不会加载客户端类。

### 5.2 起点与进度

`client/ToolUseClient.java`：

- `DURATION_TICKS = 20`
- `START_TIMES: Map<Integer, Long>`
- 收到 payload 时取 `level.getEntity(entityId)` 的 `tickCount` 作为起点；取不到才退回 `level.getGameTime()`。
- 用 `putIfAbsent`，避免重复 payload 把起点重置。
- `ticksFor(entity)`：`tickCount - start`，返回 1..20，超过 20 移除条目并返回 0。
- `progressFor(entity, ageInTicks)`：`(ageInTicks - start) / 20`，夹到 0..1，超过 20 移除条目。
- render state 的 `ageInTicks` 和实体 `tickCount` 同一基准，所以进度连续；这是修掉“鬼畜”的关键。

## 6. 动画

### 6.1 第 1 档托举姿态

`mixin/CopperGolemModelMixin.java`：

- 在 `setupAnim` HEAD 判断：`copperGolemState == IDLE`、主手空、副手非空。
- 在 `poseHeldItemArmsIfStill` 之后恢复普通走路，避免双臂被原版抬起。
- 副手臂：

```java
offhandArm.xRot = -0.95F;
offhandArm.yRot = mainArmRight ? 0.12F : -0.12F;
offhandArm.zRot = mainArmRight ? 0.06F : -0.06F;
```

- `mainArm == RIGHT` 时副手是左臂，反之是右臂。
- 在 `setupAnim` TAIL 再补一次，防止 idle/interaction 动画覆盖。
- 主手有货物时不进入该分支，保持原版双手抱箱。

副手工具朝向修正：抬臂姿态会让手里的镐/剑横过来。`mixin/ItemInHandLayerMixin.java` 在 `ItemInHandLayer` 已经把物品放到握点之后，只对“主手空、副手工具、IDLE”的铜傀儡副手追加依次绕 X/Y/Z 的旋转；当前默认 `TOOL_ROT_X=0°`、`TOOL_ROT_Y=0°`、`TOOL_ROT_Z=90°`，可按手感直接改这三个常量。旋转发生在握点处，工具不会漂离手。

### 6.2 第 2 档使用摆动

`mixin/CopperGolemModelMixin.java` 的 TAIL：

```java
this.bettercoppergolemsorting$poseOffhandToolArm(state);
float progress = ((ToolUseRenderState) state).bettercoppergolemsorting$getToolUseProgress();
if (progress <= 0.0F) {
    return;
}
ModelPart offhandArm = mainArmRight ? this.leftArm : this.rightArm;
offhandArm.xRot = -0.95F - Mth.sin(progress * Mth.PI) * 0.35F;
```

效果：

- 从托举位开始，1 秒内平滑抬起、挥下、回到托举位。
- 只有副手臂动；身体、主手臂、腿仍走原版动画。
- 振幅 `0.35F`、时长 `20 tick` 是当前手感参数；觉得太大/太小只改这两个常量。

### 6.3 为什么不用关键帧/AnimationState

早期实现用 `KeyframeAnimation` + `AnimationState`，关键帧是**绝对旋转**，从 `0` 开始；模型末尾又把副手臂压回 `-0.95F`，两者每帧互相拉扯，表现为“先直接抬起、然后高频轻微上下抖”。

后来改为：

- 不再创建 `AnimationDefinition`；
- 不再使用 `AnimationState`；
- 不再需要 `ModCopperGolemAnimations`；
- 用连续 `progress` 直接算 `xRot`，从数学上保证首尾连续。

## 7. 文件与职责

| 文件 | 职责 |
| --- | --- |
| `event/ToolUseEvents.java` | 服务端右键触发、条件检查、20 tick 冷却、发 payload、取消事件 |
| `network/ToolUsePayload.java` | `tool_use` payload，只带 entityId |
| `client/ToolUseNetwork.java` | 客户端 payload 注册（`playToClient`） |
| `client/ToolUseClient.java` | 起点表、`ticksFor`、`progressFor`、过期清理 |
| `client/ToolUseRenderState.java` | render state 的 ticks/progress 读写接口 |
| `mixin/CopperGolemRenderStateMixin.java` | 给 `CopperGolemRenderState` 增加 ticks/progress 字段 |
| `mixin/CopperGolemRendererMixin.java` | 在 `extractRenderState` TAIL 写入 ticks/progress |
| `mixin/CopperGolemModelMixin.java` | 第 1 档托举姿态 + 第 2 档正弦摆动 |
| `mixin/ItemInHandLayerMixin.java` | 副手工具朝向修正：在握点处依次追加 X/Y/Z 旋转，默认 0°/0°/90°，不改变主手/其他生物 |
| `bettercoppergolemsorting.mixins.json` | client mixin 列表；common 不再含 tool use mixin |
| `docs/design/one-hand-tool.md` | 本方案 |

## 8. 兼容与边界

- **主手 cargo**：主手有货物时第 1 档不生效，仍走原版双手抱箱和 transport；第 2 档也要求傀儡主手为空。
- **剪刀/蜜脾/斧头**：玩家主手有物品时不触发，原版交互优先。
- **非 IDLE**：GETTING/DROPPING 时不触发，避免 `translateToHand` 的非 IDLE 分支缩放错位。
- **多人**：payload 发给 `sendToPlayersTrackingEntity`，所有能看到该傀儡的玩家都会看到动画；晚加入的玩家不会补看已经开始的动画（可接受）。
- **重连/重载**：起点表不持久化，重连后自然归零。
- **重复事件**：原版右键会发 MAIN_HAND/OFF_HAND 两个事件；只认 MAIN_HAND，且服务端 20 tick 冷却兜底。
- **不改变物品**：玩家仍空手，傀儡副手工具仍在，主手仍为空；没有耐久/掉落/方块变化。
- **不扩展 `CopperGolemState`**：动画期间仍是 IDLE。

## 9. 验收

构建：

```bash
cmd.exe /c "gradlew.bat build --no-daemon"
```

游戏内：

1. 给铜傀儡副手铁镐，主手清空。
2. 玩家空手、不潜行，右键铜傀儡。
3. 预期：副手臂从托举位平滑抬起、挥下、回位，约 1 秒；无高频抖动。
4. 再次右键：20 tick 内不重复触发；冷却后可以再次触发。
5. 主手放铁剑：恢复原版双臂抱物，不播单手动画。
6. 玩家主手拿剪刀/蜜脾/斧头：原版交互优先。

当前验收结果：第 1 档静态截图通过；第 2 档 1 秒正弦版本已由用户实机确认“不鬼畜”。

## 10. 风险与回滚

| 风险 | 处理 |
| --- | --- |
| 动画太快/太慢 | 只改 `DURATION_TICKS`（20）和 `0.35F` 振幅 |
| 右键不触发 | 确认玩家主手空、不潜行、傀儡 IDLE、傀儡主手空、副手是工具 tag、冷却结束 |
| 动画抖 | 确认走的是 `progressFor` 正弦路径，不要重新引入绝对关键帧 |
| 与其他 mod 抢交互 | 本实现只在条件满足时取消事件；不满足时完全放行 |
| 回滚 | 删除 event/network/client 相关文件、renderer/render state mixin，恢复 `CopperGolemModelMixin` 的第 1 档版本，并从 mixin JSON 移除 client 项 |

## 11. 第 3 档（未实现）

第 3 档才做“真正使用工具”：

- Behavior/Goal：目标选择、寻路、面向、冷却。
- 工具规则：耐久、伤害/挖掘、掉落。
- 与 transport 互斥：memory lock、`GateBehavior`，或替换 transport。
- 主手/副手规则、存档、`mobInteract` 交互。
- 第 3 档应复用第 2 档的触发入口，而不是再写一套动画状态。

## 12. 参考

- 反编译源码：`D:\MODS\.dsh\tmp\mcsrc26`
- `CopperGolemModel.java:266-325`（walk/held-item 分支、双臂姿态）
- `CopperGolemRenderer.java:44,61-79`（`ItemInHandLayer`、`extractRenderState`）
- `ArmedEntityRenderState.java`（左右手物品状态）
- `LivingEntity.java:2311-2312`（`getItemHeldByArm`）
- `TransportItemsBetweenContainers.java:481-503`（主手 cargo 语义）
