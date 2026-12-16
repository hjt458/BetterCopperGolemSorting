# Better Copper Golem Sorting

让铜傀儡按**数据包规则表**分拣物品：规则只回答"这是什么类别"，目标箱子由**箱内已有内容**决定。
铜傀儡不会再把东西塞进任意箱子：属于某条策略的箱子只收该策略接受的物品，而空箱与混装箱
属于"未分类"，什么都能放——所以正常使用中傀儡几乎不会出现"放不进去、一直拿在手上"的情况。

适用版本：Minecraft 26.3 / NeoForge 26.3.0.76（Java 25）。当前发布版本 **1.0.0**。

## 行为总览

铜傀儡仍然从铜箱（`#minecraft:copper_chests`）取货，这一段完全走原版逻辑。区别在"放货"：

1. 手持物品按规则表匹配第一条规则 `R`（`priority` 降序，同优先级按规则 id 字典序）。
2. 遍历周围容器（7×7 区块内已加载的方块实体容器），**铜箱永远不作为投放目标**。
3. 先解析**每个容器自己的策略**（见下）：容器内容全部落在某条规则 `S` 的槽位范围里 → 该箱归 `S`；
   空箱、或内容没有任何一条规则能整体覆盖 → **未分类**。
4. 归 `S` 的箱子只接受 `S` 接受的物品（混进别的类别就整箱跳过，不会被"污染"）；未分类的箱子接受任何物品。
5. 箱内必须有空间：`R.slots` 范围内存在空槽，或存在同类且未达 `max_per_slot` 的堆叠。
6. 选箱顺序：**已有策略且接受该物品的箱（最近）→ 未分类箱（空或混装，最近）**；都没有才走 `R.fallback`。
7. 到达后（第 60 tick）会再判一次，防止这期间箱子被别人塞了别的东西。
8. 落槽采用 `merge_first`：先补满同类堆叠（不超过 `max_per_slot`），再找第一个空槽。

关键点是**空箱没有策略**：谁第一个放进去，这只箱子就归那个策略，之后只接受同一策略的物品
（放进去的物品不属于任何规则时，它保持未分类，继续接受任何东西）。
玩家不需要事先给箱子贴标签，把第一件东西放进去即可；已经被玩家混装的箱子同样算"未分类"，
所以傀儡照样能用，不会像旧版那样把混装箱当成禁区。

`protect_strategy_containers = true` 时傀儡只填"已经属于某条策略"的箱子，空箱与混装箱一律不用——
这样在玩家手动播过种之前什么都分不了，一般只在调试时开。

没有被任何规则匹配的物品由全局配置 `unmatched_items` 决定：`vanilla`（默认，完全按原版走，即放进空箱或已有同类物品的箱子）、`keep`（拿着不动）、`drop`（就地丢下）。

`fallback: return_to_source` 时，找不到合法目标就把物品送回**它取货的那只铜箱**（这只箱子的位置在取货那一刻就记下了）；
来源箱被拆或已被塞满，则退回最近的有空间铜箱。送回成功后，同一只傀儡在 `return_block_ticks`（默认 6000 tick = 5 分钟）
内不会再去铜箱拿起同种物品——否则就是"拿起来→找不到目标→送回去→再拿起来"的死循环。

### 捡地上的掉落物（低优先级兜底）

铜傀儡原本`canPickUpLoot = false`，只做箱到箱的搬运。本 mod 给它加了一层**兜底拾取**，但只在
**完全没活干**的时候才会发生：搬运行为找不到目标时会写 `TRANSPORT_ITEMS_COOLDOWN_TICKS` 冷却记忆
（140 tick），新行为就挂在这个记忆存在的窗口里（IDLE 优先级 2，原版闲逛被顺延到 3），
所以**铜箱里有货、或者存在能收的箱子时，它绝不会跑去捡地上的东西**。

- 只捡「已经落地够久」的：`ground_item_min_age_ticks`，默认 1200 tick（60 秒）；
  掉落物最多存在 6000 tick（5 分钟）就消失，所以这个值不应超过 6000。
