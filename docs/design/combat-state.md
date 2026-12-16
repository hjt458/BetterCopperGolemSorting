# 铜傀儡状态机 · 分拣/预警/战斗整体方案

> 状态：3a/3b-1/3b-2/3b-3 已实现；3b-4a 武器搜索/战斗/归还已实现，3b-4b 客户端战斗姿势/挥动已实现，3d 逃跑/装死已实现
> 适用：Minecraft 26.3 / NeoForge 26.3.0.76 / Better Copper Golem Sorting  
> 主线：`26.3-main`（当前 `ab14777`，第 2 档已合入，未发布）  
> 功能分支：`26.3-feature-state-machine`，从 `26.3-main` 拉出  
> 日期：2026-12-06

## 0. 结论

- 第 3 档做的是**攻击状态机**，不是“使用工具”或方块交互。
- 状态机决定何时进入战斗、找武器、攻击、逃跑、退出；右键只保留为开发期调试入口。
- 所有工具都走攻击，工具只影响伤害；不挖掘、不放置、不破坏方块。
- 勇气拆成两层：每个铜傀儡独立持久化的 `baseCourage`，和战斗判定时按系数算出的 `combatCourage`。只有 `combatCourage` 参与 condition。
- `baseCourage` 可以通过接口修改；击杀成长用个体倍率，见 5.8。
- 铜傀儡变成雕像不算死亡；`baseCourage` 及其数据类随雕像保存，斧右键变回来时恢复。
- 第 3 档是未来 `WorkScheduler` 的第一个 Action，不写成一次性事件补丁。

## 1. 目标与非目标

### 1.1 目标

1. 铜傀儡能自己判断威胁、进入战斗、选择目标、攻击、退出。
2. 战斗时暂停 transport，避免一边搬运一边打。
3. 战斗前/战斗中能找武器、拿武器，结束后尽量还回原容器。
4. 打不过时能逃跑或装死，并丢弃随身物品。
5. 勇气值有个体差异，能随击杀等事件变化，但战斗判定使用计算后的值。
6. 状态机、条件、勇气计算可独立测试，不依赖游戏启动。

### 1.2 非目标

- 不做挖掘、放置、破坏方块。
- 不做工具特殊效果（斧破盾、锹点火、锄耕地等）。
- 不做远程武器、盾牌、药水。
- 不做群体战术、编队、集火指挥。
- 第 3 档不发布，不改变 `26.3-main` 的发布状态。
- 不把 `CopperGolemState` 扩展成战斗状态；它仍然只服务动画表现。

## 2. 总体架构

```text
[服务端]
CopperGolem.tick
  -> CopperGolemStateMachine.tick(golem)
       -> CourageScheduler.refreshIfDue(golem, state, reason)
            -> 只有 6 个触发点才进
            -> CourageCollector.collect(golem, model)
                 -> CourageService.get(golem)       // 持久数据
                 -> ThreatScanner.scan(golem)       // 目标/寻路/视线
                 -> Environment/Ally 采集
            -> model.invalidate()                   // 只更新数据，不算公式
       -> GolemContextFactory.capture(golem, CourageService.result(golem))
            -> CourageModel.result(calculator)      // 按需、纯计算、带缓存
       -> 按 priority 选第一条 condition 命中的 Transition
       -> onExit / onEnter
       -> 当前状态 tick

[客户端]
战斗状态/动画后续单独同步；3a 不做客户端状态
```

关键点：

- 每个 `CopperGolem` 一个 `CopperGolemStateMachine` 实例；状态、`stateTicks`、当前 transition 都跟实体走。
- `StateMachine` 只负责“选 transition / 进出状态”，具体动作在状态类或 `CombatBehavior` 里。
- condition 是纯判断，不访问 world、不改实体、不打日志。
- 所有需要实体数值的地方通过 `GolemContext` 注入，condition 不自己查。
- 勇敢值采集/计算分离：`CourageCollector` 只写 `CourageModel`，`CourageModel.result()` 按需调 `CourageCalculator`；懒处理点只刷新数据，不强制算公式。

## 3. 顶层状态

```text
IDLE
 ├─ 有分拣目标 -> SORTING
 ├─ 无分拣但有地面物品 -> PICKUP
 └─ 有威胁 -> ALERT

SORTING
 ├─ 完成（主手为空） -> IDLE
 ├─ 停止但主手还有物品 -> DELIVERING
 └─ 有威胁 -> ALERT

PICKUP
 ├─ 捡到物品 -> DELIVERING
 ├─ 没有物品 / 超时（主手为空） -> IDLE
 └─ 有威胁 -> ALERT

DELIVERING
 ├─ 主手为空 -> IDLE
 ├─ 找到目标容器 -> SORTING
 └─ 600 tick 仍找不到 -> 丢下物品 -> IDLE

ALERT
 ├─ 威胁消失/路径断开 -> 回进入前状态（SORTING/PICKUP/IDLE）
 ├─ 勇气足够 -> COMBAT
 └─ 勇气不足 -> FLEE_START

FLEE_START
 ├─ FLEE_RETREAT      远离威胁
 └─ FLEE_PLAY_DEAD    装死
      └─ EXIT_FLEE -> IDLE
```

| 状态 | 职责 |
|---|---|
| `IDLE` | 待机/看玩家/短距离闲逛；不跑分拣、不拾取；按优先级选下一个任务，并检测威胁 |
| `SORTING` | 容器间搬运：找箱、取货、送货、放货；分拣优先于拾取 |
| `PICKUP` | 地面拾取：找地面物品、走过去、捡起；当前物品捡完再重新评估，不被新分拣任务中途打断 |
| `DELIVERING` | 手中已有物品、尚未放进容器；只在此状态尝试找容器，主手为空才结束工作 |
| `ALERT` | 停当前任务、锁 transport、看威胁、**刷新数据并计算一次勇气/伤害**；不找武器；记录进入前状态；决定进 `COMBAT` 还是 `FLEE_START`，威胁消失则回进入前状态 |
| `COMBAT` | 执行战斗任务：找武器→取武器→锁定单一主目标→攻击→无目标时归还；正常不刷新数据，有缓存读缓存；主目标失效且没有其他敌人时还武器后回 `IDLE` |
| `FLEE_START` | 丢弃主手/副手、清武器来源、设置 `FLEE_LOCK`、选逃跑子状态 |
| `FLEE_RETREAT` | 远离威胁 |
| `FLEE_PLAY_DEAD` | 停移动、不攻击、不捡东西 |
| `EXIT_FLEE` | 清锁、回 `IDLE`；清运行时勇气模型/缓存，下次 `ALERT` 重新采集 |

规则：

- `SORTING` 优先于 `PICKUP`：有分拣目标就先进 `SORTING`；没有分拣目标或分拣冷却中，才进 `PICKUP`。
- `PICKUP` 是“当前物品捡完再走”，不被新的分拣任务中途打断；`ALERT` 可以打断 `SORTING`、`PICKUP` 和 `DELIVERING`。
- `IDLE` 只在主手为空时停留；主手有物品必须走 `DELIVERING`，不能直接回 `IDLE`。
- 原 `IDLE` 行为列表里的 `TransportItemsBetweenContainers` / `PickupGroundItems` 已移出，分别由 `SORTING` / `PICKUP` 状态驱动；3a 已迁移这两个行为。
- `ALERT`、`FLEE_START` 都是可观察状态，不是瞬时函数；它们可以有 `stateTicks` 和进入/退出逻辑。

### 3.1 ALERT 进入检测

外层 `AlertWatcher`：

- 只在 `IDLE`/`SORTING`/`PICKUP`/`DELIVERING` 运行；进入 `ALERT` 后停。
- 每 **200 tick（10s）** 扫一次，半径 **32 格**，相位错开：`(golem.tickCount + golem.getId()) % 200 == 0`。
- 候选是 20 格内的 `Enemy`；用 `AlertPathProbe` 检查“敌人能否寻路到铜傀儡”，只保留可达的，取最近的一个进 `ALERT`。
- 即使候选的 `getTarget() == 铜傀儡`，只要路径为空也不触发；被 `Enemy` 攻击是例外，直接 `ALERT`；被玩家攻击不算，不触发 `ALERT`。
- **门关着、僵尸堵门但没破门、目标还是玩家**：不可达 -> 不触发，铜傀儡继续 `SORTING`/`PICKUP`/`IDLE`。门开、破门或出现可寻路敌人 -> 才进 `ALERT`。
- **玩家在刷怪塔打怪、怪被卡住/打不到玩家**：玩家战斗本身不是触发源；只要怪不能寻路到铜傀儡，铜傀儡不进入 `ALERT`，继续当前任务。只有怪能寻路到铜傀儡，或被 `Enemy` 攻击，才进 `ALERT`；玩家攻击不触发。
- **反向可达不算**：铜傀儡能走到怪、但怪不能走到铜傀儡，不触发；警戒只看“怪 -> 铜傀儡”。
- 被 `Enemy` 攻击立即进 `ALERT`，不等外层扫描；玩家攻击例外，不触发 `ALERT`，原版 `AnimalPanic` 可能单独让它跑。
- 路径探测不能直接调用敌人的 `PathNavigation.createPath`：它会在成功时写 `targetPos`、`reachRange` 并 `resetStuckTimeout()`，之后敌人的 `recomputePath()` 会拿 `targetPos` 重新寻路，可能把它从真正的玩家目标引到铜傀儡。`stop()` 只清 `path`，不会清 `targetPos`，所以不够。
- 用独立 `AlertPathProbe`：直接调 `PathFinder.findPath(new PathNavigationRegion(...), enemy, ImmutableSet.of(golem.blockPosition()), maxPathLength, 0, 1.0F)`，只读结果，不碰敌人的导航字段；`AlertPathProbe` 自带/借用独立 `PathFinder`，不要和敌人的 `pathFinder` 共享可变状态。
- 只探测 20 格内最近的若干候选；每 200 tick 一次，避免 A* 和实体自己的寻路在同一 tick 叠加。

内层 `ALERT` 扫描：

