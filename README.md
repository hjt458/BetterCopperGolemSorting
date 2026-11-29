# Copper Golem Sorting Plus

让铜傀儡按**数据包规则表**分拣物品：规则只回答"这是什么类别"，目标箱子由**箱内已有内容**决定。
铜傀儡不会再把东西塞进任意箱子，而是找内容全部属于同一策略的箱子，优先补进已有同类物品的箱子，其次才用空箱。

适用版本：Minecraft 26.3 / NeoForge 26.3.0.76（Java 25）。

## 行为总览

铜傀儡仍然从铜箱（`#minecraft:copper_chests`）取货，这一段完全走原版逻辑。区别在"放货"：

1. 手持物品按规则表匹配第一条规则 `R`（`priority` 降序，同优先级按规则 id 字典序）。
2. 遍历周围容器（7×7 区块内已加载的方块实体容器），**铜箱永远不作为投放目标**。
3. 箱内每个非空槽的物品都必须能被 `R.match` 接受；只要混了一类别的物品，整箱跳过，不会被"污染"。
4. 箱内必须有空间：`R.slots` 范围内存在空槽，或存在同类且未达 `max_per_slot` 的堆叠。
5. 选箱顺序：**同策略箱（最近）→ 空箱（最近）**；都没有才走 `R.fallback`。
6. 到达后（第 60 tick）会再判一次，防止这期间箱子被别人塞了别的东西。
7. 落槽采用 `merge_first`：先补满同类堆叠（不超过 `max_per_slot`），再找第一个空槽。

关键点是**空箱没有策略**：谁第一个放进去，这只箱子就归那个策略，之后只接受同一策略的物品。
所以玩家不需要事先给箱子贴标签，只要把第一件东西放进去（或者让傀儡放）即可。

`use_empty_chests = false` 时傀儡只填"已经有同类策略内容"的箱子，空箱一律不用——
这样在玩家手动播过种之前什么都分不了，一般只在调试时关。

没有被任何规则匹配的物品由全局配置 `unmatched_items` 决定：`vanilla`（默认，完全按原版走，即放进空箱或已有同类物品的箱子）、`keep`（拿着不动）、`drop`（就地丢下）。

`fallback: return_to_source` 时，找不到合法目标就把物品送回**它取货的那只铜箱**（这只箱子的位置在取货那一刻就记下了）；
来源箱被拆或已被塞满，则退回最近的有空间铜箱。送回成功后，同一只傀儡在 `return_block_ticks`（默认 6000 tick = 5 分钟）
内不会再去铜箱拿起同种物品——否则就是"拿起来→找不到目标→送回去→再拿起来"的死循环。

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
golemsortingplus:copper_golem_sorting/auto/<modid>/main
```

自动规则的性质：

- `priority = -1`，永远排在显式规则之后——所以「既在原版分类页、又在模组页」的物品仍然按显式规则放置，模组页那条只出现在 `/golemsortingplus strategies` 里（标 `(auto)`）。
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

一个物品可能同时属于多条策略（两个模组分类都收了它、或者标签规则和分类规则重叠）。
查询入口有两个，返回的都是**按优先级排好序的策略 id**：

**游戏内**（需要作弊/管理员权限）：

```
/golemsortingplus strategies              # 查主手物品
/golemsortingplus strategies minecraft:bread
```

输出示例（手里拿着一把铁镐，测试数据包里另有一条针对铁镐的规则）：

```
Iron Pickaxe -> 2 strategies
  golemsortingplus:copper_golem_sorting/rules/overlap_test.json_0 (priority 10)  (used for placement)
  golemsortingplus:copper_golem_sorting/rules/creative_tabs.json_5 (priority 0)
