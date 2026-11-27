# 1.1.0 迁移设计案 — Stonecutter 六节点矩阵

**状态**: D1-D6 已拍板（2026-11-27 max：全按建议；水=乙.5 issue 驱动；README 在 TDF/原版兼容模式处带一句）→ Phase 0+A 实施中（骨架+桥合并交付）
**依据**: 2026-11-26/27 侦察全案（TD/DH jar javap 全实锚 · LogFilter v6 骨架全读 · TDH 源码全读）
**先例**: LogFilter v6 多版本迁移（11 节点全绿：本地 fabric 链 + CI 全 loader 实证）

## 0. 一句话

v1.0.0（Forge 1.20.1 单节点）→ 1.1.0 六节点（1.20.1 / 1.21.1 / 1.21.11 × fabric / forge / neoforge）：构建骨架整体照抄 LogFilter，TD 依赖全面反射化（TdHostBridge，编译期零 TD 依赖），DH 依赖保持直连（三版本 API 零漂移实证），非 1.20.1-forge 的五个节点跑原版 TD 降级路。

## 1. 现状 → 目标

| 维度 | v1.0.0 | 1.1.0 |
|---|---|---|
| 节点 | 1.20.1-forge 单节点 | 6 节点矩阵 |
| 构建体系 | legacyforge 2.0.77 单项目 | stonecutter 0.10-beta.1 + build-logic |
| Gradle | 8.14.3 | 9.7.1（腾讯镜像；stonecutter 最低 9.7.0） |
| TD 依赖 | 编译期直连 TDF jar | 反射桥（编译期零依赖，六节点统一） |
| DH 依赖 | 编译期直连 | 直连保留（逐节点配 jar） |
| 元数据 | 手写 mods.toml | build-logic 生成（三格式） |
| 发布 | 手动 gh release | D4 决策 |

## 2. 侦察事实（全钉死，可逆向复查）

**构建侧**
- LogFilter v6 同骨架 11 节点全绿：本地 fabric 链（loom-back-compat）实证，CI 全 loader 实证
- 网络：fabric 全链本地可达；maven.neoforged.net 本地 DNS 污染（CI 兜底）；TD_MIRROR 头插本地仓可复用
- moddev-gradle 2.0.147：jar 常量池无 NFRT（NeoForm Runtime）钉版字串 → 运行期解析，本地 forge 首跑需求待揭晓
- wrapper 8.14.3 → 9.7.1，双 home 插件缓存已备

**API 侧**
- 原版 TD 2.3.0 六 jar API 面跨版本一致；LocalTerrainProvider 公开面：init / getInstance / clearCache / getSeed / getPipelineData / getPipelineCoarse / changeSeedFromExplorer / fetchHeightmap → HeightmapData{heightmap, biomeIds, width, height}（biomeIds 在场！）
- TDF 独有：getRiverTerrainData → RiverTerrainData{elevation, climate, biomeIndexes, waterMask, waterSurface, width, height} / begin+end+inFarLookup / TerrainBiomeRegistry（keyForIndex 等）/ isTerrainDiffusionWorldActive / WorldScaleManager 低海拔源系列
- 原版 WorldScaleManager 类存在但无 isTerrainDiffusionWorldActive（守卫缺，§4.3）；原版无 ScaledAltitude、HeightmapData 无 NO_FLUVIAL_WATER 常量（TDF 真值：NO_FLUVIAL_WATER=-32768 / SEA_LEVEL=63，桥反射读宿主值防漂移）；字段名分叉 TDF biomeIndexes / 原版 biomeIds，桥 POJO 统一命名
- DH 3.3.3：TDH 消费的 22 个 com.seibel 类在 1.20.1 / 1.21.1 / 1.21.11 三 jar 签名 100% 一致 → 共享源码零 //? 分叉
- modid：DH 全 loader = distanthorizons；TD 分叉 = terrain_diffusion_mc（forge/neo）/ terrain-diffusion-mc（fabric，version 字段 "unspecified" → 依赖声明用 "*"）

**代码侧**
- TDH 22 文件：forge 痕迹仅 2（主类 @Mod+ModList / TdConfig FMLPaths）；TD import 8 调用点；DH import 22 类直连
- v1.0.0 软依赖 = ModList.isLoaded 守卫 + 惰性类加载，无反射

## 3. 节点矩阵与产品面

（2026-11-27 勘正）TD 原版 2.3.0 全组合发行（本地六 jar 实证：1.20.1 f+g / 1.21.1 f+n / 1.21.11 f+n）——六节点全部有 TD 可装；Modrinth 仅 fabric 渠道（最高 2.2.0），forge/neo 原版走 GitHub release；jar 名 -windows = 按 OS 分发，README 提醒。1.20.1-forge 双宿主：TDF 在场 = 全功能，仅原版在场 = 降级，桥 Class.forName 自动分流。