- 进入 `ALERT` 后第 20 tick 首次内层扫描，之后每 **20 tick（1s）** 一次，半径 **20 格**；外层候选的 `lastCandidate` 在内层优先复用，避免刚进入就因重复寻路失败退出。
- 同样要求“敌人能寻路到铜傀儡”；没有可达威胁 -> 回进入前状态（`SORTING`/`PICKUP`/`IDLE`），不是统一回 `IDLE`。
- `ALERT` 记录 `returnState`；`returnState` 已失效时由该状态自己的 tick 回 `IDLE`。
- 门开后的最坏发现延迟是外层 200 tick；期间被攻击仍会立即 `ALERT`，所以不会挨打不还手。

性能预算：

- 外层每次只做 1 次实体 AABB 查询；路径探测最多尝试 2 个候选（最近的、失败后再试下一个），不能对 20 格内所有敌人逐个跑 A*。
- 内层每 20 tick 只做 1 次 AABB 查询；路径探测 `primary` 最多 1 个、`secondary` 最多 4 个；`AlertCandidate` 的路径结果直接复用，不在进入 `ALERT` 时对 `primary` 再探一次。
- `AlertPathProbe` 的 `maxPathLength` 固定 20，`PathFinder.findPath(..., maxVisitedNodesMultiplier=0.5F)` 限制搜索节点；`PathFinder` 按傀儡复用，探完丢弃 `Path`，不缓存 `PathNavigationRegion`。
- 多只铜傀儡按 `(tickCount + id) % 200` 错开；如果同一 tick 预算超限，后来的傀儡跳过本轮，下一轮再扫。
- 假警报会持续触发 20 tick 内层扫描，所以 `ALERT` 一旦没有可达威胁必须立刻退出，不能因为“还有敌人”而常驻。

### 3.2 性能优化候选

按“低改动、高收益”排序：

1. **可达性缓存**：`(golem blockPos, enemy blockPos, terrainVersion) -> boolean`，TTL 200 tick；地形/门状态变化时 `terrainVersion++`。刷怪塔里怪和铜傀儡都不动，命中率极高；实现最简单。
2. **有界反向 BFS 距离场**：从铜傀儡出发，在 20 格、垂直 ±8 内用 `PathType`/`WalkNodeEvaluator` 的移动规则做反向 BFS，得到 `distanceToGolem`；候选查表 O(1)。适合候选很多、A* 次数成为瓶颈时；注意反向边（跳上/落下）和不同体型，不能简单当无向图。
3. **连通分量预计算**：按 16³/32³ 区段给可站立节点打 component id，铜傀儡和敌人同 component 才做精细判定；可跨傀儡共享。只能当 prefilter，不能单独当“可达”，因为单向落差、门、体型会误判。
4. **事件驱动触发**：`LivingChangeTargetEvent`、`EntityJoinLevelEvent`、`LivingDamageEvent`、门/方块更新时立即检查，减少纯周期扫描；但仍保留 200 tick 兜底。
5. **异步寻路**：把 A* 放到工作线程，用不可变区域快照，结果回主线程应用；能削峰但复杂、易过期，3a/3b 不建议先做。

数据结构建议：BFS/缓存用 packed `long`（`BlockPos.asLong()`）作 key，`Long2ByteOpenHashMap`/`Long2ObjectOpenHashMap`，队列用 `long[]` 环形缓冲或 fastutil `LongArrayFIFOQueue`，不要 `ArrayDeque<BlockPos>` 装箱；visited 用 `BitSet`/`long[]`。

推荐顺序：先做 1 + 现有 2 候选上限，profile 确认 A* 是瓶颈后再做 2；3/4/5 只在多傀儡/大刷怪塔实测需要时再加。

已确认（2026-12-06）：按此顺序推进，先做可达性缓存 + 2 候选上限；BFS/连通分量/事件驱动/异步寻路等 profile 结果再决定。

### 3.3 ALERT -> COMBAT / FLEE 判定

不引入第二个“危险度”分数；直接用 `combatCourage` 一个变量加滞回，所有健康/伤害/敌人/环境/友军因素已经在 A/B/C 里。五个阶段只做展示和调试标签，阈值可以落在阶段内部。

常量：

```java
COMBAT_ENTER   = -0.55F; // ALERT 时 >= 这个值就尝试战斗
COMBAT_LEAVE   = -0.70F; // 已在 COMBAT 时 < 这个值才转逃跑
COMBAT_REENTER = -0.45F; // 逃跑后 >= 这个值才允许重新进战斗
COMBAT_MIN_ENGAGE_TICKS = 60;  // 进入 COMBAT 后至少 3s 才允许因勇气下降而逃跑
FLEE_MIN_TICKS = 100;          // 进入逃跑后至少 5s 才允许重新进战斗
```

判定：

- `ALERT` 算出 `combatCourage` 后：
  - `combatCourage >= COMBAT_ENTER` -> `COMBAT`；
  - 否则 -> `FLEE_START`。
- `COMBAT` 正常不重算；只有半血、补刀、主目标丢失等刷新点才看新值：
  - `combatCourage < COMBAT_LEAVE` 且已战斗至少 `COMBAT_MIN_ENGAGE_TICKS` -> `FLEE_START`；
  - 否则继续 `COMBAT`。
- `FLEE_*` 每 400 tick 重算：
  - 没威胁 -> `EXIT_FLEE -> IDLE`；
  - 有威胁、已逃跑至少 `FLEE_MIN_TICKS`、且 `combatCourage >= COMBAT_REENTER` -> `ALERT` 重新判定；
  - 否则继续逃跑/装死。
- `COLLAPSED` 阶段（`< -0.75`）永远低于 `COMBAT_LEAVE`，所以必逃；`TIMID` 上半段 `[-0.55,-0.35)` 在 `ALERT` 时可以尝试战斗，下半段 `[-0.75,-0.55)` 逃跑；已经在战斗中的 `TIMID` 只要没跌破 `-0.70` 就继续，这就是“TIMID 条件逃”的实现，不需要额外布尔。
- `STEADY` 及以上默认战斗；只有刷新点跌破 `-0.70` 才转逃跑。
- 逃跑后进入 `[-0.70,-0.45)` 的“滞回带”：不会因为随机 C 或边界抖动立刻重新开战，必须回到 `>= -0.45` 且满 `FLEE_MIN_TICKS`。

滞回示意：

```text
-1.0          -0.70      -0.55      -0.45      0.0       1.0
 |-- 必逃 -----|-- 已战斗可继续 --|-- 逃跑后不可回 --|-- 战斗 --|
                    ^ enter          ^ reenter
```

## 4. COMBAT 内部任务

```text
FIND_WEAPON
  ↓ 主手已有战斗武器则跳过
GO_TO_WEAPON
  ↓
TAKE_WEAPON（武器放入主手）
  ↓
FIND_TARGET
  ↓
APPROACH
  ↓
ATTACK
  ↓ 目标失效 -> FIND_TARGET；没有其他敌人
RETURN_WEAPON
  ↓
DONE
```

- `FIND_WEAPON`：复用现有 `TargetFinder` 的容器扫描，新增 `findWeaponSource`，只改“容器里有工具”的筛选。
- `GO_TO_WEAPON`：复用现有走位/开箱距离逻辑。
- `TAKE_WEAPON`：打开容器、取出工具、记录 `WeaponSource(containerPos, slot, originalStack)`。
- `FIND_TARGET`：选当前威胁或新目标；主目标丢失时先触发 `PRIMARY_LOST` 刷新，有 `secondary` 就提升为新主目标继续；`primary`/`secondary` 都空则 `RETURN_WEAPON -> DONE -> IDLE`。
- `APPROACH`：走向目标，进入攻击距离后切 `ATTACK`。
- `ATTACK`：面向目标、调用原版 `doHurtTarget` 并 `swing(MAIN_HAND)`，每 20 tick 一次；3b-4b 按服务端同步的高层状态在客户端应用战斗/逃跑姿势与主手正弦挥动；目标失效回 `FIND_TARGET`，没有其他敌人再 `RETURN_WEAPON`。
- `RETURN_WEAPON`：优先回原容器原槽位，其次空槽；容器没了就保留在主手并记日志。返回前先把主手恢复成进入战斗前的 cargo（寄存策略待定）。
- `DONE`：回 `COMBAT` 重新判定，或退出战斗。

找不到武器不阻塞战斗：直接空手攻击，跳过拿/还武器。

## 5. 勇气模型

### 5.1 三类值

| 类型 | 例子 | 存哪 |
|---|---|---|
| 个体持久数据 | `baseCourage`、`killGrowth`、`threatSensitivity` | `CourageData` attachment / 雕像组件 |
| 全局平衡参数 | 血量权重、伤害权重、clamp -1–1、五阶段边界 | `CourageTuning` 常量 |
| 运行时计算值 | `combatCourage`、`ThreatSnapshot` | `GolemContext`，不持久化 |

`combatCourage` 永远不写进 `CourageData`。

### 5.2 CourageData

```java
public record CourageData(
        float baseCourage,
        float killGrowth,
        float threatSensitivity,
        int version
) {
    public static final int CURRENT_VERSION = 1;
    public static final CourageData DEFAULT =
            new CourageData(0.0F, 1.0F, 1.0F, CURRENT_VERSION);
}
```

- `baseCourage` 固定范围 `[-1.0, 1.0]`，`0.0` 是中间值；出生值用高斯分布 `N(0, 0.2²)`，结果 clamp 到 `[-0.5, 0.5]`，因此新生成个体只会落在 `TIMID`/`STEADY`/`BRAVE`，不会一出生就是 `COLLAPSED` 或 `FEARLESS`。
- 出生常量：`INITIAL_COURAGE_MEAN=0.0`、`INITIAL_COURAGE_SIGMA=0.2`、`INITIAL_COURAGE_MIN=-0.5`、`INITIAL_COURAGE_MAX=0.5`；采样式 `clamp(random.nextGaussian() * SIGMA, MIN, MAX)`。
- `killGrowth` 是**个体倍率**，不是绝对增量；默认 `1.0`，3a 出生固定 `1.0`，后续可随机/配置；占位范围 `0.75–1.25`。
- `threatSensitivity` 是 B 项的个体倍率，默认 `1.0`。
- 不维护 `killCount`；击杀成长靠 `baseCourage` 的递减公式，不需要计数。
- 用 immutable record；更新时写新实例。
- 用 Codec 序列化，attachment 和雕像 `DataComponentType<CourageData>` 共用。
- 旧存档缺字段走默认值；新字段加在末尾并升 `CURRENT_VERSION`。
- 字段先放这些，后续确实需要再加。

