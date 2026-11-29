# Copper Golem Sorting Plus

让铜傀儡按**数据包规则表**分拣物品：不再"见箱子就塞"，而是按规则找到属于同一个分拣策略的箱子，
优先补进已有同类物品的箱子，其次才用空箱，并且可限制落槽范围和每格上限。

适用版本：Minecraft 26.3 / NeoForge 26.3.0.76（Java 25）。

## 行为总览

铜傀儡仍然从铜箱（`#minecraft:copper_chests`）取货，这一段完全走原版逻辑。区别在"放货"：

1. 手持物品按规则表匹配第一条规则 `R`（`priority` 降序，同优先级按规则 id 字典序）。
2. 只考虑方块命中 `R.destination` 的容器（箱子、陷阱箱、木桶、漏斗……任何有 `Container` 的方块实体）。
3. 箱内所有非空槽都必须被 `R.match` 接受；混了别的策略的东西就整箱跳过，不会被"污染"。
4. 必须有空间：`R.slots` 范围内存在空格，或存在同类且未达 `max_per_slot` 的堆叠。
5. 选箱顺序：**同策略箱（最近）→ 空箱（最近）→ 最近的空普通箱（保底）**；都没有才走 `R.fallback`。
6. 到达后（第 60 tick）会再判一次，防止这期间箱子被别人塞了别的东西。
7. 落槽采用 `merge_first`：先补满同类堆叠（不超过 `max_per_slot`），再找第一个空槽。

