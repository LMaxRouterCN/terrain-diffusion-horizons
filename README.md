# Terrain Diffusion Horizons (TDH)

[English](https://github.com/LMaxRouterCN/terrain-diffusion-horizons#terrain-diffusion-horizons-tdh-1)

https://github.com/xandergos/terrain-diffusion-mc/issues/260

给 Terrain Diffusion 用的 Distant Horizons 的 LOD 加速生成模组

用 Terrain Diffusion 的 AI 地形模型为 Distant Horizons 提供 LOD 数据源。
远视距的地形不再依赖真实 chunk 生成，而是直接从地形模型查询翻译。

目前不支持 Voxy：现有的 1.20.1 版本不够稳定（个人体验），ARR 许可证也是个麻烦；给 Voxy 做加速，相当于我要实现一个 1.20.1 版的、自生成区块的 Voxy——即使不全部自己写，也需要吃透相关 fork——工作量不现实。1.20.1 之后的版本应该也不会转向 Voxy。

## 性能

实测（Ryzen 5 5600X + NVIDIA CMP 30HX，原版渲染距离 5 + DH 渲染距离 512）：

TD 世界缩放 2 + DH 质量 4 / 负载 4：

- 约 30 分钟完成 LOD 生成
- 约 500 chunks/s，约 87% 的时间保持该速度

TD 世界缩放 6：稳态约 700 chunks/s，峰值约 1500 chunks/s。

世界刚创建时 DH 需要预热：大量区块入队并预处理，此期间不会生成 LOD；随后有一小段低速生成期，之后进入正常速度。

## 特性

TDH（本项目）的 LOD 默认先生成地形，最快；同时异步生成地物和结构——某个 LOD 块生成完成后会更新，这时才显示地物和结构。地物的生成速度相对于地形来说很慢很慢，如果切换到同步模式，它会严重地拖后腿。

地形层的很多东西都是猜测的，只能这样，所以与 MC 原版对不上很正常。

在地物层生成完成后，区块就"基本"和 MC 原版一样了，但依然有偏差。结构可以做到 LOD 与实际生成同位置，基本可以达到与实际 1:1 逐个方块相同；但地物（花草树）很难，逐方块对应基本不可能——要达到逐方块对应，基本就只能真的去生成那个区块。DH 原版应该（？）也是这么干的，但显而易见这样太慢了，慢到我写 TDH 的意义都没有了。这有很明显的缺点，就是 LOD 和实际生成的形状不一样；以及一个算得上小问题——"已生成区块"和"LOD 区块"两边的地物对不上，中间会有很明显的一条接缝，这个应该能解决。

无 mixin、无 Access Transformer；DH 走公开 API、TD 走反射桥（init 期一次性解析）。在 terrain-diffusion-plus（TDP）全版本开发完成后会改掉反射。

## 依赖与版本

1.1.0 起为多版本矩阵：1.20.1 / 1.21.1 / 1.21.11 三个版本，1.20.1 出 fabric + forge，1.21.x 出 fabric + neoforge，共六个节点。Distant Horizons 3.3.3 全节点共用。Terrain Diffusion 侧需要 [LMaxRouterCN 的 terrain-diffusion-plus fork](https://github.com/LMaxRouterCN/terrain-diffusion-plus)（上游 [derekvawdrey/terrain-diffusion-plus](https://github.com/derekvawdrey/terrain-diffusion-plus)），源码在 LMax-master 分支（覆盖 1.20.1 / 1.21.1 / 1.21.11），暂未发布 jar，需自行构建；原版 Terrain Diffusion 也能运行，但进入降级模式（无河流水面 / 群系色调）。实测环境为 1.20.1 Forge。

| 节点 | Minecraft | 加载器 | Distant Horizons | Terrain Diffusion |
| ---- | --------- | ------ | ----------------- | ----------------- |
| fabric 1.20.1 | 1.20.1 | Fabric Loader 0.19.2 | 3.3.3 | 2.3.0 |
| forge 1.20.1 | 1.20.1 | Forge 47.2.30 | 3.3.3 | 2.3.0 |
| fabric 1.21.1 | 1.21.1 | Fabric Loader 0.19.2 | 3.3.3 | 2.3.0 |
| neoforge 1.21.1 | 1.21.1 | NeoForge 21.1.213 | 3.3.3 | 2.3.0 |
| fabric 1.21.11 | 1.21.11 | Fabric Loader 0.19.2 | 3.3.3 | 2.3.0 |
| neoforge 1.21.11 | 1.21.11 | NeoForge 21.11.48 | 3.3.3 | 2.3.0 |

TDH 针对 DH 3.3.3 开发并实测通过。其余版本未测试。

## 安装

1. Forge 47.2.30 (1.20.1)
2. `mods/` 放入三个 jar：Distant Horizons、Terrain Diffusion、TDH
3. 按 Terrain Diffusion 的方式创建世界；进世界后 TDH 自动接管远景生成（日志可见 `TDH 生成器注册完成`），非 TD 世界自动退回 DH 原生生成
4. 确认 DH 的 Distant Generation 已开启

## 配置

配置文件：`config/terrain-diffusion-mc/terrain-diffusion-horizons.toml`（首次运行自动生成，带注释说明）

| 键                                     | 默认                                               | 说明                                                                                 |
| -------------------------------------- | -------------------------------------------------- | ------------------------------------------------------------------------------------ |
| `general.enabled`                      | `true`                                             | 总开关，false = 关闭 TDH，DH 自己生成远景                                            |
| `terrain.surfaceBlock`                 | `minecraft:stone`                                  | 兜底表面方块（群系表面关闭或解析失败时使用）                                         |
| `terrain.fillerBiome`                  | `minecraft:plains`                                 | 兜底群系（群系表面关闭时使用，影响远景草色）                                         |
| `terrain.useBiomeSurface`              | `true`                                             | 表面方块按群系（与原版一致）；false = 关闭（省内存，全用兜底方块，花草色斑一并失效） |
| `terrain.surfaceBlockOverrides`        | `{}`                                               | 按群系指定地表方块（没指定的群系用默认）                                             |
| `vegetation.coloring`                  | `true`                                             | 花草色斑：远景草地上按该群系花的密度点缀花色（只换颜色，高度不变）                   |
| `vegetation.grassColoring`             | `false`                                            | 草丛色斑（默认关：远景里草丛与草方块本就同色，一般无需开）                           |
| `structure.enabled`                    | `true`                                             | 远景结构总开关                                                                       |
| `structure.async`                      | `true`                                             | 异步：先出地形，结构算完自动补上；false = 等结构算完一起显示           |
| `structure.pad_chunks`                 | `16`                                               | 扫描外扩（区块数）：防止横跨边界的大型结构被截断                                     |
| `structure.surface_blend_depth`        | `3`                                                | 埋地结构表面染色深度，只对会改造地表的结构（路/农田等）生效；负数 = 关闭             |
| `features.enabled`                     | `true`                                             | 远景植被总开关（上面的花草色斑是独立开关，不受此项影响）                             |
| `features.async`                       | `true`                                             | 同 structure.async                                                                   |
| `features.decoration_steps` | `["vegetal_decoration", "top_layer_modification"]` | 参与远景植被的生成步（合法值见配置文件注释，大小写不敏感）；空数组 = 关闭植被；植被固定只在最近档位渲染（更远档位一格对应地面太宽，放不下单格植物） |
| `features.decoration_prefetch`         | `true`                                             | 高度修正：修远景植被的方格状错位和错位的树；false = 关闭修正                         |
| `features.decoration_water_background` | `true`                                             | 水面判定：修湖上浮树浮花；依赖上一项（高度修正）                                     |

```toml
[general]
enabled = true

[terrain]
surfaceBlock = "minecraft:stone"
fillerBiome = "minecraft:plains"
useBiomeSurface = true

# 群系 key -> 地表方块稀疏覆盖 (可选):
# [terrain.surfaceBlockOverrides]
# "minecraft:plains" = "minecraft:snow_block"

[vegetation]
coloring = true
grassColoring = false

[structure]
enabled = true
async = true
pad_chunks = 16
surface_blend_depth = 3

[features]
enabled = true
async = true
decoration_steps = ["vegetal_decoration", "top_layer_modification"]
decoration_prefetch = true
decoration_water_background = true
```

内存注意：`useBiomeSurface=true` 约 520MB，false 约 150MB（实测）。
升级新版本后新增键不显示在文件里时，删除 toml 让它重新生成即可。
配置改动需重启游戏生效。

## 从源码构建

```
gradlew buildAndCollect
```

产物收进根 `build/libs/`（六节点 dev jar 各一份）。需要 JDK 25 跑 Gradle、JDK 17 与 21 做节点编译；toolchain 解析只认 `org.gradle.java.installations.paths`（逗号分隔、正斜杠），写进 `%USERPROFILE%\.gradle\gradle.properties` 最稳。**别把 32 位 JDK 混进 paths**：管线里反编译步骤固定 `-Xmx4G`，32 位 JVM 在那里炸出一句高度误导的 `The specified size exceeds the maximum representable size`——那是寻址上限，不是参数写错。

**Gradle 本体的 JVM 跟着 `JAVA_HOME` 走，paths 列表管不到它**：daemon 起在 `JAVA_HOME` 指向的 JVM 上。若那是个低于 25 的 JDK（常见的 17），构建死在 `settings.gradle.kts` 的插件解析阶段——stonecutter 插件要 JVM 25+，低版本 daemon 上直接解析失败；把 25 写进 paths 也救不了这一步，那个列表只喂给节点编译的 toolchain。构建前 `set JAVA_HOME=<JDK 25 路径>`，或命令行 `-Porg.gradle.java.home=<路径>` 硬压——后者优先级压过一切 properties。

**paths 漏列哪个版本，foojay 就会试图在线下载哪个**：`settings.gradle.kts` 挂着 `org.gradle.toolchains.foojay-resolver-convention`，toolchain 出现缺口时它默认去 api.foojay.io 拉一个回来。在到不了 foojay 的网络上，这就是卡到超时的死等——Resolve 阶段长时间无输出，最后连接失败。17 / 21 / 25 三个版本都列进 paths，缺口不存在，foojay 就永远不会被触发。

### maven.neoforged.net 不可达的网络

症状：`Could not resolve net.neoforged:...`，或 NFRT 进程死于该域的连接重置。三件套：

1. **forgecdn 仓库**（已内建，零操作）：`build.forge.gradle.kts` / `build.neoforge.gradle.kts` 声明了 NeoForged 官方文件 CDN `neoforged.forgecdn.net/releases`（与官方 releases 仓同源），`net.neoforged` / `net.minecraftforge` 系构件经它解析。
2. **init 脚本**（补全网无镜像的伞 pom）：`net.neoforged:minecraft-dependencies` 只发布在死仓；仓库内 `maven-mirror/` 存了它的 pom/module（1.20.1 / 1.21.1 / 1.21.11）。启用：

```
set TD_MIRROR=1
gradlew -I scripts/td-mirror.init.gradle buildAndCollect
```

   脚本会摘掉各项目死仓并头插 `maven-mirror/`；想常驻就复制到 `<GRADLE_USER_HOME>/init.d/`。
3. **NFRT 缓存预填**（只有 forge 节点需要）：`createMinecraftArtifacts` 由 NeoForm Runtime 独立进程执行，少量构建输入件它自己拉、不经过 Gradle 仓库，冷缓存会卡死在 `maven.neoforged.net`。把这五件从 forgecdn 下进 `<GRADLE_USER_HOME>\caches\neoformruntime\artifacts`（URL = `https://neoforged.forgecdn.net/releases/` + 下表相对路径，SHA256 已对证官方件）：

   | 构件 | artifacts 下的相对路径 | 体积 |
   | ---- | ---- | ---- |
   | mcp_config | `de/oceanlabs/mcp/mcp_config/1.20.1-20230612.114412/mcp_config-1.20.1-20230612.114412.zip` | 1.7 MB |
   | mergetool | `net/minecraftforge/mergetool/1.1.7/mergetool-1.1.7-api.jar` | 2.6 KB |
   | ForgeAutoRenamingTool | `net/minecraftforge/ForgeAutoRenamingTool/1.0.2/ForgeAutoRenamingTool-1.0.2-all.jar` | 0.4 MB |
   | forgeflower | `net/minecraftforge/forgeflower/2.0.629.0/forgeflower-2.0.629.0.jar` | 0.9 MB |
   | annotations | `org/jetbrains/annotations/24.0.1/annotations-24.0.1.jar` | 30 KB |

   1.21.x 的 neoforge 节点不用预填：工具件走 Gradle 层解析（第 1 件覆盖）后注入 NFRT。Mojang piston 数据与 Forge maven 在这类网络下直连仍可达。

有全局代理的话，以上全部无需理会。

## 实现原理

### 架构：纯桥接层

无 mixin、无 Access Transformer。DH 侧走公开 API（`DhApi.worldGenOverrides`）；TD 侧是反射桥 `TdHostBridge`——init 期 `Class.forName` 能力探测 + MethodHandle 一次性解析，运行期零反射查找，TD 缺席时整桥静默降级。28 个类、七个包，职责正交：

| 包             | 职责                                                                                                                                                                                          |
| -------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 根包           | 通用启动序（`Bootstrap`）+ 播种式 TOML 配置（`TdConfig`）                                                                                                                                     |
| `dh`           | DH 注册与生命周期（`DhCompat`）、LOD 翻译核心（`TdDhWorldGenerator`）、坐标翻译（`TdLodTranslator`）、群系表面/花草表（`TdSurfaceBlockMap` / `TdFlowerMap`）、车道刷新钩子（`DhRefreshHook`） |
| `dh.lane`      | 异步车道骨架：纯函数核心 + 调度外壳 + 载荷与缓存键                                                                                                                                            |
| `dh.structure` | 结构撒点（vanilla 同 seed 数学）、哑世界组装、群系装饰                                                                                                                                        |
| `platform`     | loader 壳（`FabricMod` / `ForgeMod`）：入口 + config 目录注入，转调通用 `Bootstrap`                                                                                                            |
| `td`           | TD 反射桥（`TdHostBridge`）+ 数据瓦片 POJO（`TdRiverTile` / `TdHeightmapTile`）

注册链：mod 构造期挂 `DhApiLevelLoadEvent` → 世界加载回调 → 三重守卫（主世界 / TD 世界激活 / seed 可得）→ `registerWorldGeneratorOverride`。世界卸载无反注册 API，由生成器自身 `close()` 清引用。只在主世界工作（硬边界）。

### 数据流

DH 生成队列 → `generateLod(posX, posZ, dl0)` → `runAsync` 壳入 DH 池线程 → TD `getRiverTerrainData(块矩形, withBiomes)` 一次拉整块 64×64 四数组（`elevation` 海拔米 / `waterMask` 水强度 0-255 / `waterSurface` 液面米 / `biomeIndexes` 群系索引）+ 结构/装饰车道列段（地形先出图，车道算完刷新补全）→ 双循环每列翻译成若干 `DhApiTerrainDataPoint`（床/表面段、结构折叠段、水段、花草帽段、空气段，列内无缝平铺）→ `setApiDataPointColumn` → `resultConsumer` 恰一次回执。

只供 API dl0（一列 = 1 块，一个数据源 64×64 块，即 core 级 dl6），粗档由 DH 原生 DOWN_SAMPLED 下采样。

### 坐标语义（三处定案）

这三处任何一处理解错，渲染就会整体偏移或者炸出冲天石柱：

1. **TD 的 `HeightConverter.convertToMinecraftHeight` 返回的是第一个空气方块的 y**（density 函数数学、FeaturePlacer 姿势、mixin 注释、DH 半开区间、实测高 1 格，五证合一）。早期代码 +1 属双重补偿，已删。
2. **DH 存储层 y 为 12 位无符号（0~4095），负值回绕**：主世界 minY=-64 会被存成 4032，段底(4032) > 段顶(~70) 几何倒挂，主渲染路径画出 y70~4032 的冲天石柱，邻接路径每分钟刷 10MB 的 `Negative y size` 错误日志。
3. **DH 的 y 语义实为距世界底偏移（相对 y）**：顶用绝对坐标入库，整个地形矮 64 格（=|minY|）。

结论：全部 y 统一转相对 `yRel = yAbs − minY`，`dataBottom = 0` 即世界底。

### 水体判定（双通道）

- **河流（fluvial）**：`waterMask` 是 0-255 的水强度编码，<8 为子块抗锯齿边缘格（TD chunk 侧同样跳过）；`waterSurface` 无水时为 NaN（Short.MIN_VALUE 哨兵解码）。成池条件 = 强度 ≥8 且液面有限且液面高于地形，三者缺一不可。
- **海洋（ocean）**：TD cell 的 elevation 为负即海床深度，水段填 [海床, 海平面 y63]。fluvial 与 ocean 在 TD 侧互斥，代码防御性取液面高者。
- **冰盖**：冻河/冻洋群系的水段方块替换为冰。

### 群系驱动表面

TD chunk 侧的表面方块 = vanilla `SurfaceSystem.buildSurface` × TD BiomeSource，而 BiomeSource 读的正是 LOD 查询的同一份 tile `biomeIndexes`——数据与规则双同源。`TdSurfaceBlockMap` 把 vanilla 主世界 surface rule 中 LOD 输入可达的分支剪枝成 65 群系表（主导表面 / 水下顶部 / 冰盖三字段），消灭系统性偏差，剩余差异只有 64 块降采样的固有模糊。

保真边界（有意取舍）：小于采样格的噪声 patch（粗泥、花岗岩碎斑、恶地条纹）不复刻；old_growth 系 podzol、雪盖系 snow_block 等近似取舍记录在表注释里。

河床材质按水强度分档，确定性空间散列（键 = 世界块坐标，跨数据源稳定，配比为经验值）：

- 弱水（强度 <72）：沙 62.5% / 砾 37.5%
- 强水（≥72）：砾 85.2% / 黏土 14.8%

### 植被（L1 花草色斑）

`vegetation.coloring` 开启时，干列列顶按群系花池密度做确定性哈希换色——命中列顶面取花色、列高不变（花/草为 cross 方块，DH 顶面取色生效）；同一列永不跳变。L4 装饰车道落地的列由真实装饰接管，帽段自动让位；其余列继续由本层补观感。属统计近似、非与 chunk 生成同源。

### 结构与地物车道

两条车道（`structure` / `features`）：计算核心是纯函数，调度外壳决定同步或异步（默认异步——地形 LOD 先出图，车道算完由刷新钩子请求 DH 重拉该 region 补全；同步模式一次成型，无刷新闪烁）。

- 结构：与 vanilla 同 seed 的撒点数学定址（外扩扫描防跨 region 截断），命中后在哑世界（纯内存 ProtoChunk，真世界零副作用）里跑真结构生成器，产出按列折叠成段；贴地段表面换色（`surface_blend_depth`）。
- 地物装饰：逐 chunk 复刻 vanilla 群系装饰循环（同款 `setDecorationSeed` 确定流），经装饰视图放置树、花草与雪（背景三态：床 / 水 / 空气，写入优先）；只跑 dl0。

### 性能设计

- 无锁缓存：群系样式 `ConcurrentHashMap`，并发重复构造等价无害，不加锁
- wrapper（方块/群系对象）首次生成时懒取一次，之后命中缓存
- 每列 `ArrayList(3)` 预分配（容量提示，非段数上限；车道列链并入后单列可达十余段）
- 海平面 y63 等常量循环外提
- TD 一次查询拉整块矩形，避免 per-column 查询往返

## 许可 / License

MPL-2.0

---

# Terrain Diffusion Horizons (TDH)

An LOD generation accelerator for Distant Horizons, powered by Terrain Diffusion.

Uses Terrain Diffusion's AI terrain model as the LOD data source for Distant Horizons.
Distant terrain no longer depends on real chunk generation; it is queried and translated directly from the terrain model.

Voxy is not supported: the existing 1.20.1 build is unstable in my experience, and its ARR license is a hassle; accelerating Voxy would mean I'd have to write a 1.20.1, self-generating Voxy—and even a partial implementation means digesting the existing forks—so the workload is not realistic. A switch to Voxy is unlikely for versions after 1.20.1 as well.

## Performance

Measured (Ryzen 5 5600X + NVIDIA CMP 30HX, vanilla render distance 5 + DH render distance 512):

TD world scale 2 + DH quality 4 / load 4:

- Full LOD generation in about 30 minutes
- About 500 chunks/s, sustaining that speed about 87% of the time

TD world scale 6: about 700 chunks/s steady state, about 1500 chunks/s peak.

When a world is freshly created, DH needs a warm-up: a large batch of chunks is enqueued and preprocessed (no LOD will be generated during this phase), then comes a brief low-speed phase, and full speed after that.

## Features

TDH (this mod) generates terrain first by default, which is the fast part; structures and features generate asynchronously at the same time — once a LOD block finishes generating, it gets updated, and only then do structures and features appear. Feature generation is very, very slow compared to terrain; switching to sync mode would let it drag the whole pipeline down badly.

Much of the terrain layer is guesswork — that's just how it is, so mismatches with vanilla are normal.

Once the feature layer is done, a chunk is "basically" the same as vanilla, though deviations remain. Structures can be placed at the same positions as actual generation, essentially a 1:1 block-for-block match; features (flowers, grass, trees) are the hard part — block-for-block parity would basically require actually generating that chunk. Vanilla DH presumably (?) does it that way too, but that is obviously far too slow — so slow the whole point of writing TDH would be gone. The obvious downside: LOD shapes differ from the actually generated ones; plus a lesser issue — the features on the "real chunk" side and the "LOD chunk" side don't match, leaving a clearly visible seam between them; that one should be fixable.

No mixins, no Access Transformers; DH via its public API, TD via a reflection bridge (resolved once at init). The reflection will be dropped once terrain-diffusion-plus (TDP) has been ported to every version.

## Dependencies

Since 1.1.0 TDH ships a multi-version matrix: 1.20.1 / 1.21.1 / 1.21.11, with fabric + forge on 1.20.1 and fabric + neoforge on 1.21.x — six nodes in total. Distant Horizons 3.3.3 is shared across all nodes. On the Terrain Diffusion side, [LMaxRouterCN's terrain-diffusion-plus fork](https://github.com/LMaxRouterCN/terrain-diffusion-plus) (upstream: [derekvawdrey/terrain-diffusion-plus](https://github.com/derekvawdrey/terrain-diffusion-plus)) is required; its source lives on the LMax-master branch (covering 1.20.1 / 1.21.1 / 1.21.11) and no jars are published yet — build it from source. Upstream Terrain Diffusion also runs, in degraded mode (no river water surface / biome tint). Tested setup: 1.20.1 Forge.

| Node | Minecraft | Loader | Distant Horizons | Terrain Diffusion |
| ---- | --------- | ------ | ---------------- | ----------------- |
| fabric 1.20.1 | 1.20.1 | Fabric Loader 0.19.2 | 3.3.3 | 2.3.0 |
| forge 1.20.1 | 1.20.1 | Forge 47.2.30 | 3.3.3 | 2.3.0 |
| fabric 1.21.1 | 1.21.1 | Fabric Loader 0.19.2 | 3.3.3 | 2.3.0 |
| neoforge 1.21.1 | 1.21.1 | NeoForge 21.1.213 | 3.3.3 | 2.3.0 |
| fabric 1.21.11 | 1.21.11 | Fabric Loader 0.19.2 | 3.3.3 | 2.3.0 |
| neoforge 1.21.11 | 1.21.11 | NeoForge 21.11.48 | 3.3.3 | 2.3.0 |

TDH is developed and tested against DH 3.3.3; other versions are untested.

## Installation

1. Forge 47.2.30 (1.20.1)
2. Drop three jars into `mods/`: Distant Horizons, Terrain Diffusion, TDH
3. Create a world the Terrain Diffusion way; on world load TDH takes over distant generation automatically (the log line `TDH 生成器注册完成` marks it); non-TD worlds fall back to DH's native generation
4. Make sure DH's Distant Generation is enabled

## Configuration

Config file: `config/terrain-diffusion-mc/terrain-diffusion-horizons.toml` (generated on first run, with comments explaining each key)

| Key                                    | Default                                            | Description                                                                                                                     |
| -------------------------------------- | -------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------- |
| `general.enabled`                      | `true`                                             | Master switch; false = TDH off, DH generates distant terrain on its own                                                         |
| `terrain.surfaceBlock`                 | `minecraft:stone`                                  | Fallback surface block (used when biome surface is off or resolution fails)                                                     |
| `terrain.fillerBiome`                  | `minecraft:plains`                                 | Fallback biome (used when biome surface is off; affects distant grass color)                                                    |
| `terrain.useBiomeSurface`              | `true`                                             | Biome-driven surface blocks, as in vanilla; false = off (saves memory, fallback block everywhere; flower speckle turns off too) |
| `terrain.surfaceBlockOverrides`        | `{}`                                               | Per-biome surface block overrides (unlisted biomes use the default)                                                             |
| `vegetation.coloring`                  | `true`                                             | Flower speckle: distant grassland gets flower colors at the biome's natural flower density (color only, height unchanged)       |
| `vegetation.grassColoring`             | `false`                                            | Grass speckle (off by default: distant tall grass and grass blocks already share one color)                                     |
| `structure.enabled`                    | `true`                                             | Distant structures master switch                                                                                                |
| `structure.async`                      | `true`                                             | Async: terrain appears first, structures fill in when done; false = wait for structures                   |
| `structure.pad_chunks`                 | `16`                                               | Scan padding (chunks): keeps large structures straddling borders from being clipped                                             |
| `structure.surface_blend_depth`        | `3`                                                | Buried-structure recolor depth, only for structures that reshape the surface (roads, farmland); negative = off                  |
| `features.enabled`                     | `true`                                             | Distant vegetation master switch (flower speckle above has its own switch)                                                      |
| `features.async`                       | `true`                                             | Same as `structure.async`                                                                                                       |
| `features.decoration_steps` | `["vegetal_decoration", "top_layer_modification"]` | Generation steps to run (valid values in the config file comments, case-insensitive); empty array disables vegetation; vegetation renders only at the nearest detail level (farther levels span too much ground for single-block plants) |
| `features.decoration_prefetch`         | `true`                                             | Height fix: fixes grid-shaped artifacts and misplaced trees at distance; false = off                                            |
| `features.decoration_water_background` | `true`                                             | Water check: fixes trees and flowers floating on lakes; needs the height fix on                                                 |

```toml
[general]
enabled = true

[terrain]
surfaceBlock = "minecraft:stone"
fillerBiome = "minecraft:plains"
useBiomeSurface = true

# sparse biome-key to surface-block overrides (optional):
# [terrain.surfaceBlockOverrides]
# "minecraft:plains" = "minecraft:snow_block"

[vegetation]
coloring = true
grassColoring = false

[structure]
enabled = true
async = true
pad_chunks = 16
surface_blend_depth = 3

[features]
enabled = true
async = true
decoration_steps = ["vegetal_decoration", "top_layer_modification"]
decoration_prefetch = true
decoration_water_background = true
```

Memory note: `useBiomeSurface=true` is about 520MB, false about 150MB (measured).
If new keys added by an upgrade do not show up in the file, delete the toml and it regenerates.
Config changes take effect after restarting the game.

## Building from Source

```
gradlew buildAndCollect
```

Artifacts land in the root `build/libs/` (one dev jar per node). JDK 25 runs Gradle; node compilation needs JDK 17 and 21. Toolchain resolution trusts `org.gradle.java.installations.paths` (comma-separated, forward slashes) — spell them out in `%USERPROFILE%\.gradle\gradle.properties`. **Keep 32-bit JDKs out of that list**: the pipeline's decompile step pins `-Xmx4G`, and a 32-bit JVM dies there with a deeply misleading `The specified size exceeds the maximum representable size` — that is the address-space ceiling, not a typo in the flag.

**Gradle's own JVM follows `JAVA_HOME` — the paths list does not govern it**: the daemon starts on whatever `JAVA_HOME` points to. If that is a JDK below 25 (17 is the common case), the build dies in the `settings.gradle.kts` plugin-resolution stage — the stonecutter plugin needs JVM 25+ and fails to resolve on a lower daemon; listing 25 in paths does not save this step, that list only feeds the node-compilation toolchains. `set JAVA_HOME=<path to JDK 25>` before building, or pin it on the command line with `-Porg.gradle.java.home=<path>` — the latter overrides every other property source.

**Whatever version the paths list omits, foojay will try to download online**: `settings.gradle.kts` carries the `org.gradle.toolchains.foojay-resolver-convention`; when a toolchain gap appears it defaults to fetching one from api.foojay.io. On networks that cannot reach foojay, that is a stall until timeout — the Resolve stage goes silent for a long stretch and ends in connection failures. List all three (17 / 21 / 25) in paths and no gap appears, so foojay never fires.

### Networks where maven.neoforged.net is unreachable

Symptoms: `Could not resolve net.neoforged:...`, or an NFRT process dying on connection resets to that host. Three-part kit:

1. **forgecdn repository** (already built in, zero action): `build.forge.gradle.kts` / `build.neoforge.gradle.kts` declare NeoForged's official file CDN `neoforged.forgecdn.net/releases` (same source as the official releases repo); `net.neoforged` / `net.minecraftforge` artifacts resolve through it.
2. **init script** (covers the umbrella pom no public mirror carries): `net.neoforged:minecraft-dependencies` is only published on the dead host; the in-repo `maven-mirror/` holds its pom/module (1.20.1 / 1.21.1 / 1.21.11). Enable with:

```
set TD_MIRROR=1
gradlew -I scripts/td-mirror.init.gradle buildAndCollect
```

   The script strips each project's dead repos and front-inserts `maven-mirror/`. For an always-on setup, copy it into `<GRADLE_USER_HOME>/init.d/`.
3. **NFRT cache pre-fill** (forge node only): `createMinecraftArtifacts` runs as a separate NeoForm Runtime process that fetches a few build inputs itself, outside Gradle repositories; a cold cache stalls on `maven.neoforged.net`. Drop these five files into `<GRADLE_USER_HOME>\caches\neoformruntime\artifacts` (URL = `https://neoforged.forgecdn.net/releases/` + the relative path below; SHA256 verified against the official repo):

   | Artifact | Path under artifacts | Size |
   | ---- | ---- | ---- |
   | mcp_config | `de/oceanlabs/mcp/mcp_config/1.20.1-20230612.114412/mcp_config-1.20.1-20230612.114412.zip` | 1.7 MB |
   | mergetool | `net/minecraftforge/mergetool/1.1.7/mergetool-1.1.7-api.jar` | 2.6 KB |
   | ForgeAutoRenamingTool | `net/minecraftforge/ForgeAutoRenamingTool/1.0.2/ForgeAutoRenamingTool-1.0.2-all.jar` | 0.4 MB |
   | forgeflower | `net/minecraftforge/forgeflower/2.0.629.0/forgeflower-2.0.629.0.jar` | 0.9 MB |
   | annotations | `org/jetbrains/annotations/24.0.1/annotations-24.0.1.jar` | 30 KB |

   The 1.21.x neoforge nodes need no pre-fill: their tool artifacts resolve at the Gradle layer (covered by item 1) and get injected into NFRT. Mojang piston data and Forge maven downloads remain directly reachable on such networks.

With a global proxy, ignore all of the above.

## How It Works

### Architecture: a pure bridge layer

No mixins, no Access Transformers. The DH side goes through its public API (`DhApi.worldGenOverrides`); the TD side is a reflection bridge (`TdHostBridge`) — init-time `Class.forName` capability probing plus one-time MethodHandle resolution, zero reflective lookups at runtime, silent degradation when TD is absent. 28 classes across seven packages, orthogonal responsibilities:

| Package        | Responsibility                                                                                                                                                                                                                             |
| -------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| root           | shared bootstrap (`Bootstrap`) + seeded TOML config (`TdConfig`)                                                                                                                                                                          |
| `dh`           | DH registration and lifecycle (`DhCompat`), LOD translation core (`TdDhWorldGenerator`), coordinate translator (`TdLodTranslator`), biome surface/flower tables (`TdSurfaceBlockMap` / `TdFlowerMap`), lane refresh hook (`DhRefreshHook`) |
| `dh.lane`      | async lane skeleton: pure-function core + scheduling shell + payloads and cache keys                                                                                                                                                       |
| `dh.structure` | structure spread (vanilla same-seed math), silent-world assembly, biome decoration                                                                                                                                                          |
| `platform`     | loader shells (`FabricMod` / `ForgeMod`): entry + config-dir injection into the shared `Bootstrap`                                                                                                                                          |
| `td`           | TD reflection bridge (`TdHostBridge`) + tile POJOs (`TdRiverTile` / `TdHeightmapTile`)                                                                                                                                                   |

Registration chain: the mod constructor hooks `DhApiLevelLoadEvent`, then the world-load callback runs a triple guard (overworld / TD world active / seed obtainable) and calls `registerWorldGeneratorOverride`. There is no unregister API on world unload; the generator clears its own references in `close()`. Overworld only (hard boundary).

### Data flow

DH generation queue → `generateLod(posX, posZ, dl0)` → `runAsync` shell onto a DH pool thread → TD `getRiverTerrainData(block rectangle, withBiomes)` pulls a whole 64×64 block at once (four arrays: `elevation` in meters / `waterMask` water intensity 0-255 / `waterSurface` water level in meters / `biomeIndexes` biome indices) plus structure/decoration lane column segments (terrain publishes first, lanes refresh in when done) → a double loop translates each column into several `DhApiTerrainDataPoint`s (bed/surface, folded structure, water, flower cap, air; seamlessly tiled per column) → `setApiDataPointColumn` → `resultConsumer` called exactly once.

API dl0 only (one block per column, 64×64 per data source, i.e. core-level dl6); coarser levels come from DH's native DOWN_SAMPLED downsampling.

### Coordinate semantics (three settled points)

Get any of these wrong and the render shifts wholesale or erupts into sky pillars:

1. **TD's `HeightConverter.convertToMinecraftHeight` returns the y of the first air block** (density-function math, FeaturePlacer posture, mixin comments, DH half-open intervals, measured one block high—five independent confirmations). The early +1 was double compensation and has been removed.
2. **DH's storage layer y is 12-bit unsigned (0-4095), negatives wrap around**: an overworld minY=-64 gets stored as 4032; segment bottom (4032) above segment top (~70) inverts the geometry—the main render path draws sky pillars from y70 to y4032, and the neighbor path spams 10MB/min of `Negative y size` errors.
3. **DH's y is really an offset from the world bottom (relative y)**: store absolute coordinates and the whole terrain sits 64 blocks short (= |minY|).

Conclusion: all y values are normalized to relative coordinates, `yRel = yAbs − minY`; `dataBottom = 0` is the world floor.

### Water determination (dual channel)

- **Rivers (fluvial)**: `waterMask` encodes water intensity 0-255; values below 8 mark sub-block anti-aliasing edge cells (skipped on TD's chunk side too); `waterSurface` is NaN when dry (decoded from a Short.MIN_VALUE sentinel). Pool condition = intensity ≥8 AND finite water level AND level above terrain—all three required.
- **Oceans**: negative elevation in a TD cell is seabed depth; the water segment fills [seabed, sea level y63]. Fluvial and ocean are mutually exclusive on the TD side; the code defensively takes the higher surface.
- **Ice caps**: frozen river/ocean biomes get their water segment replaced with ice.

### Biome-driven surface

TD's chunk-side surface block = vanilla `SurfaceSystem.buildSurface` × the TD BiomeSource, and the BiomeSource reads the very same tile `biomeIndexes` the LOD query uses—data and rules share one source. `TdSurfaceBlockMap` prunes the LOD-reachable branches of the vanilla overworld surface rules into a 65-biome table (primary surface / underwater top / ice cap, three fields), eliminating systematic bias; what remains is only the inherent blur of 64-block downsampling.

Fidelity boundaries (deliberate trade-offs): noise patches smaller than a sample cell (coarse dirt, granite blobs, badlands banding) are not reproduced; approximations such as old_growth podzol and snow-block snow cover are documented in the table's comments.

Riverbed material is tiered by water intensity with deterministic spatial hashing (key = world block coordinates, stable across data sources; ratios are empirical):

- Weak water (intensity <72): sand 62.5% / gravel 37.5%
- Strong water (≥72): gravel 85.2% / clay 14.8%

### Vegetation (L1 flower speckle)

With `vegetation.coloring` enabled, dry column tops get deterministic-hash color swaps by biome flower-pool density—hit columns take the flower color on top while the column height stays unchanged (flowers/grass are cross blocks; only the top-face tint changes). The same column never flickers. Columns covered by the L4 decoration lane hand over to real decoration (the cap yields automatically); the rest keep this layer as visual fallback. Statistical approximation, not same-source with chunk generation.

### Structure & feature lanes

Two lanes (`structure` / `features`): pure-function compute cores behind a scheduling shell that picks sync or async (default async—terrain LOD publishes first, and a refresh hook asks DH to re-pull each region once the lane finishes; sync mode renders once, no flicker).

- Structures: same-seed placement math as vanilla (padded scan guards cross-region clipping); hits run the real structure generator inside a silent world (in-memory ProtoChunk, zero side effects), folded into column segments; near-surface segments recolor the top block (`surface_blend_depth`).
- Decoration: replays vanilla's per-chunk biome decoration loop (same `setDecorationSeed` deterministic stream), placing trees, flowers and snow through a decoration view (three-state background: bed / water / air, writes take priority); runs at dl0 only.

### Performance design

- Lock-free caching: biome styles in a `ConcurrentHashMap`; concurrent duplicate construction is harmless, so no locks
- Wrappers (block/biome objects) are lazily fetched once on first use, then served from cache
- Per-column `ArrayList(3)` preallocation (a capacity hint, not a segment cap; with lane column chains merged in, a column can carry a dozen-plus segments)
- Constants like sea level y63 hoisted out of loops
- TD pulls the whole block rectangle per query, avoiding per-column round trips

## License

MPL-2.0