- 默认只捡「有策略匹配 **且** 当前真的有箱子能收」的物品（`ground_item_only_sortable`），
  避免捡起来却放不下、退化成抱着物品发呆。
- 拾取上限 16（与开箱取货一致），并给对方打 `setGuaranteedDrop`，死亡/被剪不会掉一地。
- 手里已经有东西时不会再去捡。

### 副手工具的单手姿态（客户端）

铜傀儡的主手仍然是搬运货物的槽位，副手可以放工具或其它物品。原版只要任意一只手有物品，就会播放
`COPPER_GOLEM_WALK_ITEM` 并把**双臂**抬成抱箱姿势；本 mod 在客户端把“主手空、副手有物品、且处于
`IDLE`”的情况改成单手托举：只抬起副手臂，主手臂继续按走路摆动。

- 纯表现，不改变 AI、transport、掉落或物品使用；副手工具不会因此获得挖掘/攻击能力。
- 只在 `IDLE` 生效；取货/放货的交互动画仍走原版双手姿势，避免 `translateToHand` 的交互缩放错位。
- 主手有物品时仍保持原版双手抱——主手是 transport 的货物缓冲，刻意不做单手化。
- 给副手物品：`/item replace entity @e[type=copper_golem,limit=1] weapon.offhand with minecraft:iron_pickaxe`。

### 勇气与战斗（初步方案）

除分拣外，铜傀儡现在有持久化的“勇气值”和一套独立状态机（`IDLE/SORTING/PICKUP/DELIVERING/ALERT/COMBAT/FLEE_START/FLEE_RETREAT/FLEE_PLAY_DEAD/EXIT_FLEE`）：

- 勇气 `combat = clamp(A - F(B) + C, -1, 1)`：`A` 看自身血量与力量，`B` 看当前目标为自己且能到达的敌人，`C` 看维度/群系、天气、时间与附近友军；结果分五档（`COLLAPSED/TIMID/STEADY/BRAVE/FEARLESS`）。
- 发现可到达的敌人后先 `ALERT`，再按勇气和阈值进入 `COMBAT` 或 `FLEE_START`。战斗会找箱子里的剑/斧/镐/锹/锄，开箱取到主手后追击并每 20 tick 攻击一次；无目标时把借来的武器还回原箱（优先原槽位，其次空槽）。
- 进战斗时主手原有的非武器货物会丢在脚下，不自动收回；逃跑时主手/副手都会被丢下，之后不再执行还武器。装死 100 tick，可在挨打时打断为撤退；单轮逃跑总上限 400 tick。
- 勇气在 `ALERT`、逃跑周期、半血/可补刀、主目标丢失和击杀时惰性刷新；击杀成长存的是个体倍率 `killGrowth`，不记录击杀数。铜傀儡变成雕像再恢复时，`CourageData` 通过雕像方块实体的 `CUSTOM_DATA` 完整往返。
- `debug_logging = true` 时可用 `/bcgs state` 查看当前状态，用 `/bcgs force <state>` 强制切换；`/bcgs courage` 可查看/设置勇气。战斗细节与已实现范围见 `docs/design/combat-state.md`。

## 规则文件

放在数据包里：`data/<命名空间>/copper_golem_sorting/rules/<任意名>.json`，改完 `/reload` 立即生效。
一个文件可以是单个规则对象，也可以是规则对象数组。

```json
{
  "priority": 100,
  "match": { "tag": "c:gems" },
  "slots": { "from": 0, "to": 26 },
  "max_per_slot": 16,
  "fallback": "keep"
}
```