第 5 步的「保底」由 `empty_chest_backup` 控制（默认开）：规则指向的容器（比如木桶）附近一个都没有时，
傀儡不会一直攥着东西，而是塞进最近的**空普通箱**。铜箱永远不参与保底，避免和取货源头打架。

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
  "destination": { "block": "minecraft:barrel" },
  "slots": { "from": 0, "to": 26 },
  "max_per_slot": 16,
  "fallback": "keep"
}
```

| 字段 | 必填 | 说明 |
| --- | --- | --- |
| `priority` | 否 | 整数，默认 `0`。越大越先匹配；同优先级按规则 id 字典序，保证确定性。 |
| `match.item` / `match.items` | 二者其一 | 物品 id（单个）或 id 数组。 |
| `match.tag` | 二者其一 | 物品标签，如 `c:gems`、`minecraft:planks`。可与 `item` 同时写（取并集）。 |
| `destination.block` / `destination.blocks` | 二者其一 | 目标方块 id（单个）或数组。 |
| `destination.tag` | 二者其一 | 目标方块标签。 |
| `slots.from` / `slots.to` | 否 | 允许使用的槽位闭区间，默认 `0..255`（实际按容器大小截断）。 |
| `max_per_slot` | 否 | 每格最多放多少个，默认 `64`；与物品自身堆叠上限取小值。 |
| `fallback` | 否 | 找不到目标时：`keep`（默认，继续拿着）、`drop`（就地丢下）、`return_to_source`（送回**来源铜箱**；来源箱拆了或塞满了就退回最近的有空间铜箱，送回后该物品在 `return_block_ticks` 内不会被再拿起）。 |

规则校验很严格：物品/方块 id 不存在、`slots` 区间非法、`match`/`destination` 为空都会在加载时抛错，
该文件被跳过并在日志里留下 `Skipping copper golem sorting rule file ...`，不会影响其它规则。

## 示例

随 mod 自带的 `demo.json`（钻石、绿宝石各去一个木箱，钻石每格只放 16 个）：

```json
[
  { "priority": 10, "match": { "item": "minecraft:diamond" }, "destination": { "block": "minecraft:chest" }, "max_per_slot": 16 },
  { "priority": 10, "match": { "item": "minecraft:emerald" }, "destination": { "block": "minecraft:chest" } }
]
```

按标签分拣：所有原木进"木材箱"，所有矿物进"矿物箱"（槽位限定前 9 格）：

```json
[
  { "priority": 50, "match": { "tag": "minecraft:logs" }, "destination": { "tag": "sorting:wood_chests" }, "slots": { "from": 0, "to": 8 } },
  { "priority": 50, "match": { "tag": "c:ores" }, "destination": { "tag": "sorting:ore_chests" } }
]
```

空手而归也要有交代：绿宝石只认"绿宝石箱"，附近没有就原路送回铜箱（不是攥在手上）。

```json
{ "priority": 20, "match": { "item": "minecraft:emerald" }, "destination": { "block": "minecraft:chest" }, "fallback": "return_to_source" }
```

## 配置

`config/golemsortingplus-local.toml`（26.3 的 `ModConfig.Type.LOCAL`，双端共用的本地配置）：

```toml
enabled = true
unmatched_items = "VANILLA"   # VANILLA | KEEP | DROP
empty_chest_backup = true     # 规则目标类型附近没有时，塞进最近的空普通箱
return_block_ticks = 6000     # 送回来源箱后，同一物品多少 tick 内不再被拿（6000 = 5 分钟）
debug_logging = false
```

`enabled = false` 时整个 mod 完全透明，铜傀儡行为与未安装时一致。

## 已知限制

- 目标必须是**方块实体容器**（箱子系、木桶、漏斗、熔炉等）；单纯靠 `ChestBlock` 的方块若没有方块实体则不可用。
- 依赖对 `TransportItemsBetweenContainers` 的 Mixin 注入；与其它同时改写这些方法的 mod 可能冲突。
- 送回记录只存在内存里（按傀儡 UUID，最多 256 只）：服务器重启或傀儡被重新生成后遗忘来源箱。
- 送回冷却按「傀儡 + 物品」计，不区分是哪个铜箱；`return_block_ticks` 调得太小会出现拿—送—再拿的循环。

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
2. 日志出现 `Loaded 2 copper golem sorting rule(s)`（`run/logs/latest.log`）；
3. 摆一个**铜箱子**（源），往里塞 16 钻石 + 16 绿宝石 + 16 红石；
4. 附近放一个**空木箱**、一个先装了 64 铁的**脏木箱**；
5. `/summon minecraft:copper_golem`，等它搬运；
6. 预期：钻石进空木箱（`max_per_slot: 16` → 16 个一格），脏木箱被跳过；再补一个空木箱，绿宝石进新箱；
7. 红石没有规则 → 按 `unmatched_items = VANILLA` 落回原版，进最近的空箱。

打开 `debug_logging` 后日志会打印每次选箱：

```
Rule demo_0 -> container at BlockPos{x=6, y=200, z=0} (empty)
Skipping container at BlockPos{x=-4, y=200, z=0}: it holds items outside rule ...demo.json_0
Rule ...demo.json_2 -> container at BlockPos{x=0, y=200, z=7} (backup chest)
```

## 验收记录

v0.1.0（Minecraft 26.3 / NeoForge 26.3.0.76）在创造世界 y=200 平台上实测，全部通过：

| 场景 | 预期 | 实测日志 |
| --- | --- | --- |
| 钻石 → 空木箱 | 进最近空箱，单格 16 | `Rule ...demo.json_0 -> container at BlockPos{x=6, y=200, z=0} (empty)` |
| 脏箱（64 铁） | 整箱跳过 | `Skipping container at BlockPos{x=-4, y=200, z=0}: it holds items outside rule ...demo.json_0` |
| 绿宝石 → 新空箱 | 放下而非攥着 | `Rule ...demo.json_1 -> container at BlockPos{x=0, y=200, z=3} (empty)`，`/data get` 确认 16 个 |
| 红石（无规则） | 落回原版进空箱 | `(0,200,5)` 里 `{count:16, id:"minecraft:redstone"}` |
| 保底箱 | 规则指向木桶、附近无木桶 → 就近空箱 | `Rule ...demo.json_2 -> container at BlockPos{x=0, y=200, z=7} (backup chest)` |
| `/reload` 热重载 | 改文件后立即生效 | `Loaded 3 copper golem sorting rule(s)`（同时加载了 3 条规则） |
| 放完收手 | 手上不留东西 | `Found no elements matching HandItems` |

Phase 2（`fallback: return_to_source`）在同场景追加验证：

| 场景 | 预期 | 实测日志 |
| --- | --- | --- |
| 金锭 → 木桶，附近无木桶 | 原路送回**来源铜箱** | `No destination for minecraft:gold_ingot; returning it to copper chest at BlockPos{x=2, y=200, z=0} (source chest)`，`/data get` 确认 16 个回到铜箱 |
| 送回冷却（`return_block_ticks = 6000`） | 5 分钟内不再被拿起 | 该条日志 50 秒内只出现 1 次，铜箱里的金锭不再消失 |
| 冷却调小（`= 100`）后会重来 | 冷却到期即恢复取货 | 18:56:44 / 18:57:04 / 18:57:22 连续三次同样日志，证明冷却结束会重新尝试并再次送回 |


### 一个必须知道的语义边界

规则是「一个箱子只服务一种策略」，箱子内容必须整体命中同一条规则的 `match`。
因此**物品类型数多于可用箱子数时，多出来的物品会被拿在手里**（日志
`matched but no destination container with room is nearby; the golem keeps holding it`），
每 140 tick 重试一次。这是「混合内容整箱跳过」的必然结果，不是 bug。
需要更宽松的行为时，给多出来的那几类物品各自指一个目标容器即可。