### 5.3 CourageService

```java
public final class CourageService {
    public static CourageData get(CopperGolem golem);
    public static void set(CopperGolem golem, CourageData data);
    public static void update(CopperGolem golem, UnaryOperator<CourageData> updater);
    public static void addBaseCourage(CopperGolem golem, float delta);
    public static CourageModel model(CopperGolem golem);
    public static void refresh(CopperGolem golem, CourageRefreshReason reason);
    public static CourageResult result(CopperGolem golem);
}
```

- 外部只通过 `CourageService` 改，不直接碰 attachment。
- `addBaseCourage` clamp `[-1.0, 1.0]`，随后 `CourageModel.invalidate()`；只让下一次允许的刷新/读取重算，不立即扫描或重算。
- 击杀加勇气以后只调 `addBaseCourage`，不关心字段扩展。

### 5.4 战斗勇气计算接口

```java
public interface CourageCalculator {
    CourageResult calculate(CourageModel model);
}
```

3a 实现：

```java
public final class BaseOnlyCourageCalculator implements CourageCalculator {
    @Override
    public CourageResult calculate(CourageModel model) {
        // TODO 3b: 替换为 DefaultCourageCalculator，加入血量/伤害/威胁/环境
        float base = model.data().baseCourage();
        return new CourageResult(base, 0.0F, 0.0F, base, CourageStage.from(base), model.collectedAt(), model.version());
    }
}
```

接口先固定，后续只换实现；代码和文档都标 `TODO 3b`。3a 只采集自身/基础数据，不扫威胁；3b 才接 `DefaultCourageCalculator` 与完整采集。

### 5.5 战斗勇气公式（3b）

战斗勇气拆成三部分：A 自身、B 主目标+周围敌人、C 环境+友军修正；`F(B)` 负责主目标/其他敌人的聚合。

```text
A = tanh(
      data.baseCourage()
    + (2 * healthRatio - 1) * HEALTH_WEIGHT
    - (1 - healthRatio)^2 * LOW_HEALTH_PENALTY
    + tanh((currentAttackDamage - BASE_DAMAGE) / DAMAGE_SCALE) * DAMAGE_WEIGHT
)

B_i = tanh(
      (
          tanh(enemy.attackDamage / DAMAGE_THREAT_SCALE) * DAMAGE_THREAT_WEIGHT
        + (enemy.canReachMe ? CAN_REACH_PENALTY : 0)
        + (enemy.canHitNow ? CAN_HIT_PENALTY : 0)
      ) * data.threatSensitivity()
)

// 主目标单独维护：权重 1.0；低血量时按“还差几刀”给补刀激励
finishFactor = clamp(1 - primary.health / (golem.attackDamage * FINISH_HITS), 0, 1)
B_primary_eff = B_primary * (1 - FINISH_RELIEF * finishFactor)

F(B) = tanh(
      proximityWeight_primary * B_primary_eff
    + SECONDARY_WEIGHT * Σ_{i != primary} proximityWeight_i * B_i
)

allyBonus = min(
      ALLY_MAX_BONUS,
      golemAllies * ALLY_GOLEM_BONUS
    + nearbyPlayers * ALLY_PLAYER_BONUS
    + playerPets * ALLY_PET_BONUS
)

C = clamp(
      biomeModifier(golem)       // 生态系统
    + weatherModifier(level, golem.blockPosition())
    + timeModifier(level)
    + allyBonus,
      -0.20F, 0.20F
)

combatCourage = clamp(A - F(B) + C, -1.0, 1.0)
```

- `A` 是自身系数，`tanh` 后落在 `(-1, 1)`；`baseCourage = ±1` 时约为 `±0.76`，正好落在 `FEARLESS`/`COLLAPSED` 边界。
- `B_i` 是单个敌人的威胁系数，`tanh` 后落在 `[0,1)`；`DAMAGE_THREAT_SCALE` 把伤害归一化，`threatSensitivity` 是个体差异。
- 占位：`DAMAGE_THREAT_SCALE = 4.0`、`DAMAGE_THREAT_WEIGHT = 0.60`、`CAN_REACH_PENALTY = 0.30`、`CAN_HIT_PENALTY = 0.25`。一个 3 伤害、正在追我、能走到我面前但还打不到的僵尸，`B_i ≈ 0.59`。
- `F(B)` 分主目标和其余敌人：主目标权重 `1.0`；其余敌人每个再乘 `SECONDARY_WEIGHT`，避免一群小怪把勇气压死。
- `proximityWeight_i = 1 - 0.5 * distance / SCAN_RADIUS`；16 格扫描半径下，贴脸约 1.0，边缘约 0.5。
- 主目标低血量补刀奖励：`FINISH_HITS` 是“几刀内能杀”的阈值，默认 `3.0`；`finishFactor` 在 `3` 刀时 0、`2` 刀时约 `0.33`、`1` 刀时约 `0.67`、`0` 血时 1。`FINISH_RELIEF` 默认 `0.50`，即主目标最多降低 50% 的 B 威胁，等价于把勇气往上抬。
- 主目标无条件进 B（即使它当前没锁铜傀儡，因为铜傀儡已经在打它）；其余敌人仍只收“目标就是这个铜傀儡”的。主目标必须从 `primary` 单独算，不能再在 `secondary` 里重复一次。
- 例：主目标 `B=.59`、4 格 `proximity≈0.875`；两个 `secondary` 各 `B=.59`、6 格 `proximity≈0.8125`。`F(B)=tanh(.875*.59 + .55*.8125*.59*2)≈tanh(1.044)≈0.78`；若主目标只剩 1 刀，`finishFactor≈0.67`、`B_eff≈0.39`，`F(B)≈0.70`，勇气约 +0.08。
- `C` 是环境+友军修正，不是随机数：由生态系统（生物群系/维度）、天气、时间、友军数量四项相加后 clamp 到 `[-0.20, 0.20]`。同一环境、同一时刻、同一友军数量结果确定，方便 debug 解释。
- 友军包括：其他存活铜傀儡、非旁观玩家、任意玩家的宠物；不算敌人、不算旁观者。默认 16 格半径 AABB 粗筛后，**还要求 `golem.hasLineOfSight(candidate)`**；隔墙友军不算。铜傀儡/宠物每个 `+0.02`，玩家每个 `+0.04`，合计最多 `+0.10`。没有友军不加也不扣。
- 宠物判定用 `OwnableEntity`（不是只判 `TamableAnimal`）：`getOwner() instanceof Player`、存活、非旁观、非 `Enemy`；排除玩家本人和铜傀儡（铜傀儡单独算）。只实现 `TamableAnimal` 未实现 `OwnableEntity` 的 modded 生物不算。
- `C` 只在 `CourageCollector.collect` 时读取一次；两次评估之间天气/时间/友军数量变化不主动刷新，等下一次允许的评估再变。
- `C` 不写入 `CourageData`，不跨雕像保存；它是世界状态，不是铜傀儡自身属性。
- 环境修正只改变勇气，不改 A/B 的敌人判断；`C` 的绝对值上限 `0.20`，避免盖过 A/B；正向上限约 `+0.16`，负向下限约 `-0.24`，clamp 后保留主要差异。
- 最终只 clamp，不再套第二层 tanh；三层已经各自归一化。
- A 的占位参数：`HEALTH_WEIGHT = 0.25`、`LOW_HEALTH_PENALTY = 0.40`、`BASE_DAMAGE = 1.0`、`DAMAGE_SCALE = 4.0`、`DAMAGE_WEIGHT = 0.35`。血量用 `2h-1` 对称化，再对残血加 `(1-h)^2` 惩罚：满血 `+0.25`、半血 `-0.10`、20% 血 `-0.406`、空血 `-0.65`。
- `A` 严格只含铜傀儡自身：基础勇气、血量、当前攻击伤害。友军不参与 A/B，只在 C 的 `allyBonus` 里体现。

### 5.7 环境+友军修正 C（占位表）

`C = clamp(biome + weather + time + allyBonus, -0.20, 0.20)`，四项都是“对铜傀儡士气有利为正、不利为负”。

**生态系统 / 维度**

| 类别 | 示例 | C 贡献 |
|---|---|---:|
| 森林/针叶林/丛林 | `#minecraft:is_forest`、`is_taiga`、`is_jungle` | `+0.04` |
| 平原/草原 | `is_plains`、`is_savanna` | `+0.02` |
| 沙漠/恶地 | `is_desert`、`is_badlands` | `-0.05` |
| 沼泽 | `is_swamp` | `-0.03` |
| 海洋/海滩/河流 | `is_ocean`、`is_beach`、`is_river` | `-0.05` |
| 洞穴群系/深暗 | `lush_caves`、`dripstone_caves`、`deep_dark` | `-0.08` |
| 下界 | `IS_NETHER` | `-0.10` |
| 末地 | `IS_END` | `-0.08` |
| 其他 | 蘑菇岛、自定义群系 | `0.00` |

已确认方案 A：**只按生物群系算，不做地下 fallback**。这里的“洞穴”指真正的洞穴生物群系（繁茂洞穴、滴水石洞、深暗之域）；废弃矿井是结构、玩家自己挖的矿洞也不改群系，二者都按所在地表群系算（例如平原地下仍按平原 `+0.02`）。

**天气**

| 天气 | C 贡献 |
|---|---:|
| 晴朗 | `0.00` |
| 下雨 | `-0.04` |
| 雷暴 | `-0.08` |

**时间**

| 时段 | C 贡献 |
|---|---:|
| 白天（0–11000） | `+0.02` |
| 黄昏/黎明（11000–13000、23000–24000） | `0.00` |
| 夜晚（13000–23000） | `-0.06` |

**友军数量**

| 友军类型 | 每个 C 贡献 |
|---|---:|
| 其他存活铜傀儡 | `+0.02` |
| 玩家 | `+0.04` |
| 任意玩家的宠物 | `+0.02` |
| 合计上限 | `+0.10` |

`countAllies` 在 16 格内数：

- 其他存活的 `CopperGolem`（不含自己）；
- 非旁观者玩家；
- 被玩家拥有的宠物（`OwnableEntity`，`getOwner() instanceof Player`，且不是 `Enemy`），不要求是当前铜傀儡的主人。