| 字段 | 必填 | 说明 |
| --- | --- | --- |
| `priority` | 否 | 整数，默认 `0`。越大越先匹配；同优先级按规则 id 字典序，保证确定性。 |
| `match.item` / `match.items` | 三者其一 | 物品 id（单个）或 id 数组。 |
| `match.tag` | 三者其一 | 物品标签，如 `c:gems`、`minecraft:planks`。可与 `item` 同时写（取并集）。 |
| `match.creative_tab` | 三者其一 | 创造模式物品栏分类 id，如 `minecraft:building_blocks`。原版物品直接复用玩家在创造栏里看到的归类。 |
| `slots.from` / `slots.to` | 否 | 允许使用的槽位闭区间，默认 `0..255`（实际按容器大小截断）。 |
| `max_per_slot` | 否 | 每格最多放多少个，默认 `64`；与物品自身堆叠上限取小值。 |
| `fallback` | 否 | 找不到目标时：`keep`（默认，继续拿着）、`drop`（就地丢下）、`return_to_source`（送回**来源铜箱**；来源箱拆了或塞满了就退回最近的有空间铜箱，送回后该物品在 `return_block_ticks` 内不会被再拿起）。 |

规则校验很严格：物品 id 不存在、`slots` 区间非法、`match` 为空都会在加载时抛错，
该文件被跳过并在日志里留下 `Skipping copper golem sorting rule file ...`，不会影响其它规则。
旧版的 `destination` 字段已经删除：写了会直接报错，箱子类型不再参与匹配。

## 默认规则：创造模式物品栏分类

随 mod 自带 `creative_tabs.json`，把原版创造栏的 10 个分类直接变成 10 条规则
（`building_blocks`、`colored_blocks`、`natural_blocks`、`functional_blocks`、`redstone_blocks`、
`tools_and_utilities`、`combat`、`food_and_drinks`、`ingredients`、`spawn_eggs`）。
也就是说：**方块的箱子只收方块，工具的箱子只收工具，食物的箱子只收食物**，开箱即用。

不在这些分类里的物品（比如命令方块、屏障这类只在搜索里出现的）走 `unmatched_items`，默认落回原版行为。

### 模组新增的物品栏分类（自动纳入）

装**其它带创造标签页的 mod**时，不需要手写规则：加载规则时会把「还没有被任何显式规则提到过」的
模组标签页自动补成策略（`auto_modded_tabs = true`，默认开）。例如同时装一个自定义了
`<modid>:main` 页的 mod，策略会多出对应的一条，id 形如：

```
bettercoppergolemsorting:copper_golem_sorting/auto/<modid>/main
```

自动规则的性质：

- `priority = -1`，永远排在显式规则之后——所以「既在原版分类页、又在模组页」的物品仍然按显式规则放置，模组页那条只出现在 `/bettercoppergolemsorting strategies` 里（标 `(auto)`）。
- 只对 `minecraft` 命名空间以外的页生效，且只认 `CreativeModeTab.Type.CATEGORY`，原版 `op_blocks`、`search`、`hotbar` 不会生成策略。
- 你一旦自己写了一条 `match.creative_tab: <同一个 tab id>` 的规则，自动规则就不再为它生成。
- 想整体关掉：`auto_modded_tabs = false`。

想自己写规则时，按标签分类更直观：

```json
[
  { "priority": 50, "match": { "tag": "minecraft:logs" }, "slots": { "from": 0, "to": 8 } },
  { "priority": 50, "match": { "tag": "c:ores" } }
]
```

按单个物品、并指定找不到就送回来源箱：

```json
{ "priority": 20, "match": { "item": "minecraft:emerald" }, "fallback": "return_to_source" }
```

## 策略匹配查询

一个物品可能同时属于多条策略（两个模组分类都收了它、或者标签规则和分类规则重叠）；
一个容器则按**它的全部内容**整体匹配，所以"这个箱子属于哪条策略"与"这件物品属于哪条策略"是两个查询。

**游戏内**（需要作弊/管理员权限）：

```
/bettercoppergolemsorting strategies                    # 查主手物品
/bettercoppergolemsorting strategies minecraft:bread    # 查指定物品
/bettercoppergolemsorting strategies block 2 200 0      # 查某个容器属于哪条策略
```

命令名就是 mod id，打起来太长，所以同时注册了短别名 **`/bcgs`**，三个子命令完全等价：