```

没有任何规则命中时会提示 `matches no strategy (unmatched_items applies)`。

**代码里**：

```java
List<Identifier> ids = StrategyMatcher.matchingStrategyIds(stack); // 策略 id 数组
List<SortingRule> rules = StrategyMatcher.matchingRules(stack);    // 完整规则对象
SortingRule primary = StrategyMatcher.primary(stack);              // 放置实际用的那一条
```

底层是 `RuleSet.findAll(ItemStack)`；`RuleSet.find(...)`（放置用）就是它的第一条。

注意：**放置目前仍只用优先级最高的那一条规则**，多出来的策略只用于查询和调试。
让“箱子内容匹配任意一条策略就算同类”是下一步的事，涉及 `TargetFinder` 和
`matchesLeavingItemsRequirement` 的判定。

## 配置

`config/golemsortingplus-local.toml`（26.3 的 `ModConfig.Type.LOCAL`，双端共用的本地配置）：

```toml
enabled = true
unmatched_items = "VANILLA"   # VANILLA | KEEP | DROP
use_empty_chests = true       # 空箱作为通用箱，接受第一个放进去的策略
auto_modded_tabs = true       # 其它 mod 的创造标签页自动变成策略（priority -1）
return_block_ticks = 6000     # 送回来源箱后，同一物品多少 tick 内不再被拿（6000 = 5 分钟）
debug_logging = false
```

`enabled = false` 时整个 mod 完全透明，铜傀儡行为与未安装时一致。

## 已知限制

- 目标必须是**方块实体容器**（箱子系、木桶、漏斗、熔炉等）；单纯靠 `ChestBlock` 的方块若没有方块实体则不可用。
- 依赖对 `TransportItemsBetweenContainers` 的 Mixin 注入；与其它同时改写这些方法的 mod 可能冲突。
- 送回记录只存在内存里（按傀儡 UUID，最多 256 只）：服务器重启或傀儡被重新生成后遗忘来源箱。
- 送回冷却按「傀儡 + 物品」计，不区分是哪个铜箱；`return_block_ticks` 调得太小会出现拿—送—再拿的循环。
- 创造分类索引在首次使用时按当前服务器构建，`/reload` 会重建；运行中新增分类的 mod 需要重载或重进世界。

## 构建

```bash
./gradlew build
```

产物在 `build/libs/CopperGolemSortingPlus-<version>.jar`。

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
| `/golemsortingplus strategies minecraft:bread` | 只命中食物分类 | `Bread -> 1 strategy`，`creative_tabs.json_7 (priority 0)` |
| `/golemsortingplus strategies minecraft:command_block` | 不被任何策略收 | `Command Block matches no strategy (unmatched_items applies)` |

模组标签页自动纳入（`auto_modded_tabs`，用 ProgrammableFurnace 1.0.0.0 实测）：

| 场景 | 预期 | 实测 |
| --- | --- | --- |
| 只装本 mod | 10 条规则，不生成自动规则 | `Loaded 10 copper golem sorting rule(s)` |
| 加装带 `programmablefurnace:main` 页的 mod | 多出 1 条自动策略 | `Auto-added 1 from modded creative tabs (11 total)` |
| 只在该模组页里的物品（空白文件） | 1 条策略且标 `(auto)` | `Blank File -> 1 strategy`，`.../auto/programmablefurnace/main (priority -1)` |
| 同时也在 `building_blocks` 的物品（熔炉方块） | 2 条，显式规则负责放置 | `Programmable Furnace -> 2 strategies`，`creative_tabs.json_0 (priority 0) (used for placement)` 在前 |
| `auto_modded_tabs = false` | 回到 10 条 | `Loaded 10 copper golem sorting rule(s)`，无 `Auto-added` |

### 一个必须知道的语义边界

规则是「一个箱子只服务一种策略」，箱子内容必须整体命中同一条规则的 `match`。
因此**物品类别数多于可用箱子数时，多出来的物品会被拿在手里**（日志
`matched but no destination container with room is nearby; the golem keeps holding it`），
每 140 tick 重试一次。这是「混合内容整箱跳过」的必然结果，不是 bug。
多放几个空箱，或者把那类物品的单条规则改成 `return_to_source`，就能收场。