不要求同一主人、不要求组队；敌人不算。隔墙不算：AABB 粗筛后必须 `golem.hasLineOfSight(candidate)`。3b 先不做“友军逃跑/装死时加成降低”，保持简单。

实现建议：

- 生物群系用 `TagKey<Biome>` 表匹配，按“最具体优先”取第一条；没匹配到用 0（modded 未知群系中性，不猜）。
- 维度优先：`IS_NETHER`/`IS_END` 直接给固定值，再查 biome。
- 天气用 `level.isRainingAt(pos)` / `level.isThundering()`；下雪先按下雨算，后续再细调。
- 时间用 `level.getDayTime() % 24000L`；只在有天空光照的维度（主世界）生效，下界/末地时间项为 0。
- 友军数量只在 `CourageCollector.collect` 时用 AABB 查一次，不每 tick 扫描；16 格半径、排除自己/死亡/旁观者，统计铜傀儡、玩家、玩家宠物三类；粗筛后逐个 `hasLineOfSight`。
- 所有数值放 `CourageTuning`，以后可换成数据包/JSON；3b 先硬编码占位。
- debug 输出 `biome / weather / time / allies / C` 五项，方便解释为什么这场勇气高/低。

击杀成长不再走独立的 `killValue/tanh` 公式，改为 5.8 的个体倍率 + `(1 - baseCourage)/2` 递减；`tanh` 只用于 A/B 的战斗系数。

五个阶段按 tanh 的饱和特性非线性划分，不做等宽：

| 阶段 | 区间 | 含义 |
|---|---|---|
| `COLLAPSED` | `[-1.0, -0.75)` | 崩溃，直接逃跑 |
| `TIMID` | `[-0.75, -0.35)` | 胆怯，明显劣势才逃 |
| `STEADY` | `[-0.35, 0.35)` | 镇定，正常判定 |
| `BRAVE` | `[0.35, 0.75)` | 勇敢，倾向战斗 |
| `FEARLESS` | `[0.75, 1.0]` | 无畏，极少逃跑 |

边界对应 tanh 前的 raw 值约 `-1.0 / -0.35 / 0.35 / 1.0`，映射后约为 `-0.76 / -0.34 / 0.34 / 0.76`；取整到 `±0.35 / ±0.75`。越靠近 ±1，tanh 越压，阶段越窄，符合“高勇气难达到、极端值少”。

系数、阶段边界先占位，集中放 `CourageTuning`；调平衡只改这里。

阶段由 `combatCourage` 派生，不持久化：

```java
public enum CourageStage {
    COLLAPSED(-1.0F, -0.75F),
    TIMID(-0.75F, -0.35F),
    STEADY(-0.35F, 0.35F),
    BRAVE(0.35F, 0.75F),
    FEARLESS(0.75F, 1.0F);

    public static CourageStage from(float combatCourage);
    public boolean atLeast(CourageStage other);
}
```

`GolemContext` 增加 `CourageStage courageStage`，condition 优先用阶段判断，例如 `CourageStageAtLeastCondition(STEADY)`，不在 condition 里重复算边界。

### 5.6 刷新时机（懒采集）

采集与计算分开：懒处理点只调用 `CourageCollector` 更新 `CourageModel` 的原始数据，并 `invalidate()` 缓存；`A/B/C` 公式只在有人读 `CourageResult` 时由 `CourageCalculator` 计算。condition 只读 `GolemContext.courage`，不自己扫描/计算。

| 时机 | 行为 |
|---|---|
| `ALERT` 入口 | 刷新数据；读取 `result` 时计算，决定进战斗还是逃跑 |
| `FLEE_RETREAT` / `FLEE_PLAY_DEAD` | 每 400 tick（20s）刷新一次数据；计时从进入逃跑开始 |
| 血量跨过 50% | 刷新数据；一次战斗内只触发一次，治疗后回到 55% 以上重新武装 |
| 主目标进入可补刀区间 | 刷新数据；同一目标只触发一次，回血到阈值以上或换目标后重新武装 |
| 主目标失效/丢失 | 刷新数据并重算；`primary` 无效时重新扫一次。没有 primary/secondary 就退出战斗回 `IDLE` |
| 正常 `COMBAT` | 不刷新数据；`result` 有缓存就直接读，没有就按当前模型算一次；主目标丢失例外 |
| 退出战斗 | 清运行时模型/缓存；`CourageData` 持久值保留；下次 `ALERT` 重新采集 |

设计：

```java
enum CourageRefreshReason {
    ALERT,
    FLEE_INTERVAL,
    HALF_HEALTH,
    PRIMARY_FINISHABLE,
    PRIMARY_LOST,
    DEBUG
}

record CourageResult(
    float self,          // A
    float threats,       // F(B)
    float environment,   // C
    float combatCourage,
    CourageStage stage,
    long collectedAt,
    long version
) {}
```

- `CourageScheduler` 每个铜傀儡一份：`nextFleeRefreshTick`、`halfHealthArmed`、`finishableArmed`、`lastPrimaryUuid`；它只决定何时 `refresh`，不算公式。
- 只有 `ALERT`、`FLEE_INTERVAL`、`HALF_HEALTH`、`PRIMARY_FINISHABLE`、`PRIMARY_LOST`、`DEBUG` 六个入口能触发 `CourageCollector.collect`；其他事件最多记日志，不立即刷新。
- 进入 `FLEE_*` 时 `nextFleeRefreshTick = gameTime + 400`；每 400 tick 到了才扫敌人、环境、友军。
- 逃跑中任何一次刷新（含半血/补刀/主目标丢失）都把 `nextFleeRefreshTick` 推到 `gameTime + 400`，避免刚刷完又马上到周期。
- 半血触发一次后 `halfHealthArmed = false`；血量回到 55% 以上再置 true，避免在 50% 附近反复触发。
- 进入 `ALERT` 时如果当前已经低于 50%，本次入口采集就算过低血，`halfHealthArmed` 直接置 false，不额外再触发一次。
- 补刀触发：主目标血量从 `> attackDamage * FINISH_HITS` 跨到 `<=` 时刷新一次；`finishableArmed` 置 false。主目标回血到阈值以上，或换成新主目标，重新置 true。`ALERT` 入口若主目标已经可补刀，本次入口采集已包含奖励，直接置 false，避免同一目标再触发。
- 主目标丢失触发：**不是 `LivingDeathEvent`**；死亡只是其中一种情况。每 tick 轻量检查 `primary == null || !primary.isAlive() || primary.isRemoved() || primary.level() != golem.level()`；命中则 `PRIMARY_LOST` 刷新一次。刷新后：
  - 有 `secondary`：按 `B_i` 最高的一个提升为新 `primary`，重算 B，继续 `COMBAT`/`FLEE`；
  - `primary == null && secondary.isEmpty()`：视为周围没有敌人，`COMBAT` 走 `RETURN_WEAPON` 后 `DONE -> IDLE`（没有借用武器则直接 `DONE -> IDLE`），`FLEE_*` 走 `EXIT_FLEE -> IDLE`。
- 每 tick 只做“主目标是否存在/有效 + UUID 是否变化 + 血量是否跨阈值”的轻量检查，不做扫描/寻路；真正 `refresh` 仍只在上述六个入口发生。
- 退出战斗清 `CourageResult` 缓存；`CourageData` 不随退出清除。
- `C` 环境值只在 `collect` 时读取一次；两次采集之间天气/时间变化不主动刷新，下次采集再变。
- 调试命令可强制 `DEBUG` 刷新并重新读 `result`，但不改变正常节奏。

### 5.7 数据模型与计算解耦

目标：**采集只写数据，计算只读模型，懒处理只刷新数据**。这样 3b 可以换公式、加修正项，不必改采集时机；调试也可以只重算不重扫。

```java
public final class CourageModel {
    private CourageData data;                 // 持久值，来自 CourageService
    private SelfSnapshot self;                // 当前自身
    private ThreatSnapshot threat;            // 当前敌人
    private EnvironmentSnapshot environment;  // 群系/天气/时间
    private AllySnapshot ally;                // 友军
    private long collectedAt;
    private long version;
    @Nullable private CourageResult cached;

    public CourageResult result(CourageCalculator calculator) {
        if (cached == null) {
            cached = calculator.calculate(this);
        }
        return cached;
    }

    public void invalidate() { cached = null; }
    public void collectDone(long gameTime) { collectedAt = gameTime; version++; cached = null; }

    // 只读 getter，供 CourageCalculator / 调试读取
    public CourageData data();
    public SelfSnapshot self();
    public ThreatSnapshot threat();
    public EnvironmentSnapshot environment();
    public AllySnapshot ally();
    public long collectedAt();
    public long version();
}

public interface CourageCollector {
    void collect(CopperGolem golem, CourageModel model, CourageRefreshReason reason);
}

public interface CourageCalculator {
    CourageResult calculate(CourageModel model); // 纯函数，不访问 world/entity
}
```

- `CourageCollector`：唯一接触 world 的采集层，负责 `CourageService.get`、`ThreatScanner.scan`、环境/友军 AABB；只写 `CourageModel`，不做公式。
- `CourageCalculator`：只读 `CourageModel`，不扫描、不寻路、不查 world；`BaseOnlyCourageCalculator` 给 3a，`DefaultCourageCalculator` 给 3b。
- `CourageModel`：每铜傀儡一份的运行时模型；`result()` 惰性计算并缓存，`invalidate()`/`collectDone()` 让缓存失效。模型本身不持久化，只有 `CourageData` 持久化；实体死亡/移除时清 map，重新加载后第一次 `ALERT` 重新采集。
- `CourageScheduler`：只管理六个刷新时机和 armed 标志，调用 `CourageCollector`。
- `CourageService`：`model(golem)`、`refresh(golem, reason)`、`result(golem)` 的统一入口；`GolemContextFactory` 从 `result` 取勇气字段。
- `CourageResult`：A/F(B)/C、最终值、阶段、`collectedAt`、`version`；可加 `components` 供调试，但不含实体引用。
- 计算灵活性：换 `CourageCalculator` 即可换公式；同一份采集数据可分别算“当前公式/调试公式/难度变体”，condition 只认 `CourageResult`。
- 一致性：`collect` 先在局部构造各 snapshot，再整体赋给 model 并 `collectDone`；服务端单线程，condition 不会读到半更新状态。
- 旧命名替换：`CourageCache` → `CourageScheduler`；`CourageEvaluator` → 拆成 `CourageCollector` + `CourageCalculator`；`CourageSnapshot` → `CourageResult`；`CourageEvalReason` → `CourageRefreshReason`。