```
/bcgs strategies
/bcgs strategies minecraft:bread
/bcgs strategies block 2 200 0
/bcgs courage
/bcgs courage set 0.5
/bcgs courage add -0.2
```

物品查询的输出示例（手里拿着一把铁镐，测试数据包里另有一条针对铁镐的规则）：

```
Iron Pickaxe -> 2 strategies
  bettercoppergolemsorting:copper_golem_sorting/rules/overlap_test.json_0 (priority 10)  (used for placement)
  bettercoppergolemsorting:copper_golem_sorting/rules/creative_tabs.json_5 (priority 0)
```

容器查询的输出示例：

```
BlockPos{x=2, y=200, z=0} -> bettercoppergolemsorting:copper_golem_sorting/rules/creative_tabs.json_7 (priority 0)  (used for placement)
BlockPos{x=6, y=200, z=0} is unclassified -> accepts anything (0 non-empty slot(s))
```

没有任何规则命中时会提示 `matches no strategy (unmatched_items applies)`；
容器查询遇到空箱或混装箱会显示 `is unclassified -> accepts anything`。

**代码里**：

```java
List<Identifier> ids = StrategyMatcher.matchingStrategyIds(stack);   // 物品命中的策略 id 数组
List<SortingRule> rules = StrategyMatcher.matchingRules(stack);      // 物品命中的完整规则
Optional<SortingRule> primary = StrategyMatcher.primary(stack);      // 放置实际用的那一条

Optional<SortingRule> strategy = StrategyMatcher.containerStrategy(container); // 容器当前策略，空 = 未分类
List<Identifier> containerIds = StrategyMatcher.matchingStrategyIds(container);
List<SortingRule> all = StrategyMatcher.matchingRules(List.of(stackA, stackB)); // 一组物品的公共策略
```

底层分别是 `RuleSet.findAll(ItemStack)` 与 `RuleSet.findAllMatchingAll(List<ItemStack>)`；
放置用 `find(...)`，容器的策略解析统一走 `StrategyResolver`（与放置判定同一份实现，结果不会打架）。

## 配置

`config/bettercoppergolemsorting-local.toml`（26.3 的 `ModConfig.Type.LOCAL`，双端共用的本地配置）：

```toml
enabled = true
unmatched_items = "VANILLA"            # VANILLA | KEEP | DROP
protect_strategy_containers = false    # true = 只填已属于某条策略的容器，空箱/混装箱一律不用
auto_modded_tabs = true                # 其它 mod 的创造标签页自动变成策略（priority -1）
return_block_ticks = 6000              # 送回来源箱后，同一物品多少 tick 内不再被拿（6000 = 5 分钟）
debug_logging = false

[ground_pickup]
pickup_ground_items = true             # 没活干时去捡地上的掉落物
ground_item_min_age_ticks = 1200       # 落地多久才捡（1200 = 60 秒；掉落物 6000 tick 后消失）
ground_item_search_radius = 24         # 搜索半径（格）
ground_item_only_sortable = true       # 只捡「有策略且有箱子能收」的，避免抱着放不下
```

`enabled = false` 时整个 mod 完全透明，铜傀儡行为与未安装时一致。

> 0.5.0 起删除了 `use_empty_chests`：空箱不再是一个独立开关，它与混装箱同属"未分类"，
> 默认接受任何物品。想恢复旧版 `use_empty_chests = false` 的严格行为，请改用
> `protect_strategy_containers = true`。旧配置文件里残留的 `use_empty_chests` 会被当作未知键忽略。

## 已知限制

- 目标必须是**方块实体容器**（箱子系、木桶、漏斗、熔炉等）；单纯靠 `ChestBlock` 的方块若没有方块实体则不可用。
- 依赖对 `TransportItemsBetweenContainers` 的 Mixin 注入；与其它同时改写这些方法的 mod 可能冲突。
- 送回记录只存在内存里（按傀儡 UUID，最多 256 只）：服务器重启或傀儡被重新生成后遗忘来源箱。
- 送回冷却按「傀儡 + 物品」计，不区分是哪个铜箱；`return_block_ticks` 调得太小会出现拿—送—再拿的循环。
- 创造分类索引在首次使用时按当前服务器构建，`/reload` 会重建；运行中新增分类的 mod 需要重载或重进世界。
- 地面拾取只在搬运冷却窗口里发生，所以「有整理工作」时地上的物品会一直被忽略，直到活干完。
- 地面拾取不区分物品来源：玩家刚丢下的东西只要躺够 `ground_item_min_age_ticks` 也会被捡走。