| 节点 | TD 形态 | 水系 | 群系色调 | 远查加速 | 本地可编 |
|---|---|---|---|---|---|
| 1.20.1-forge | TDF 全功能 / 原版降级（双选） | TDF=全；原版=乙.5 | TDF=全；原版=降级 | 仅 TDF | moddev 首跑风险 R2 |
| 1.20.1-fabric | 原版 | 乙.5 | 降级 | 无 | 是 |
| 1.21.1-fabric | 原版 | 乙.5 | 降级 | 无 | 是 |
| 1.21.1-neoforge | 原版 | 乙.5 | 降级 | 无 | 仅 CI |
| 1.21.11-fabric | 原版 | 乙.5 | 降级 | 无 | 是 |
| 1.21.11-neoforge | 原版 | 乙.5 | 降级 | 无 | 仅 CI |

D3 定案（max 2026-11-27"水随便，issue 驱动"）=乙.5：elevation<0 列填水到海平面（convert(0)=63），河流（waterMask 驱动）诚实漏掉，1.2.0 TDF 全版本移植根治；落地近零成本——生成器 oceanCol 分支已存在，原版路桥 tile 的 waterMask/waterSurface 置 null 即自然退化到该分支。

结构撒点/组装车道（L2-L4 成果）：撒点=vanilla 数学、组装消费 fetchHeightmap（原版有）+ 自持 BiomeManager → 原版路大部分可跑；色调 key 解析（keyForIndex）为 TDF 独有 → 降级。

## 4. 架构

### 4.1 三层空间图

```
外壳  platform/{loader}   入口注解 + config 目录注入 → 通用 bootstrap
桥    td/                 TdHostBridge：唯一 TD 存在性裁判，反射 MethodHandle，POJO 包装
核心  dh/ 20 文件         纯业务：只认桥的 POJO + DH 直连 API
```

桥只做"调用面"解耦（能力探测 + 签名稳定化）；车道/异步/刷新等调度结构 v1.0.0 已按"计算与调度解耦"建成，本次迁移不动它们。

### 4.2 TdHostBridge（核心新件）

```java
public final class TdHostBridge {
    public enum Capability { TDF_FULL, VANILLA, ABSENT }

    public static TdHostBridge init();   // 启动期一次：Class.forName 探测 + MethodHandle 全解析
    public Capability capability();
    // ---- 8 个 TD 调用点全部桥化 ----
    public boolean tdActive();           // TDF: isTerrainDiffusionWorldActive 反射; 原版: 见 §4.3
    public long seed();                  // LocalTerrainProvider.getSeed (静态)
    public TdRiverTile riverTile(int z0, int x0, int z1e, int x1e, boolean withBiomes);      // TDF 全功能路
    public TdHeightmapTile heightmap(int z0, int x0, int z1e, int x1e);                      // 原版路 (getInstance().fetchHeightmap)
    public void beginFarLookup();        // TDF: 反射; 原版: no-op
    public void endFarLookup();
    public String biomeKey(short idx);   // TDF: keyForIndex; 原版: null → 色调降级
    public int convertHeight(short metres);  // HeightConverter 静态反射，跟随宿主版本（单一事实源，不内置复刻防漂移）
}
```

- 探测目标类 = `com.github.xandergos.terraindiffusionmc.pipeline.LocalTerrainProvider$RiverTerrainData`（存在 → TDF_FULL）
- 全部签名纯原语/数组（javap 实证）→ MethodHandle 无装箱开销；init 期解析，运行期零反射查找
- TD 签名与 MC 类型零纠缠 → 六节点共用一份桥实现，无 //? 分叉
- 编译期 TD 依赖归零：gradle.properties 的 td_jar 属性退役，libs/ 全部降级为运行期测试素材（放游戏实例 mods 文件夹用）

### 4.3 哨兵与降级链

DhCompat.onLevel 守卫链改造：

1. overworld 判定（不变）
2. TD 世界判定：TDF → isTerrainDiffusionWorldActive（反射，精确）；原版 → 无此 API，fallback = TD mod 在场即注册 + generate 首调异常静默兜底（行为 R5 待实测）
3. begin/endFarLookup：TDF 调用；原版跳过（本就是性能优化非功能）
4. keyForIndex：TDF 调用；原版 null → 色调降级

桥自身即存在性裁判（Class.forName 双宿主探测），ModList/FabricLoader 检测退役 → 主类与守卫链 loader 无关化。