### 5.8 击杀成长与逃跑削减

击杀成长用**个体倍率**，不存 `killCount`：

```text
KILL_GROWTH_PER_KILL = 0.08
gain = KILL_GROWTH_PER_KILL * data.killGrowth() * targetWeight * (1 - baseCourage) / 2
baseCourage = clamp(baseCourage + gain, -1, 1)
```

- `data.killGrowth()` 默认 `1.0`，占位范围 `0.75–1.25`；出生是否随机待定。
- `targetWeight`：普通敌对生物 `1.0`，boss/精英 `2.0`，玩家/被动动物/铜傀儡 `0`。
- 只认服务端 `LivingDeathEvent` 且 `event.getSource().getEntity()` 是 `CopperGolem`；只算击杀者，不算助攻/环境死亡。
- 目标必须是 `Enemy` 或 `MobCategory.MONSTER`；玩家击杀不给成长。
- 击杀后只更新 `baseCourage` 并 `CourageModel.invalidate()`；**击杀事件本身不扫描**。目标死亡通常会让主目标失效，此时由 §5.6 的 `PRIMARY_LOST` 触发一次刷新/重算（扫一次）；这是“主目标丢失”触发，不是“击杀”触发。`DefaultCourageCalculator` 算 B 时过滤 `!entity.isAlive()`，避免把死目标继续算进威胁。
- 从 `baseCourage=0`、`killGrowth=1.0` 开始，约 11 杀到 `0.35`（BRAVE 边界）、约 34 杀到 `0.75`（FEARLESS 边界）；系数越低成长越慢。

逃跑削减：

```text
FLEE_COURAGE_PENALTY = 0.04
baseCourage = clamp(baseCourage - FLEE_COURAGE_PENALTY, -1, 1)
```

- 每次进入 `FLEE_START` 的 `onEnter` 执行一次；`FLEE_RETREAT`/`FLEE_PLAY_DEAD` 之间切换不重复扣。
- 扣的是持久 `baseCourage`，不是临时 `combatCourage`；随 `CourageData` 保存/雕像往返。
- 不维护逃跑次数；每次新的逃跑 episode 各扣一次。
- 扣完 `CourageModel.invalidate()`；下一次读 `CourageResult` 时按新 base 计算，不重新扫描。
- `0.04` 是占位值，约等于 `killGrowth=1.0` 时从 0 开始一次普通击杀的成长；可再调。

## 6. 勇气与雕像往返

用户已确认：只要铜傀儡没死，就是同一个铜傀儡；雕像往返必须保留 `CourageData`。

原版 26.3 的往返路径：

```text
未氧化（UNAFFECTED）的铜傀儡雕像 + 斧右键
  -> WeatheringCopperGolemStatueBlock.useItemOn
  -> CopperGolemStatueBlockEntity.removeStatue
  -> 新建 CopperGolem 并 addFreshEntity
```

实现方式：

1. `CopperGolemStatueBlockEntity.createStatue(golem)` 时，把整个 `CourageData` 写进 BlockEntity 的 DataComponent。
2. `removeStatue(state)` 返回新铜傀儡后，把整个 `CourageData` 写回 attachment。
3. `getItem` 已经把 BE components 复制到雕像物品；挖掉再放要验证 `BlockItem` 放置时是否把自定义组件写回 BE。
4. 如果放置不自动传递，补一个 `BlockItem`/`BlockEntity` 放置逻辑；不靠猜。
5. 雕像被炸毁/物品被销毁，数据丢失，这是真正的死亡/销毁，不保留。

`CourageData` 是整体保存，不是只存 `baseCourage`；`killGrowth`、`threatSensitivity` 都跟着走。

## 7. ThreatSnapshot

```java
public record EnemyThreat(
        LivingEntity entity,
        float distance,
        float attackDamage,
        boolean canReachMe,
        boolean canHitNow
) {}

public record ThreatSnapshot(
        @Nullable EnemyThreat primary,
        List<EnemyThreat> secondary
) {
    public int threatCount() {
        return secondary.size() + (primary == null ? 0 : 1);
    }
}
```

`F(B)` 先算 `primary`（权重 1.0，低血量按 `finishFactor` 降威胁），再算 `secondary`（每个乘 `SECONDARY_WEIGHT`）；`primary` 不重复进 `secondary`。`primary.entity()` 同时用于寻路/攻击目标选择。

探测来源：

- `mob.getTarget()`：Goal 生物（僵尸等）的当前目标；
- `mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET)`：Brain 生物；
- `mob.getNavigation().createPath(golem, 0) != null`：能不能找到路；
- `mob.isWithinMeleeAttackRange(golem)`：近战距离；
- `mob.getSensing().hasLineOfSight(golem)`：视线。

注意：

- `createPath` 不是纯查询：`PathNavigation.java:140-170` 在成功时写 `targetPos`、`reachRange`、`resetStuckTimeout()`，且如果已有路径目标相同会直接返回旧路径；`recomputePath()`（`:101-109`）之后会用它重新寻路。因此警戒探测用独立 `AlertPathProbe` 调 `PathFinder.findPath`，不碰敌人的 `PathNavigation`。
- `Path.canReach()` 是“已经走到终点”的运行态，不是静态可达性；
- 远程生物不适用近战距离，3a/3b 先只处理近战威胁；
- `AlertWatcher` 每 200 tick 只对 20 格内候选做一次寻路探测；`ThreatScanner` 不再对所有怪重算路径，只复算 `primary` 和正在追我的 `secondary`。

候选与缓存：

- `ThreatScanner.scan` 只在 `CourageCollector.collect` 里调用，不在 condition 或每 tick 的 AI 里扫描。
- 半径 20（与 `ALERT` 内层一致），`secondary` 最多取 8 个；只收 `Enemy`/`Monster`，排除死亡、旁观、创造、友军。
- `AlertWatcher` 选出的最近可达敌人作为 `alertCandidate` 传入；`primary` 优先用它，保证“能寻路到我、但当前目标不是我”的敌人不会在进入 `ALERT` 后被内层过滤掉。
- `secondary` 只收“目标就是这个铜傀儡”的敌人：`getTarget() == golem`，Brain 生物查 `ATTACK_TARGET == golem`；目标不是我的、只是路过的都不进 `secondary`。
- `canReachMe` 用 `AlertPathProbe` 对 `primary` 和 `secondary` 候选直接跑 `PathFinder.findPath`，不写敌人的 `targetPos/reachRange`；`AlertWatcher` 已探测过的候选直接复用结果，只对正在追我的 `secondary` 补算，数量不会失控。
- `canHitNow` 用 `isWithinMeleeAttackRange` + `hasLineOfSight`，代价低，全部候选都算。
- `secondary` 按 `B_i * proximityWeight_i` 降序保留前 8 个，避免大群怪时一次扫太多。

## 8. Condition

```java
public interface StateCondition {
    boolean test(GolemContext context);

    default String id() {
        return getClass().getSimpleName();
    }
}
```

- condition 不持有实体、不访问 world、不修改状态、不打日志。
- 无参条件用枚举单例；
- 带阈值条件用 `of()` 缓存；
- 组合条件：`AllOfCondition` / `AnyOfCondition` / `NotCondition`；
- 暂不做 ConditionRegistry/JSON；等条件多到需要配置化再注册 id。

`GolemContext` 是只读快照：

```java
public record GolemContext(
        GolemState state,
        int stateTicks,
        float baseCourage,
        float combatCourage,
        CourageStage courageStage,
        float healthRatio,
        float currentAttackDamage,
        boolean hasOffhandTool,
        ThreatSnapshot threat,
        float randomRoll
) {}
```

condition 只读 `combatCourage` / `courageStage`，不读 `baseCourage`；`baseCourage` 只用于日志/调试。

基础条件：

- `ThreatPresentCondition`
- `CombatCourageAtLeastCondition`
- `CourageStageAtLeastCondition`
- `CourageMeetsThreatCondition`
- `HealthAtMostCondition`
- `HasOffhandToolCondition`
- `ThreatOutOfRangeCondition`
- `StateTicksAtLeastCondition`
- `RandomRollBelowCondition`
- `AllOfCondition` / `AnyOfCondition` / `NotCondition`

## 9. 伤害缓存

```java
float currentAttackDamage;
boolean attackDamageDirty;
```

- 战斗武器固定**主手**：进入战斗/`TAKE_WEAPON` 时把武器放到主手，`COMBAT_LOCK` 期间 `getWeaponItem()` 返回武器，原版 `doHurtTarget` 的伤害、附魔、耐久、击退、武器攻击距离都成立。
- 主手原有非武器 cargo 进入战斗时按策略 A 整组丢在脚下，清空主手；3b-4a 不自动恢复。不能把 cargo 当武器，也不能让 transport 在战斗中把武器当货物收走。
- `ToolUseEvents` 在 `isCombatLocked`（`ALERT/COMBAT/FLEE_*/EXIT_FLEE` 或持借来武器）时取消空手右键，避免 `mobInteract` 把主手物品丢给玩家；非战斗仍保留原版丢物品行为。
- 取 `golem.getAttributeValue(Attributes.ATTACK_DAMAGE)`；主手武器修饰符由 `collectEquipmentChanges` 按 `MAINHAND` 自动带入，**不要手动再加武器伤害**。
- 副手工具/武器不参与 `ATTACK_DAMAGE`、附魔、耐久和武器攻击距离；3a 不接受副手武器方案。
- 换武器、拿武器、放回武器、读档、工具损坏时置 dirty；
- `ATTACK` 前 `ensureAttackDamage()`，只重算一次；
- 勇气计算也读这个值。

### 9.1 战斗姿势与动画复用