## 构建

```bash
./gradlew build
```

产物在 `build/libs/BetterCopperGolemSorting-<version>.jar`。

## 开发环境运行

```bash
./gradlew build        # 编译 + 打包
./gradlew runServer    # 无头服务端，游戏目录 run/
./gradlew runClient    # 开发客户端（单机进世界测行为用这个）
```

### 本机特例：`downloadAssets` 被拒

这台机器上 ModDevGradle 用来跑 NeoForm 资源下载器的 JDK 无法写入工程目录，
`runClient` 会以
`java.nio.file.AccessDeniedException: build\moddev\minecraft_assets.properties`
失败。资源本身已经在 `D:\GradleHome\caches\neoformruntime\assets`（同一个 26.3
资源索引 34），所以 `build.gradle` 里加了 `seedAssetProperties`：
把 `tools/minecraft_assets.properties` 复制成 `build/moddev/minecraft_assets.properties`，
然后跳过 `downloadAssets`。换 `minecraft_version` 时要同步改这个种子文件的
`asset_index`，或者删掉它让真正的下载器跑一次。

### 验证步骤（需要玩家在场）

服务端没有玩家时实体不会被 tick（实测：鸡的 `Age` 十秒不增长，铜傀儡原地不动），
所以**行为验证必须在客户端单人世界里做**：

1. 启动 `runClient`，进一个创造世界；
2. 日志出现 `Loaded 10 copper golem sorting rule(s)`（`run/logs/latest.log`）；
3. 摆一个**铜箱子**（源），往里塞若干方块（如石砖、橡木板）和若干工具（如铁镐）；
4. 附近放一个**空木箱**；
5. `/summon minecraft:copper_golem`，等它搬运；
6. 预期：方块类物品进空箱；随后工具类物品**不会**进这只已经装了方块的箱子，而是等新空箱；
7. 再放一个空木箱，工具进新箱，两箱各自只装同一大类的物品。

打开 `debug_logging` 后日志会打印每次选箱：

```
Rule ...creative_tabs.json_0 -> container at BlockPos{x=6, y=200, z=0} (empty)
Skipping container at BlockPos{x=-4, y=200, z=0}: it holds items outside rule ...creative_tabs.json_2
```

## 验收记录

v0.1.0 / v0.2.0（Minecraft 26.3 / NeoForge 26.3.0.76）在创造世界 y=200 平台上实测，全部通过：

| 场景 | 预期 | 实测日志 |
| --- | --- | --- |
| 钻石 → 空木箱 | 进最近空箱，单格 16 | `Rule ...demo.json_0 -> container at BlockPos{x=6, y=200, z=0} (empty)` |
| 脏箱（64 铁） | 整箱跳过 | `Skipping container at BlockPos{x=-4, y=200, z=0}: it holds items outside rule` |
| 绿宝石 → 新空箱 | 放下而非攥着 | `/data get` 确认 16 个绿宝石进箱 |
| 红石（无规则） | 落回原版进空箱 | `(0,200,5)` 里 `{count:16, id:"minecraft:redstone"}` |
| `/reload` 热重载 | 改文件后立即生效 | `Loaded 3 copper golem sorting rule(s)` |
| 放完收手 | 手上不留东西 | `Found no elements matching HandItems` |

Phase 2（`fallback: return_to_source`）：