### 4.4 源码劈分

```
src/main/java/com/lmaxrouter/terraindiffusionhorizons/
├── TdConfig.java               去 FMLPaths：config 目录由 platform 层注入
├── Bootstrap.java              通用启动序（桥 init → config 加载 → DhCompat.register）
├── td/TdHostBridge.java        新
├── td/TdRiverTile.java         新 POJO（RiverTerrainData 字段镜像）
├── td/TdHeightmapTile.java     新 POJO（HeightmapData 字段镜像）
├── dh/ 20 文件                 TD import 全改桥调用；DH 直连不动
└── platform/
    ├── forge/ForgeMod.java     @Mod + FMLPaths 注入
    ├── fabric/FabricMod.java   ModInitializer + FabricLoader config 注入
    └── neoforge/NeoForgeMod.java
```

### 4.5 配置与元数据

- nightconfig：fabric 节点 jar-in-jar include（loom）；forge/neo compileOnly（发行版自带）— LogFilter 同款
- mods.toml / fabric.mod.json / neoforge.mods.toml：build-logic generateManifest 生成，手写模板退役；占位符 expand 机制随之退役
- 依赖声明（软依赖延续 v1.0.0）：DH = distanthorizons [3,)；TD = 逐 loader modid（fabric: terrain-diffusion-mc "*"，forge/neo: terrain_diffusion_mc [0,)）
- pack.png：v1.0.0 无图标，1.1.0 build-logic 元数据需要 — 小待办（max 美学主导，占位或设计稿后补）

## 5. 构建骨架手术清单

| 文件/目录 | 动作 | 来源 |
|---|---|---|
| settings.gradle.kts | 新建（6 节点 DSL + pluginManagement） | LogFilter settings.gradle.kts 裁剪 |
| build.gradle（groovy） | 删除 | 被 stonecutter 体系整体取代 |
| stonecutter.gradle.kts | 新建（根构建 + swaps + constants） | LogFilter 同名 |
| stonecutter.properties.toml | 新建（元数据 + 逐节点依赖表） | LogFilter 同名 |
| build-logic/ | 新建（8 文件 + settings + libs catalog） | LogFilter 同名（entrypoints/依赖表 TDH 化） |
| build.fabric/forge/neoforge.gradle.kts | 新建三份节点模板 | LogFilter 三模板裁剪（加 DH jar 依赖行） |
| gradle/libs.versions.toml | 新建 | LogFilter 同名 |
| gradle.properties | 重写（去 forge 专属，留 jvmargs + loomx.loom_version） | LogFilter 模式 |
| wrapper | 8.14.3 → 9.7.1（腾讯镜像） | LogFilter 同配方 |
| .github/workflows/build.yml + release.yml | 新建（D4=乙 时含 release） | LogFilter 双 workflow 裁剪 |
| .env.template | 新建（发布环境变量模板） | LogFilter |
| src/main/resources/META-INF/mods.toml | 删除（生成接管） | — |
| pack.mcmeta | 保留（fabric 节点 build-logic 自动排除） | LogFilter 行为 |

节点依赖表关键值：forge 47.2.30（D6）/ fabric-loader 与 fabric-api 沿 LogFilter 锚点实查 / neoforge 21.1.213 + 21.11.48（LogFilter 值）/ DH jar 逐节点：1.20.1 → DistantHorizons-3.3.3-1.20.1-forge-fabric.jar，1.21.1/1.21.11 → fabric-neoforge jar（libs/ 被 gitignore，CI 需下载步骤：Modrinth API 按 game_version+loader 查 file URL，Phase C）。

## 6. 风险表

| # | 风险 | 等级 | 缓解 |
|---|---|---|---|
| R1 | fabric 节点 DH 本地 jar 进编译 classpath | 低 | 消费 API 面（含工厂/注册口/EventParam 嵌套类）三 jar 零 MC 型（javap 实证），compileOnly files() 构造成立；max 测试=真机实例非 gradle dev，loom remap 问题域不触 |
| R2 | moddev 2.0.147 本地 forge 首跑需拉 NFRT（网络不明） | 中 | 三旁路：CI 产物直用 / TD_MIRROR 填坑 / forge 节点降 2.0.77（破坏 build-logic 统一，最丑） |
| R3 | 原版 TD 无世界判定 → 非 TD 世界误注册 | 低中 | generate 首调异常静默兜底（getRiverTerrainData 本就 throws Exception）+ Phase A 实测 |
| R4 | 1.21.11 ResourceLocation→Identifier 类名漂移；1.21.x 方法形态漂移（如 ResourceManager.listResources）未逐版核 | 低中 | 类名走 LogFilter 同款 replacements；方法漂移由节点首编报错暴露（显性错误自愈环） |
| R5 | 五节点 VANILLA 路空数据表现（LOD 空洞 vs 回退 DH 原生） | 待实测 | 影响 D3 选项；Phase B 实测后定 |
| R6 | （已闭 2026-11-27）1.20.1-fabric 原版 TD jar 已单独 javap，API 面与其余五 jar 一致 | — | — |
| R7 | vcsVersion 选择影响本地开发体验 | — | D1，可逆（一行切换） |
| R8 | 反射桥性能（每 LOD 列一次 convertHeight 调用） | 低 | MethodHandle invokestatic 与直调同量级；若实测有差再上局部缓存常量 |