- 现有 `CopperGolemModelMixin` 的单手姿势可以复用：把 `bettercoppergolemsorting$poseOffhandToolArm` 抽成 `applyOneHandedToolPose(ModelPart arm)`，主手武器时应用到主手臂；另一只手仍走普通走路摆动。
- 现有 `ToolUseState` 的 1 秒正弦挥动也可以复用**曲线**，但不要复用状态：它由副手右键/`ToolUseEvents` 触发并驱动副手；战斗挥动需要新的 `CombatSwingState`（或 `swingTicks`），由 `ATTACK` 驱动并驱动主手臂。
- 不新增独立的 `COMBAT_ARMED` 布尔；**同步状态机状态本身**，让状态机保持唯一事实源。服务端 `GolemState`（顶层状态）用 `SynchedEntityData<GolemState>`/byte 同步，`CombatPhase` 或 `swingTicks` 用 byte/int 同步；`CopperGolemRenderer.extractRenderState` 复制到 `CopperGolemRenderState`。
- 模型判断：`golemState == COMBAT && 主手非空` → 主手单臂姿势；`combatPhase == ATTACK` 或 `swingTicks > 0` → 正弦挥动；`SORTING/PICKUP/IDLE` 的主手 cargo 仍走原版双手抱物。`ItemInHandLayerMixin` 读同一份 render state，不再单独判断“主手非空”。
- `CopperGolemState` 保持 `IDLE`，避免 `translateToHand` 的非 IDLE 缩放/偏移分支；当前模型 mixin 的 `IDLE` 前置条件保留。
- 主手武器是剑/镐/斧时握点可能不同，`ItemInHandLayerMixin` 的 `TOOL_ROT_X/Y/Z` 需要按武器类型或统一握点二次调整；3a 先用统一值，截图验收后再调。

### 9.2 目标锁定与攻击执行

- 战斗目标只认 `primary`；`secondary` 只参与 B 的勇气计算，不参与攻击。
- `COMBAT` 每 tick 不重新选“最近威胁”，避免来回换目标。
- 只有以下情况才换 `primary`：
  - `primary` 死亡/移除/跨维度；
  - `primary` 连续 40 tick 不可达；
  - `primary` 不再是 `Enemy`。
- 换目标时从 `secondary` 里选“目标是我、可达、最近”的；没有就退出战斗。
- `APPROACH`：走向 `primary`；`ATTACK`：`isWithinMeleeAttackRange` + `hasLineOfSight` 满足时停导航、面向目标，每 20 tick 调一次 `golem.doHurtTarget(serverLevel, target)`。
- `Mob.doHurtTarget(ServerLevel, Entity)` 在 26.3 是 public，内部处理 `ATTACK_DAMAGE`、主手武器、附魔、`getAttackDamageBonus`、击退、音效、`setLastHurtMob`、附魔 post-attack；3a 直接复用。
- 该调用会走 `weaponItem.hurtEnemy(...)`（`Mob.java:1427`），因此 **3a 武器耐久正常消耗**；不为了“不耗耐久”复制伤害逻辑。
- 玩家永远不是战斗目标：`Player` 不进 `ThreatScanner`，玩家打铜傀儡也不触发 `ALERT`/`COMBAT`，不设置 `alertCandidate`。原版 CORE 的 `AnimalPanic` 仍可能因 `HURT_BY` 让铜傀儡跑动，但那是原版 panic，不是勇气状态机。
- `COMBAT` 中挨敌人打：只更新 `alertCandidate`，不立即换 `primary`；仍按上面的失效/40t 不可达条件切换。

## 10. 逃跑与装死

`FLEE_START` 只执行一次：

- 关闭容器；
- 主手、副手物品整叠转 `ItemEntity`，`pickUpDelay=40`，不给 owner、不 `setNeverPickUp`；
- 清 `WeaponSource`，不执行 `RETURN_WEAPON`；
- 借来的武器直接丢地上，不还箱子；3a 不做“8 格内先还”的例外；
- 清 `ATTACK_TARGET`、`WALK_TARGET`、`LOOK_TARGET`；
- 设置 `FLEE_LOCK`，禁止 transport、拾取、重新选目标、攻击；
- 重算空手伤害；
- 选择子状态。

子状态选择：

- `healthRatio <= 0.25` 或没有可达逃跑点 → `FLEE_PLAY_DEAD`；
- 否则 → `FLEE_RETREAT`；
- `COLLAPSED` 不单独作为“必装死”条件，仍按血量和路径判断，避免满血但敌人很多时直接躺下。

`FLEE_PLAY_DEAD`：

- 持续 100 tick（5 秒）；
- 不无敌；
- 每 tick `navigation.stop()`、清 `WALK_TARGET`、`deltaMovement=0`；
- 不移动、不转头、不攻击、不拾取；
- **不调用 `turnToStatue`**，保留实体；
- 被攻击 → 立即切 `FLEE_RETREAT`，不重新计算勇气，避免“挨打 → 重算 → 还是装死”的循环；
- 100 tick 后：威胁已消失 → `EXIT_FLEE`；威胁还在 → `FLEE_RETREAT` 60 tick 再判定；
- 禁止连续两次 `PLAY_DEAD`，中间至少一次 `FLEE_RETREAT` 或 200 tick。

`FLEE_RETREAT`：

- 选一个远离 `primary` 的 12–16 格目标点；
- 用现有寻路走，速度可短时提高；
- 没有可达逃跑点 → 转 `FLEE_PLAY_DEAD`；
- 威胁消失 → `EXIT_FLEE`；
- 最长 `FLEE_MAX_TICKS = 400`（20 秒），超时强制 `EXIT_FLEE`，避免永久逃跑；
- 到达逃跑点但威胁还在：重新选点，最多 3 次，之后转 `PLAY_DEAD` 或 `EXIT_FLEE`。

`FLEE_LOCK`：

- 从 `FLEE_START` 持续到 `EXIT_FLEE`；
- 期间 transport、地面拾取、选目标、攻击全部禁用；
- `EXIT_FLEE` 清 lock；
- 如果退出时威胁还在，`EXIT_FLEE` 不直接回 `IDLE`，而是回 `ALERT` 重新判定；`FLEE_MIN_TICKS` 已保证不会瞬间重新进战斗。

3d 实现落位：

- `FleeStartState` 入口记录本轮的 `fleeStartedAt`；100 tick 装死结束后到 `FLEE_RETREAT` 时，`FleeRetreatState` 先等待 `PLAY_DEAD_RETREAT_TICKS=60` 再判定。
- `FleePlayDeadState` 每 tick 清导航/速度并静止；`fleeElapsed >= FLEE_MAX_TICKS` 或检测到掉血立即退出装死，不掉血时按 100 tick 结束。
- `FleeRetreatState` 在 8 个方向尝试 12–16 格候选点，用 `AlertPathProbe.canReach` 过滤；最多 3 次重选；无路/次数耗尽按 `canPlayDead` 转 `FLEE_PLAY_DEAD` 或 `EXIT_FLEE`。
- `FLEE_MAX_TICKS=400` 现在统计整个逃跑 episode（`fleeElapsed`），不会被 `PLAY_DEAD/RETREAT` 互相切换重置。
- `ExitFleeState` 退出时仍扫一次威胁：有威胁回 `ALERT`；`AlertState` 的 `returnState` 只允许 `IDLE/SORTING/PICKUP/DELIVERING`，不会把 `EXIT_FLEE` 再当返回状态。

## 11. 武器搜索与还武器

- 复用 `TargetFinder` 的容器扫描：区块、AABB、上锁、阻挡、visited/unreachable、路径/视线。
- 已实现 `findWeaponSource`：只改“容器里有武器”的 predicate；所有箱子都搜，铜箱优先、再最近。
- 记录 `WeaponSource(containerPos, slot, originalStack)`；内存态，不持久化。
- `TAKE_WEAPON` 取出后放入**主手**；主手原有非武器 cargo 按 3b-4a 策略 A 丢在脚下，3b-4a 不恢复。
- 战斗结束优先放回原容器原槽位，其次任意空槽；容器失效、无空槽、路径失败或 400 tick 超时则保留在主手并写 debug 日志。
- 主手已有战斗武器则跳过 `FIND/GO/TAKE`；找不到武器就直接空手战斗。
- 逃跑时 `FLEE_START` 丢弃主手/副手并清 `weaponSource`，不归还借来的武器。

## 12. Transport 与拾取

- 战斗/逃跑状态设置 `COMBAT_LOCK` / `FLEE_LOCK`；
- transport 的 `canStillUse` 检查 lock，命中则停止；
- 拾取行为检查 lock，不捡地面物品；
- 进入战斗时关闭已打开容器；
- 退出战斗后清 lock，允许 transport 恢复。

## 13. 代码落位

```text
state/
  GolemState.java
  GolemContext.java
  GolemContextFactory.java
  StateMachine.java
  Transition.java
  condition/StateCondition.java
  condition/Conditions.java
  condition/ThreatPresentCondition.java
  condition/CombatCourageAtLeastCondition.java
  condition/CourageMeetsThreatCondition.java
  condition/HealthAtMostCondition.java
  condition/AllOfCondition.java
  condition/AnyOfCondition.java
  condition/NotCondition.java
normal/
  SortingTask.java
  PickupTask.java
  DeliveringTask.java
alert/
  AlertWatcher.java
  AlertCandidate.java
  AlertPathProbe.java
courage/
  CourageData.java
  CourageModel.java
  CourageResult.java
  CourageCollector.java
  CourageCalculator.java
  BaseOnlyCourageCalculator.java
  DefaultCourageCalculator.java
  CourageScheduler.java
  CourageService.java
  CourageTuning.java
  snapshot/SelfSnapshot.java
  snapshot/EnvironmentSnapshot.java
  snapshot/AllySnapshot.java
combat/
  CombatState.java
  WeaponSource.java
  WeaponItems.java
```
（`ThreatScanner` 在 `courage/`，`AlertPathProbe` 在 `state/alert/`。）

## 14. 分阶段

### 3a 骨架（已实现）

- `GolemState`、`GolemStateMachine`、`GolemStateHandler`、`GolemStateHost`、`GolemContext`（后续）`StateCondition`/`Transition`；
- `GolemState` 定义 `IDLE/SORTING/PICKUP/DELIVERING/ALERT/COMBAT/FLEE_START/FLEE_RETREAT/FLEE_PLAY_DEAD/EXIT_FLEE`；3a 只接 `IDLE/SORTING/PICKUP/DELIVERING`，`ALERT` 由 3b-2 接入，战斗/逃跑由 3b-3 接入；
- `SORTING`/`PICKUP` 由 `GolemStateBehavior` 手动 tick 原版 transport 与 `PickupGroundItems`；`DELIVERING` 处理“手里有物品但还没进容器”的收尾，600 tick 仍无容器则丢下物品回 `IDLE`；
- 3a 不做勇气、武器搜索、攻击、逃跑、击杀加成、客户端同步；这些从 3b 开始；
- 调试命令可后补。