| 场景 | 预期 | 实测日志 |
| --- | --- | --- |
| 金锭 → 附近无接收箱 | 原路送回**来源铜箱** | `No destination for minecraft:gold_ingot; returning it to copper chest at BlockPos{x=2, y=200, z=0} (source chest)` |
| 送回冷却（`return_block_ticks = 6000`） | 5 分钟内不再被拿起 | 该条日志 50 秒内只出现 1 次 |
| 冷却调小（`= 100`）后会重来 | 冷却到期即恢复取货 | 18:56:44 / 18:57:04 / 18:57:22 连续三次同样日志 |

策略查询命令：

| 场景 | 预期 | 实测 |
| --- | --- | --- |
| 手持铁镐 + 一条针对铁镐的测试规则 | 返回 2 条策略，高优先级标 `(used for placement)` | `Iron Pickaxe -> 2 strategies`，`overlap_test.json_0 (priority 10)` 在前 |
| `/bettercoppergolemsorting strategies minecraft:bread` | 只命中食物分类 | `Bread -> 1 strategy`，`creative_tabs.json_7 (priority 0)` |
| `/bettercoppergolemsorting strategies minecraft:command_block` | 不被任何策略收 | `Command Block matches no strategy (unmatched_items applies)` |

模组标签页自动纳入（`auto_modded_tabs`，用 ProgrammableFurnace 1.0.0.0 实测）：

| 场景 | 预期 | 实测 |
| --- | --- | --- |
| 只装本 mod | 10 条规则，不生成自动规则 | `Loaded 10 copper golem sorting rule(s)` |
| 加装带 `programmablefurnace:main` 页的 mod | 多出 1 条自动策略 | `Auto-added 1 from modded creative tabs (11 total)` |
| 只在该模组页里的物品（空白文件） | 1 条策略且标 `(auto)` | `Blank File -> 1 strategy`，`.../auto/programmablefurnace/main (priority -1)` |
| 同时也在 `building_blocks` 的物品（熔炉方块） | 2 条，显式规则负责放置 | `Programmable Furnace -> 2 strategies`，`creative_tabs.json_0 (priority 0) (used for placement)` 在前 |
| `auto_modded_tabs = false` | 回到 10 条 | `Loaded 10 copper golem sorting rule(s)`，无 `Auto-added` |

内容决定策略 + 未分类全匹配（v0.5.0）：

| 场景 | 预期 | 实测 |
| --- | --- | --- |
| `strategies block 0 200 3`（单格铁镐） | 报出 tools 策略 | `creative_tabs.json_5 (priority 0)  (used for placement)` |
| 混装箱（石砖 8 + 面包 8） | 判为未分类、接受任意物品 | `0, 200, 9 is unclassified -> accepts anything (2 non-empty slot(s))` |
| 面包放进铜箱 | 未分类箱也接（旧版会整箱跳过） | 混装箱面包 8 → 24，铜箱清空 |
| 石砖放进铜箱 | 只进同策略（building）箱，工具箱拒收 | 工具箱仍 `{count:1, iron_pickaxe}`，building 箱 16 → 32 |
| `protect_strategy_containers = true` | 未分类箱被跳过、傀儡继续持有 | 混装箱面包仍 24 未变，铜箱清空 |

地面拾取（v0.6.0，y=250 平台；铜箱空、有无策略箱与食物箱）：

| 场景 | 预期 | 实测 |
| --- | --- | --- |
| `/summon item ... {Age:2000s}` 面包 8 | 捡起并分拣进食物箱 | 食物箱 8 → 16，地面物品消失 |
| 刚丢下的面包（Age 523） | 不到 60 秒不捡 | 20 秒后仍在原地，`Age: 523s`，位置 `(2.5, 250, 6.5)` |
| 同一件物品等到 Age > 1200 | 到点即捡 | 食物箱 16 → 20 |
| 铜箱有 64 石砖、有目标箱（正在分拣） | 只整理、不捡地上的 | 8 秒后 `execute if entity @e[type=item,...]` 仍报 `STILL_ON_GROUND` |

### 一个必须知道的语义边界