## 7. 决策面板（待 max 拍板）

**D1 vcsVersion（IDE/活跃节点）**
- 甲 1.20.1-forge：与 v1.0.0/TEST 实例连续，对照回归最顺。风险=若 R2 卡死，默认开发节点废
- 乙 1.20.1-fabric：本地链最稳。代价=日常开发环境换 loader，forge 回归靠切节点
- **建议甲**：Phase 0 首跑立即检验 R2；若卡死且短期无解，切乙（成本一行，可逆）

**D2 依赖声明**
- 延续 v1.0.0 软依赖（mandatory=false + 桥哨兵），fabric 侧 modid=terrain-diffusion-mc 版 "*"
- **建议照此执行**（确认项，非选择题）

**D3 五节点水段降级深度**
- 甲 P0 壳静默：装了不炸，LOD 走 DH 原生 — 最便宜，五节点 1.1.0 等于占位
- 乙 P1 干地形：fetchHeightmap → LOD 有地形无水无色调 — 边际成本低（heightmap 搬运 + 现有列生成复用）
- 乙.5 P1+海平面填充：干地形 + elevation<0 列填水到海平面 — 与 vanilla 海洋语义天然对齐（不猜河流：河是 waterMask 驱动，启发式必漏，诚实降级）
- 丙 P2 海平面+色调降级再加深：错水面视觉风险大于收益
- **建议乙.5**；河流/色调 1.2.0 由 TDF 全版本移植根治（反射桥退役路线，见长期记忆"反射退役"）

**D4 发布流**
- 甲 沿用 v1.0.0 手动（CI artifact 下载 → gh release 上传）
- 乙 LogFilter 自动链：tag push → CI 验证版本 → git-cliff changelog → publishMods（只开 GitHub Release，Modrinth/CF 开关留空）
- **建议乙**：全矩阵产物只有 CI 能产（本地编不了 neoforge），手动从 CI 捞产物再传是无谓人工环；Modrinth/CF 不接（TDH 未上第三方平台）

**D5 实施节奏**
- 甲 分阶段（Phase 0→D，每阶段验收物明确，见 §8）
- 乙 一次全拉（骨架+桥+五节点全做完一起验）
- **建议甲**：单步验收防在错误地基上盖楼；Phase 0/A 主要在 v1.0.0 已验证行为上做等价迁移，风险最低

**D6 Forge 版本锚**
- 甲 47.2.30（v1.0.0 同链 + TD fork 同链，缓存命中）
- 乙 47.4.28（对齐 LogFilter）
- **建议甲**：换新无收益（TDH 不用 forge 新 API），同链省一次依赖解析

## 8. 实施阶段（D5=甲 时的展开）

| Phase | 内容 | 验收物 |
|---|---|---|
| 0 | 骨架落地：settings/build-logic/三模板/wrapper/CI，先激活 1.20.1-forge 单节点，源码原样（TD 直连暂留？→ 不，直连 TD 的 compileOnly 同步转桥，否则节点编译不过） | 1.20.1-forge stonecutter 下 build 绿 + jar 出产物 |
| A | TdHostBridge 落地 + dh/ 20 文件桥化 + 主类/TdConfig platform 化 | TEST 实例对 v1.0.0 行为等价回归（全功能路） |
| B | fabric 三节点编译 + DH jar 依赖姿势实证（R1）+ 1.20.1-fabric 运行实测（R5/R6） | 五节点 VANILLA 路行为定案 |
| C | neoforge 两节点 CI 全矩阵绿 | build.yml 六节点全绿 |
| D | 发布链（D4）+ 版本 1.1.0 + changelog | release 落地 |

注：Phase 0 与 A 实际有耦合（桥不落地则 TD 直连 import 在无 td_jar 的构建下不可编译）——若 max 希望更细的解耦，可将 0/A 合并为"骨架+桥+1.20.1-forge 等价回归"一步交付。