### 3b-1 勇气基础（已实现）

- `courage/CourageData`（codec/attachment）、`CourageStage`、`CourageTuning`、`CourageResult`、`CourageCalculator`、`DefaultCourageCalculator`、`CourageAttachment`、`CourageService`、`event/CourageEvents`；
- 出生 `baseCourage = clamp(N(0,0.2²),-0.5,0.5)`；每个铜傀儡独立保存；`/bcgs courage [set|add]` 调试；
- 当前只算 `A`（自身血量/当前攻击力），`B`/`C` 暂为 0；铜傀儡没有 `ATTACK_DAMAGE` 属性时按 1.0；
- 3b-2 已接 `ThreatScanner`/`AlertWatcher`，`B`/`C` 已进入 `CourageCollector`；未接战斗。

### 3b-2 威胁/环境与 ALERT（已实现）

- `ThreatScanner`（半径 20，secondary 最多 8）、`ThreatSnapshot`/`EnemyThreat`、`EnvironmentCourage`、`CourageCollector`/`CourageInputs`；
- `AlertPathProbe` 直接 `PathFinder` 探测，不写敌人导航；`AlertWatcher` 外层 32 格/200 tick、内层 20 格/20 tick，只认可达 `Enemy`；
- `AlertState` 进入停分拣/拾取，记 `returnState`，每 20 tick 内层复查，威胁消失回 `returnState`；
- `COMBAT`/`FLEE_*` 由 3b-3 接入，3b-2 本身不战斗。

### 3b-3 最小战斗/逃跑（已实现）

- `CourageTuning`：`COMBAT_ENTER=-0.55`、`COMBAT_LEAVE=-0.70`、`COMBAT_REENTER=-0.45`、`COMBAT_MIN_ENGAGE_TICKS=60`、`FLEE_MIN_TICKS=100`、`FLEE_MAX_TICKS=400`；
- `AlertState` 有 candidate 时计算勇气：`combat >= COMBAT_ENTER` -> `COMBAT`，否则 `FLEE_START`；
- `CombatState`：锁 `combatTarget`，追到 3 格内且有视线时每 20 tick `doHurtTarget` + 主手挥动；目标死亡/移除/换维度后重新取 `ThreatScanner` primary，无目标回 `IDLE`；进入时给 `MobEffects.STRENGTH` II 400 tick（20 秒）；3b-3 不做正式 `FIND/GO/TAKE/RETURN_WEAPON`，主手有什么用什么；
- `FleeStartState`：扣 `FLEE_COURAGE_PENALTY=0.04`，给 `MobEffects.SPEED` II 200 tick（10 秒），停工作后立即转 `FLEE_RETREAT`；
- `FleeRetreatState`：远离 primary 12 格，最多 400 tick 或目标失效 -> `EXIT_FLEE`；
- `ExitFleeState`：停导航、清 target，回 `IDLE`；
- `CopperGolemAttributesMixin`：原版铜傀儡没有 `ATTACK_DAMAGE`，给 `createAttributes()` 补 base 1.0，否则 `Mob.doHurtTarget` 会抛 `Can't find attribute minecraft:attack_damage`；
- `ThreatScanner.isTargeting` 用 `Brain.checkMemory(ATTACK_TARGET, REGISTERED)` 再取 memory，避免无该 memory 的 `Enemy` 触发 `Unregistered memory fetched`；
- 实测：`IDLE -> ALERT -> COMBAT -> IDLE`（铁剑击杀僵尸约 88 tick）；`ALERT -> FLEE_START -> FLEE_RETREAT -> EXIT_FLEE -> IDLE`（400 tick）；未见异常；
- 3b-3 当时的已知缺口：不做武器搜索/装备/归还，战斗结束后主手武器会被 `DELIVERING` 当货物；`FLEE_PLAY_DEAD` 占位；没有客户端战斗动画；`COMBAT_LEAVE/REENTER` 与 `FLEE_MIN_TICKS` 未使用。后续 3b-4a、3b-4b、3d 与收口已补齐这些项。

### 3b-4a 武器搜索、战斗与归还（已实现）

- `WeaponItems`：剑/斧/镐/锹/锄或带 `DataComponents.TOOL` 的栈都算近战武器；
- `TargetFinder.findWeaponSource`：扫描 32×8 范围内所有箱子（含铜箱），命中优先级为“铜箱优先、再最近”，过滤上锁/阻挡/`visited`/`unreachable`，返回 `Optional<WeaponSource>`；
- `WeaponSource(containerPos, slot, originalStack)`：内存态，复制栈；不持久化，不跨读档恢复；
- `CombatState` 阶段：`FIND_WEAPON -> GO_TO_WEAPON -> TAKE_WEAPON -> APPROACH/ATTACK -> RETURN_WEAPON`；
  - 进入战斗先停排序/拾取，主手已有武器直接跳过找武器；主手无武器则空手战斗；
  - 主手非武器 cargo 走**策略 A**：进入战斗时整组丢在脚下（`pickUpDelay=40`），清空主手并 `clearCarrying()`，3b-4a 不自动恢复；
  - `GO_TO_WEAPON` 用 `AlertPathProbe.canReach` 探测；不可达/超时（400 tick）记入 `unreachable` 并换箱子；
  - 开箱后等 20 tick 取武器；取不到/槽位失效/箱子失效则关闭并重新搜索；
  - `APPROACH` 追到 3 格内且有视线转 `ATTACK`；每 20 tick 调 `doHurtTarget` + `swing(MAIN_HAND)`；目标失效时重选主目标；
  - 无目标时若持有借来的武器转 `RETURN_WEAPON`，否则直接回 `IDLE`；归还优先原槽位，其次空槽；容器失效、无空槽、路径失败或 400 tick 超时则保留主手并写 debug 日志；
  - `FLEE_START` 丢弃主手/副手并清 `weaponSource`，不执行归还；
  - `IdleState` 对持有的借来武器不进入 `DELIVERING`（等后续归还/逃跑策略处理）；
  - `GolemStateBehavior` 暴露 `activeState` 与 `isCombatLocked`（`ALERT/COMBAT/FLEE_*/EXIT_FLEE` 或持有借来武器）；`ToolUseEvents` 在锁定时取消空手右键，避免 `mobInteract` 把主手物品丢给玩家；
- 3b-4a 当时不做：客户端战斗姿势/专用挥动动画、`FLEE_PLAY_DEAD`、跨读档武器来源恢复、把 cargo 收回主手；`currentAttackDamage` 缓存与勇气 lazy 刷新由后续收口实现；
- 实测：`SORTING -> ALERT -> COMBAT -> IDLE`（铁剑箱 + 僵尸；无“归还失败/保留武器”日志）；构建通过。cargo A 与空手右键拦截尚未在游戏内单独验收。

### 3b-4b 客户端战斗姿势与挥动（已实现）

- 状态同步改用自定义 payload：`CombatStatePayload(entityId, stateOrdinal)` 在 `GolemStateMachine.start/transitionTo/stop` 时通过 `PacketDistributor.sendToPlayersTrackingEntity` 发给跟踪玩家；`CombatStateClient` 缓存实体 id → `GolemState`（`IDLE` 时移除），`CopperGolemRendererMixin` 每帧读取并写入 `CombatRenderState`。
- 不把 mod 数据挂到 `CopperGolem` 上：`CopperGolem` 的静态初始化若被 mixin 触碰会在启动期触发 `ExceptionInInitializerError`，因此不新增 `GolemStateSync` 接口或实体数据 serializer；`GolemState` 也不再加客户端同步值。
- 客户端渲染 `CopperGolemModelMixin` 读取 `CombatRenderState`：`COMBAT` 使用主手单臂抬起的战斗姿势，主手 `swingAnimation` 驱动 `sin(progress*PI)` 挥动（覆盖原版关键帧）；`IDLE` 保留副手工具单臂托举；`FLEE_START/FLEE_RETREAT/FLEE_PLAY_DEAD/EXIT_FLEE` 复用副手工具抬起姿势（不新增 `COMBAT_ARMED` 或客户端 `AnimationState`）。
- 3b-4b 当时不做：新的战斗动画定义、命中帧/粒子/音效、把武器搜索/装死逻辑扩展到客户端；`FLEE_PLAY_DEAD` 由 3d 补齐。
- 实测：服务端 `IDLE -> SORTING -> ALERT -> COMBAT`；客户端 payload 无异常，主手战斗姿势可见。构建通过。

### 初步方案收口（3b-5，已实现）

- 勇气运行时模型：新增 `CourageModel`（每傀儡收集输入、缓存结果、版本号）与 `CourageRefreshReason`（`ALERT/FLEE_INTERVAL/HALF_HEALTH/PRIMARY_FINISHABLE/PRIMARY_LOST/DEBUG`）；`CourageService` 维护 `UUID -> CourageModel`，正常路径只读缓存，`refresh` 时才采集；`ALERT`、`FLEE_START`、`FLEE_*` 400 tick、半血/可补刀、主目标丢失、DEBUG 命令为刷新点。
- 调度：新增 `CourageScheduler` 维护每傀儡的逃跑刷新计时、半血/补刀武装状态与主目标 id；`COMBAT` 只在半血跨越 50%（重新 >55% 武装）、主目标进入可补刀区间（`FINISH_HITS=3`）或主目标丢失时刷新；`FLEE_*` 每 400 tick 刷新，并随 `onFleeStart` 重置。
- 击杀成长：`CourageEvents.onLivingDeath` 在击杀者为铜傀儡且目标为敌对生物时调用 `CourageService.addKillGrowth`（普通 1.0、最大生命 >=100 的敌人 2.0；公式与 5.8 一致）；不存 `killCount`，击杀事件不立即扫描威胁。
- 主目标丢失/提升：`CombatState` 失效时先按 `ThreatScanner` primary 取目标，空则从 secondary 中按 `threatValue` 取最高并提升；`PRIMARY_LOST` 刷新后继续战斗；无目标时“持有借来武器 -> RETURN_WEAPON，否则 IDLE”。
- 逃跑阈值：`AlertState` 在 `EXIT_FLEE` 返回时用 `COMBAT_REENTER=-0.45`，否则 `COMBAT_ENTER=-0.55`；`EXIT_FLEE` 在回到 `ALERT` 前检查 `FLEE_MIN_TICKS=100`，不足则继续 `FLEE_RETREAT`；`COMBAT_MIN_ENGAGE_TICKS=60` 限制刚进战斗就因勇气下降逃跑；`FLEE_MAX_TICKS=400` 统计整轮逃跑。
- 雕像往返：`CopperGolemStatueBlockEntityMixin` 在 `createStatue` 后用 `CourageData.CODEC` 写入方块实体 `CUSTOM_DATA` 的 `courage` 键，在 `removeStatue` 返回后解码并 `CourageService.set`；保留 `killGrowth/threatSensitivity/version`。
- 调试：`SortingCommand` 新增 `/bcgs state` 与 `/bcgs force <state>`（需 `debug_logging=true`）；`DebugProbe` 读取 `GolemStateBehavior.ACTIVE_MACHINES`、handler 的 `phase`，并反射调用 `transitionTo`。`attackDamage` 统一走 `GolemStateBehavior.attackDamage` 缓存。
- 已完成 `./gradlew build`；待实机验收：雕像往返与击杀成长、3b-5 的半血/可补刀/主目标丢失/400t 刷新完整场景、3c 粒子/命中帧表现。