规则是「一个箱子只服务一种策略」，箱子内容必须整体命中同一条规则的 `match`。
因此**物品类别数多于可用箱子数时，多出来的物品会被拿在手里**（日志
`matched but no destination container with room is nearby; the golem keeps holding it`），
每 140 tick 重试一次。这是「混合内容整箱跳过」的必然结果，不是 bug。
多放几个空箱，或者把那类物品的单条规则改成 `return_to_source`，就能收场。

## 3a 状态机骨架（已实现）

- 分支 `26.3-feature-state-machine` 从 `26.3-main` 拉出；新增 `state/` 包，把 transport 与地面拾取从 IDLE 行为列表移到 `GolemStateBehavior` 手动驱动。
- 状态：`IDLE`、`SORTING`、`PICKUP`、`DELIVERING`；`ALERT`/`COMBAT`/`FLEE_*` 由后续阶段接入（3a 时为空壳/占位）。
- `IDLE` 在 priority 0；`SORTING` 优先于 `PICKUP`；`SORTING`/`PICKUP` 分别 600/200 tick 超时，失败/超时会设 140 tick `TRANSPORT_ITEMS_COOLDOWN_TICKS`，避免永久卡死。
- `PICKUP` 捡到物品、`SORTING` 停止时主手仍有物品，都会进入 `DELIVERING`；`DELIVERING` 只在主手为空时回 `IDLE`，600 tick 仍找不到容器就丢下物品，并记录 thrower 避免自己立刻捡回。
- `SortingConfig.debug_logging` 打开时输出状态迁移日志；完整设计见 [combat-state.md](docs/design/combat-state.md)。

## 3b-1 勇气基础（已实现）

- 新增 `courage/` 包与 NeoForge attachment；每个铜傀儡独立保存 `baseCourage`、`killGrowth`、`threatSensitivity`。
- 出生 `baseCourage = clamp(N(0, 0.2²), -0.5, 0.5)`；自身 `A` 已按血量 + 当前攻击力计算。
- `/bcgs courage` 查看最近 16 格铜傀儡的 `base/A/B/C/combat/stage/hp/dmg`；`set <v>`/`add <v>` 直接改持久 `baseCourage`（范围 -1..1）。

## 3b-2 威胁/环境与 ALERT（已实现）

- `B` 由 `ThreatScanner` 采集：主目标优先 `alertCandidate`，否则 Brain `ATTACK_TARGET`/`getTarget`；其他敌人只收目标为铜傀儡的 `Enemy`，最多 8 个。
- `C` 由 `EnvironmentCourage` 计算：维度/生物群系、天气、时间、16 格内友军；友军只加环境项，不进 `A`。
- `AlertWatcher`：外层 32 格/200 tick（候选仍须在 20 格内）、内层 20 格/20 tick，只对能寻路到铜傀儡的 `Enemy` 报警；被 `Enemy` 攻击立即报警，玩家攻击不算。`ALERT` 期间停分拣/拾取，威胁消失回 `returnState`。
- 设计见 [combat-state.md](docs/design/combat-state.md) §3.1/§5/§7；3b-2 本身不接战斗/逃跑。

## 3b-3 最小战斗/逃跑（已实现）

- `ALERT` 找到 candidate 后按 `combatCourage` 分支：`>= -0.55` 进 `COMBAT`，否则 `FLEE_START`。
- `COMBAT` 锁 `combatTarget`，近战距离 + 视线内每 20 tick `doHurtTarget`，目标失效回 `IDLE`；进入时获得 **力量 II 20 秒**。
- `FLEE_START` 扣 0.04 勇气并获得 **迅捷 II 10 秒**，随后转 `FLEE_RETREAT`；远离 12 格，400 tick 或目标失效 -> `EXIT_FLEE` -> `IDLE`。`FLEE_PLAY_DEAD` 仍占位。
- 补 `CopperGolemAttributesMixin` 给铜傀儡 `ATTACK_DAMAGE=1.0`（原版没有该属性，`doHurtTarget` 会崩）；`ThreatScanner` 取 `ATTACK_TARGET` 前先 `checkMemory`。
- 3b-3 不做武器搜索/装备/归还，战斗结束后主手武器会被 `DELIVERING` 当货物；客户端战斗动画待后续。

## 3b-4a 武器搜索、战斗与归还（已实现）

- `WeaponItems` 识别剑/斧/镐/锹/锄/`DataComponents.TOOL`；`TargetFinder.findWeaponSource` 扫描 32×8 内所有箱子（铜箱优先、再最近）。
- `COMBAT` 阶段：找武器 -> 走过去 -> 开箱 20 tick 取武器 -> 靠近/每 20 tick 攻击 -> 无目标时归还；没有武器就空手战斗。
- 主手原非武器 cargo 按策略 A 进入战斗时整组丢脚下，清空主手，不自动收回。
- 归还优先原槽、其次空槽；容器没了/没空槽/路径失败/超时保留在主手并写 debug 日志。
- `IdleState` 不把借来的武器送进 `DELIVERING`；`FLEE_START` 丢弃主手/副手并清 `WeaponSource`；`ToolUseEvents` 在战斗锁定期间拦截空手右键。
- 实测：铁剑箱 + 僵尸 `SORTING -> ALERT -> COMBAT -> IDLE`；cargo A 与空手右键拦截尚未单独验收。客户端专用战斗姿势/动画、`FLEE_PLAY_DEAD` 待后续。

## 3b-4b 客户端战斗姿势与同步（已实现）

- 状态同步用自定义 `CombatStatePayload`，由状态机在进入/切换/停止时发给跟踪玩家；客户端 `CombatStateClient` 缓存实体状态，渲染器读取后驱动模型。不把 mod 数据挂到 `CopperGolem`（会触发启动期静态初始化失败）。
- `COMBAT` 显示主手单臂战斗姿势，攻击时用主手 `swingAnimation` 的正弦进度做专用挥动；`IDLE` 仍显示副手工具单臂托举；`FLEE_START/FLEE_RETREAT/FLEE_PLAY_DEAD/EXIT_FLEE` 复用副手工具抬起姿势。
- 实测 `SORTING -> ALERT -> COMBAT`，客户端无异常；装死、命中粒子/音效仍待后续。

## 3d 逃跑与装死（已实现）

- `FLEE_START` 后低血量（≤25%）进 `FLEE_PLAY_DEAD`，否则进 `FLEE_RETREAT`；装死 100 tick、不无敌、不掉头不移动，挨打立即转 `FLEE_RETREAT`；`FLEE_RETREAT` 从 8 个方向选 12–16 格可达点，最多 3 次重选，最长 400 tick，威胁消失或超时进 `EXIT_FLEE`。
- `EXIT_FLEE` 退出时仍有威胁回 `ALERT`，无威胁回 `IDLE`；`AlertState` 不再把 `EXIT_FLEE` 记为返回状态。
- 实测 `ALERT -> FLEE_START -> FLEE_PLAY_DEAD -> FLEE_RETREAT`（60 tick 后或威胁消失）并回 `IDLE`，无异常。

## 开发与发布分支

- 版本主线：`<mc_version>-main`，当前为 `26.3-main`；**只有这些版本主线可以发布**。
- 新功能：从对应版本主线拉 `<mc_version>-feature-<slug>`（例如 `26.3-feature-one-hand-tool`），验证后再合并回版本主线。
- 新 Minecraft 版本：从上一版本主线新建 `<new_version>-main`，旧版本主线保留，不把不同 MC 版本混在同一条主线。
- 旧 `main` 不再接收功能或发布，只保留历史。

## 许可证

MIT，见 [LICENSE](LICENSE)；构建元数据里的 `mod_license = MIT`（`gradle.properties`）与之一致。

## 链接

- 源码：<https://github.com/hjt458/BetterCopperGolemSorting>
- 发布：<https://github.com/hjt458/BetterCopperGolemSorting/releases/tag/v1.0.0>
- 图标：`src/main/resources/logo.png`（游戏内截图，`neoforge.mods.toml` 的 `iconFile`）