### 3b 战斗任务

- `FIND_WEAPON/GO_TO_WEAPON/TAKE_WEAPON/APPROACH/ATTACK/RETURN_WEAPON` 已由 3b-4a 实现；`FIND_TARGET` 简化为 `COMBAT.tick` 内的目标校验/重选，不单独设阶段；
- 3b-4a 已用原版 `doHurtTarget` 结算伤害与耐久；3b-4b 已实现客户端专用战斗姿势/挥动（自定义 payload 同步，不改实体数据）；
- `CourageCollector` 接 `ThreatScanner` + 环境/友军采集；`DefaultCourageCalculator` 接完整 A/B/C；
- 接击杀成长：`LivingDeathEvent` + `killGrowth` 倍率，不存 `killCount`；击杀事件只 invalidate，不扫描；主目标丢失由 `PRIMARY_LOST` 触发一次重算。

### 3c 伤害与表现（基础项已实现）

- `currentAttackDamage` 缓存：`GolemStateBehavior.attackDamage` / `GolemStateMachine.attackDamage` 在状态切换、拿/还/丢武器和攻击后失效；
- 工具伤害差异：沿用 `Mob.doHurtTarget`，按主手物品属性与附魔结算；空手为 1.0；
- 冷却：每 20 tick 一次，命中时主手 `swing`；
- 命中帧：按 `ATTACK_INTERVAL_TICKS=20` 出刀，先 `swing`，延迟 `HIT_DELAY_TICKS=5` tick 后结算 `doHurtTarget`；目标离开范围/失去视线/换目标时取消本次命中；
- 音效：沿用 `doHurtTarget` 的受击/攻击音效；命中时补充 `ParticleTypes.CRIT` 粒子；
- 客户端动画：3b-4b 的 COMBAT 姿态与正弦挥动；
- 仍未做：按武器定制的粒子/音效表。

### 3d 逃跑（已实现）

- 丢弃物品、`FLEE_LOCK`、`RETREAT/PLAY_DEAD`；
- transport 互斥；
- 每次进入 `FLEE_START` 扣 `baseCourage` 0.04，clamp `[-1,1]`；
- 逃跑/装死参数：低血量或撤退无路进 `FLEE_PLAY_DEAD`，100 tick 后威胁仍在接 60 tick `FLEE_RETREAT` 再判定；最多 3 次重选；单轮总上限 400 tick；`EXIT_FLEE` 有威胁回 `ALERT`、无威胁回 `IDLE`。

## 15. 调试命令

```text
/bcgs courage               查看 base / A / B / C / combat / stage / hp / dmg（3b-1 已实现）
/bcgs courage set <value>   设置 base（-1..1，3b-1 已实现）
/bcgs courage add <value>   增减 base（-1..1，3b-1 已实现）
/bcgs state                 查看当前状态（已实现；需 debug_logging=true）
/bcgs force <state>         强制切换状态（已实现；需 debug_logging=true）
```

## 16. 验收

- 剑/斧/镐伤害差异正确；
- 空手也能攻击；
- 战斗时 transport 停止，不搬运；
- 逃跑丢主手/副手，清武器来源；
- 装死不移动、可退出、不变成雕像；
- 雕像往返后 `CourageData` 不变；
- 击杀加勇气走接口，数值变化可观察；
- 日志无异常，客户端无崩溃。

## 17. 当前占位项

| 项 | 当前 |
|---|---|
| `baseCourage` 生成 | 高斯 `N(0, 0.2²)`，clamp `[-0.5, 0.5]`；新个体只会是 `TIMID/STEADY/BRAVE` |
| `combatCourage` 范围 | `[-1.0, 1.0]`，`clamp(A - F(B) + C, -1, 1)` |
| 战斗公式 | A 自身 tanh，B 多敌人 tanh 聚合，C 环境修正 |
| 环境+友军 C | 生物群系/维度 + 天气 + 时间 + 友军（铜傀儡 +0.02、玩家 +0.04、宠物 +0.02，最多 +0.10），clamp `[-0.20, 0.20]`，只在勇气 collect 时读取；未知 modded 群系为 0 |
| 勇气阶段 | 非线性五段：`COLLAPSED/TIMID/STEADY/BRAVE/FEARLESS`，边界 `±0.75/±0.35` |
| 威胁扫描 | 半径 20；`primary` 优先用 `AlertWatcher` 候选，`secondary` 最多 8 个且只收目标是我的敌人；只在勇气 collect 时扫 |
| B 单敌权重 | 伤害 scale 4.0/weight 0.60，reach 0.30，hit 0.25 |
| B 主目标/其他 | 主目标权重 1.0；其他每个乘 `SECONDARY_WEIGHT=0.55` |
| 补刀奖励 | `FINISH_HITS=3.0`、`FINISH_RELIEF=0.50`；主目标血量越低，B 威胁最多降 50%；进入可补刀区间触发一次重算 |
| 主目标丢失 | 每 tick 检查 `primary` 有效性；`PRIMARY_LOST` 刷新一次；有 `secondary` 则提升为新主目标，`primary`/`secondary` 都空则还武器后回 `IDLE` |
| F(B) | `tanh(proximity_p * B_p_eff + SECONDARY_WEIGHT * Σ_{i≠p} proximity_i * B_i)` |
| 血量/伤害/威胁权重 | 占位 |
| 友军 | 只进 C：铜傀儡 +0.02、非旁观玩家 +0.04、玩家宠物 +0.02，合计最多 +0.10；需 `hasLineOfSight`，隔墙不算；宠物用 `OwnableEntity` |
| 击杀成长 | `KILL_GROWTH_PER_KILL=0.08`，个体倍率 `killGrowth=0.75–1.25`，普通敌对 1.0/boss 2.0，不存 `killCount` |
| 逃跑削减 | 每次进入 `FLEE_START` 扣 `CourageData.baseCourage` 0.04，clamp `[-1,1]` |
| 勇气计算时机 | 六个刷新点只采集；`CourageResult` 按需计算/缓存；正常 `COMBAT` 不重扫，主目标丢失例外 |
| 攻击冷却 | 20 tick |
| `PLAY_DEAD` 时长 | 100 tick，结束后接 `RETREAT` 60 tick 再判；禁止连续两次，中间至少一次 `RETREAT` 或 200 tick |
| `PLAY_DEAD` 无敌 | 默认不无敌，挨打立即切 `FLEE_RETREAT`，不重算勇气 |
| 逃跑点 | 12–16 格远离 `primary`；无路转 `PLAY_DEAD`；最长 `FLEE_MAX_TICKS=400`；到点威胁还在最多重选 3 次 |
| `FLEE_LOCK` | 从 `FLEE_START` 到 `EXIT_FLEE`；退出时威胁还在回 `ALERT`，不直接 `IDLE` |
| 丢弃物拾取延迟 | 40 tick，不给 owner、不 `setNeverPickUp` |
| 武器搜索 | 3b-4a：所有箱子，铜箱优先、再最近；`TargetFinder.findWeaponSource` |
| 武器/cargo 策略 | 3b-4a 策略 A：主手非武器 cargo 进入战斗时整组丢脚下、清空主手，不自动恢复；主手已有武器跳过搜索 |
| 战斗归还 | 3b-4a：原槽→空槽；容器失效/无空槽/路径失败/超时保留主手并写 debug 日志；不跨读档 |
| 战斗交互拦截 | 3b-4a：`ToolUseEvents` 在 `isCombatLocked` 时取消空手右键 |
| 3b-4a 实测 | 铁剑箱 + 僵尸：`SORTING -> ALERT -> COMBAT -> IDLE`；cargo A 与右键拦截未单独验收 |
| 耐久 | 3a 正常消耗（`doHurtTarget` 调 `weaponItem.hurtEnemy`） |
| 客户端同步 | 3a/3b-4a 不做；3b-4b 用 `CombatStatePayload` 同步高层状态（仅跟踪玩家的客户端缓存），不把数据挂到实体 |
| 目标选择 | 优先 `primary`；`secondary` 算勇气并在 `primary` 丢失时按 `threatValue` 提升为新的 `primary`；两者皆空 -> 归还/IDLE |
| 玩家 | 永远不是战斗目标；玩家打铜傀儡也不进 `ALERT`/`COMBAT`，原版 `AnimalPanic` 可能单独触发 |
| 逃跑丢弃 | 只丢主手/副手；借来的武器直接丢，不还箱子 |
| 群体协同 | 暂不做 |
| 雕像物品放置组件传递 | 已实现 `CourageData` 写入 `CUSTOM_DATA` 的 `courage` 键，`removeStatue` 后恢复；尚需专门实机验收 |
| 1.0 初步方案收口 | `CourageModel`/`CourageScheduler`/击杀成长/主目标提升/阈值/雕像/调试命令已接入；3c 表现（缓存/冷却/5t 命中帧/工具伤害/音效/命中粒子/客户端挥动）已接入；专门实机验收待补 |
