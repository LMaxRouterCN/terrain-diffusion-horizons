# Terrain Diffusion Horizons - GOAL-PLAN

## 一句话
接管 Distant Horizons 的 LOD 远距生成, 用 terrain-diffusion 管线批量推理直供数据点, 替代 vanilla chunk 生成+降采样, 数量级提速.

## 身份坐标
- 名字: Terrain Diffusion Horizons (= Terrain Diffusion 全名 + Distant Horizons 后半; 2026-11-14 max 定名, 前案 Distant Diffusion 因品牌可识别度不足被否决)
- modid: terraindiffusionhorizons
- 包名: com.lmaxrouter.terraindiffusionhorizons
- 目录: D:\Documents\mcmod\Terrain Diffusion Horizons
- 目标环境: MC 1.20.1 Forge + DH 3.3.3 (forge-fabric 版)
- 许可证: MPL-2.0 (全文 16726B, 自 S2a 737e510 起入库)
- 版本: 0.1.0 起, 三位式

## 依赖拓扑 (2026-11-14 max 拍板)
- 独立模组, 与 TD fork 仓库解耦
- compileOnly 软依赖 DH, 运行时在场检测注册 (先例: TD fork TerraBlenderSurfaceCompat)
- 用 Accessor mixin 钩 TD 内部类 WorldPipeline (com.github.xandergos 包)
- 目标兼容面: xandergos 原版 TD / 上游 fork / LMaxs fork 三方同签名 (未实证, S1 javap 验证)
- TD 侧零改动零 API 开口; 若 mixin 签名路线不可行, 升级方案 = TD fork 暴露 API (最后手段, 需 max 批准)

## 架构 (正交三件)
- core: TdLodTranslator - 纯函数, LOD 列坐标 -> 管线像素坐标 -> 数据点列, 零状态零副作用
- shell: TdDhGenerator - 实现 IDhApiWorldGenerator, 调度全交 DH 回调, 零轮询
- 注册外壳: DhCompat - DH 在场检测 + 注册, 不在场 = 功能静默关
- 配置: 播种式落盘 (先例: TD carver_altitudes.json)

## 尺度换算 (可行性报告实锤)
- 模型 native 30 m/px (world_pipeline_config.json); scale2 -> decoder 输出 60 m/px
- DH LOD detail level 6 = 64 blocks/列; 60 vs 64 每列 6.7% 偏移, 双线性插值吸收
- 更近档位 (16/32) 由 DH 自带 DOWN_SAMPLED 步骤处理, 本模组只供最粗档
- 一个 256px decoder tile 约 15km x 15km, 填数万 LOD 列
- 推理在 GPU (CMP 30HX, DirectML) 与游戏线程解耦

## DH API 素材 (3.3.3, 可行性报告 javap 实锤, S1 复验)
- 注册: DhApi.worldGenOverrides.registerWorldGeneratorOverride(IDhApiLevelWrapper, IDhApiWorldGenerator)
- 路线 A (采用): IDhApiWorldGenerator.generateLod + IDhApiFullDataSource.setApiDataPointColumn
- 路线 B (弃): AbstractDhApiChunkWorldGenerator chunk 级粒度, 对管线是浪费
- 数据点: DhApiTerrainDataPoint.create(detailLevel, blockLight, skyLight, bottomY, topY, blockStateWrapper, biomeWrapper)
- 能力声明: getSmallestDataDetailLevel / getLargestDataDetailLevel
- 生成模式: PRE_EXISTING_ONLY / SURFACE / FEATURES / INTERNAL_SERVER (本模组吃 SURFACE 档)

## 风险清单 (按杀伤力排序)
1. wrapper 获取 (最大不确定): 数据点要 IDhApiBlockStateWrapper / IDhApiBiomeWrapper 实例, API 未见公开工厂
   兜底 a: 反射 core 内部工厂 (钉死 3.3.3); 兜底 b: 拦截 DhApiBlockStateWrapperCreatedEvent 拿现成实例
2. DH beta API 漂移: compileOnly + 运行时检测双保险
3. 表面方块规则: LOD 列表面 (草/石/水/雪) 从 climate + height 推导, 规则引擎活
4. 联机拓扑: DH 远距生成在客户端, 模型 2GB 在服务端 -> 客户端带模型或走网络协议 (大工程, 二期)

## 阶段计划
- [x] S0 仓库 init + 本文档 (2026-11-14 夜, max 睡前授权: 取名 + 自主推进)
- [x] S1 侦查: 完成, 案卷见下 (mixin 整个不需要, 全公开面直调; wrapper 用 WrapperFactory_forge.INSTANCE)
- [ ] S2 骨架: Forge mod 工程 + DhCompat 空注册 + 烟雾启动 (网络配方: TD_MIRROR=1 + td-mirror.init.gradle)
- [ ] S3 wrapper 攻坚 (预留 1-2 天, 白天 max 盯场时打)
- [ ] S4 列填充 + 表面规则 (草/石/水/雪)
- [ ] S5 调优 + max 实测

## 待 max 决策 (醒后过目)
1. 名字撞名检查 (curseforge/modrinth, 我无网络把握)
2. 联机范围 (报告建议二期)
3. 发布渠道 + push 时机 (本地 commit 已留, push 全部等你)
4. DH 版本跟随策略 (3.3.3 之后有 stable 时升不升)

## S1 侦查案卷 (2026-11-14, javap/read 全实证)

### 数据获取链 (定案)
- 主入口: LocalTerrainProvider.getRiverTerrainData(i1, j1, i2, j2, withBiomes) - public static
  - 返回 RiverTerrainData: float[] elevation + float[] climate(5ch) + short[] biomeIndexes + byte[] waterMask + float[] waterSurface + width/height
  - 内部走 HydrologyProvider 共享缓存 (与 chunk 生成同源, 缓存命中白捡)
- 备选: fetchHeightmap (实例方法, 独立 region cache) / WorldPipeline.get (原始输出, 无水文学, 弃)

### 坐标语义 (定案)
- i/j 是块坐标, i=Z, j=X (fetchHeightmap javadoc 实证); scale 内部消化, 调用方只管块
- DH 侧坐标 x 在前 -> 翻译层换轴: TD.i=Z 对 DH.z, TD.j=X 对 DH.x

### 线程模型 (定案)
- 静态门面全走 INFERENCE_EXECUTOR 单线程 + SEED_LOCK 读锁, .get() 无超时
- DH executor 线程阻塞等 TD 推理线程: 正确形态, GPU 推理单流串行, seed 一致性免操心
- seed 变更走写锁排他 (changeSeedFromExplorer), 运行中换种子也能跟上

### seed-0 兜底陷阱 (风险, 已定防护)
- getInstance(): INSTANCE null 时不抛, awaitLoad 后以 seed=0 兜底 new -> 静默错误数据
- 防护: generateLod 入口对比 LocalTerrainProvider.getSeed() vs 注册时捕获的 world seed, 不符跳过本列
- init 后到会走 setSeed 分支自愈, 防护只覆盖窗口期

### Wrapper 工厂 (定案)
- WrapperFactory_forge.INSTANCE (public static final, common.wrappers 包 = core 内部非 api 面, DH 升版漂移风险, compileOnly 钉 3.3.3)
- getBiomeWrapper(String, level) / getDefaultBlockStateWrapper(String, level) / getAirBlockStateWrapper() / getWaterBlockStateWrapper(level)
- 字符串入口 + biomeIndexes short -> catalog key -> wrapper, biome 规则引擎 (原风险 #3) 作废

### S2 切分 (新决策)
- S2a: mod 壳 + DH compileOnly (发行 jar 现成) + DhCompat 空注册 + 烟雾启动 -> 不依赖 TD 构建, 可独立验证
- S2b: TdBridge + 翻译层 + 真实 generateLod -> 硬依赖 TD 构建产物 jar (compileOnly), 与 D7/D8 验收构建合并
- 原风险清单 #1 (wrapper 获取) 正式销案, #3 (表面规则) 大幅缩水 (水=waterMask+waterSurface, 群系=biomeIndexes, 剩: 雪线/表面方块选择的薄层规则)

### 剩余待验证 (写码时运行时实测)
- [ ] setApiDataPointColumn(int, int, List) 参数序 (javap 无参数名, 疑 x,z; 运行时打印验证)
- [ ] WorldScaleManager 非 TD 世界行为
- [ ] DH generateLod detailLevel -> 块区域换算
- [ ] generateLod 跳过列时 DH 的行为 (保留旧数据 or 空)

## S2a 案卷 (2026-11-14 夜, 文件落盘)
- 结构: 单项目扁平 (仅 Forge 1.20.1; 无 multiversion/无 fabric/无 mixin/无 AT/无 ONNX)
- 构建链: ModDevGradle legacyforge 2.0.77 + parchment 2023.09.03 + Java 17, 与 TD fork 刻意同链同版本
  -> 插件/依赖/parchment 全命中 F:\MOVED\.gradle 缓存, TD_MIRROR 四件套直接复用, 零新增网络需求
- compileOnly 双 jar: dh_jar + td_jar 路径走 gradle.properties (正斜杠), S2a 挂上不消费, S2b 起吃
- reobfJar: jar finalizedBy, 1.20.1 Forge 生产 SRG 命名 (TD fork 同姿势)
- DH 挂钩姿势: mods.toml 软依赖 + 代码侧 ModList.isLoaded 双宿主检测 (缺席静默闲置)
- 烟雾启动 = 裸 runClient (不带 DH/TD): 验证壳 + mods.toml 解析 + 无宿主退化路径
- 待验证 (S2b 运行时): DH modid 是否 "distanthorizons"; TD fml id "terrain_diffusion_mc" 已从源实证
- 遗留: 主线等 max 重测 (案 II yBottom=4032 修复已提交+部署, 哈希见 git log, 验证清单见下方案 II); 副线: .gitignore (libs/, build-last.log) / .agent 三文件处置 / GitHub 建仓三连问, 均待 max 决策

## S2b 前置 API 签名案卷 (2026-11-14 夜, javap 实证)
- generateLod 全签名: generateLod(int x, int z, int minX, int minZ, byte detailLevel,
    IDhApiFullDataSource, EDhApiDistantGeneratorMode, ExecutorService, Consumer<IDhApiFullDataSource>)
    返回 CompletableFuture<Void> (参数名是猜测, 排序实证; [待验证-S2b 运行时])
- DhApiTerrainDataPoint.create(detailLevel, blockLight, skyLight, bottomY, topY, blockStateWrapper, biomeWrapper)
    静态工厂唯一入口 (构造器私有), 7 字段全公开 final
- DhApi.worldGenOverrides: IDhApiWorldGeneratorOverrideRegister 实例字段 (S1 已查注册器: DH.isClientOnly() 检查 + currentLevelWrapper != null 后 register)
- IDhApiWorldGenerator 抽象方法仅 2: preGeneratorTaskStart() + close(); generateLod 为 default, override 才有产出
- IDhApiFullDataSource 写面 (setApiDataPointColumn) 待 S2b 开工首读
- 彩蛋: DhApi.HEY_YOU_YOURE_FINALLY_AWAKE 字符串常量, 验证回调可用

## S2b 侦查案卷 (2026-11-15, javap + TD 源码全实证, 定案版)

### generateLod 全参数 (TestGenericWorldGenerator LVT 实名 + WorldGenerationQueue 调用点互证)
- 签名: generateLod(int chunkPosMinX, int chunkPosMinZ, int posX, int posZ, byte detailLevel,
  IDhApiFullDataSource dataSource, EDhApiDistantGeneratorMode mode, ExecutorService pool,
  Consumer&lt;IDhApiFullDataSource&gt; resultConsumer) → CompletableFuture&lt;Void&gt;
- detailLevel 是 API 级 = core 级 - 6 (调用点实证 getDetailLevel-6); API dl0 = 64 块/列
- chunkPosMin 单位疑 chunk(16块), posX/posZ 疑数据源 min 角块坐标 → 运行时首调日志定案
  (换算集中在 TdLodTranslator 单点, 联调时一改全改)
- 接口 default 体抛 UnsupportedOperationException, 必须 override; preGeneratorTaskStart/close 抽象必实现

### 列写入协议 (官方 generateInternal 黄金模板破译)
- setApiDataPointColumn(x, z, list): x/z 为数据源内局部索引 [0, getWidthInDataColumns())
- 列内 list 自底向上无缝平铺; 点七参 (detailLevel, blockLight, skyLight, bottomY, topY, block, biome)
- 官方双点: 实心 (0,0,15,0,h) + 空气 (0,0,15,h,顶); 顶用 levelWrapper.getMaxHeight() 不抄硬编码 256
- 全列填完后 resultConsumer.accept(dataSource) 恰一次; 异常时不调 consumer 直接 return
- wrapper 按字符串获取会抛 IOException, 官方整个包 try-catch

### 注册链 (TestWorldGenBindingEvent 字节码实证)
- DhApiEventRegister.on(DhApiLevelLoadEvent.class, listener) 挂事件
- onLevelLoad(param): levelWrapper = param.value.levelWrapper
- DhApi.worldGenOverrides.registerWorldGeneratorOverride(levelWrapper, generator) — 静态字段 DhApi.worldGenOverrides (非 Delayed 系)
- levelWrapper.getWrappedMcObject() → ServerLevel: 维度过滤 + worldSeed 捕获入口

### wrapper 入口 (修正 S1 的 WrapperFactory_forge 方案 → API 面优先)
- DhApi$Delayed.wrapperFactory 静态字段: getBiomeWrapper(String, level) /
  getDefaultBlockStateWrapper(String, level) / getAirBlockStateWrapper()
### 档位体系与 TDH 策略 (本轮修正)
- EDhApiDetailLevel 实值 (core 级): BLOCK=dl0/1块, CHUNK=dl4/16块, REGION=dl9/512块
- TestGen 声明 [0,12] API 级 = core [6,18] 全接 (测试姿态)
- TDH 策略: 只供 API dl0 (64 块/列), 粗档交 DH 原生 DOWN_SAMPLED (细→粗)
  - 理由: 粗档直查 TD = 2^(dl+6) 宽密集块级矩形, dl6 即 16384^2 样本 climate 5ch 直接 GB 级爆内存,
    TD 无 stride 稀疏查询接口; dl0 一个数据源 = 4096^2 块 ≈ 2 个 hydrology tile, ~200MB 短命可接受
  - 信息保真: TD 有效分辨率 30m/px (scale1), 64 块采样 ≈ 2:1 欠采样, 无实质损失
  - largest=0 声明下 DH 对粗档的 DOWN_SAMPLED 行为未实证, 运行时验证; 不行退 [0,12]+分块查询兜底

### TD 侧数据链 (fork 源码实证)
- getRiverTerrainData(i1, j1, i2, j2, withBiomes): i=Z, j=X, 块坐标 (fetchHeightmap javadoc 原文)
- RiverTerrainData: elevation float[](米!) / climate float[5ch] / biomeIndexes short[] /
  waterMask byte[] / waterSurface float[](米) / width(X向) / height(Z向); 一维行主序 idx = z*width + x
- 值为海拔米, 方块 y = HeightConverter.convertToMinecraftHeight(short):
  正值 m/resolution + 63; 负值 -sqrt(|m|+10) + sqrt(10) - 1 + 63; resolution = native30/scale
  (直接复用 TD 类, 不重写公式防漂移; float→short 转换精度 &lt;1m 无害)
- getSeed() vs ServerLevel.getSeed(): seed-0 兜底防护 (getInstance 窗口期静默错数据风险)
- WorldScaleManager.isTerrainDiffusionWorldActive(): TD 世界现成判定, 注册守卫用
- TerrainBiomeRegistry.instance().keyForIndex(short) → Settlement.key()/fallbackKey()/isRiver()/
  isFrozenRiver(); biome_catalog.json key = 标准 ID (minecraft:plains) — S4 消费
- 阻塞语义: submitToInferenceThread().get() 无超时, 在 DH 池线程阻塞等 GPU 推理, 正确形态

### S2b 实现范围 (修正: 水提前进 S2b; 真群系/表面规则 = S4)
- 水提前理由: withBiomes=false 时 waterMask/waterSurface 随查询白送 (buildRiverTerrainData 源码实证),
  一个 if 分支换烟雾测试直接可见河流; 案卷旧文"水=S4"作废
- getReturnType() 必须 override 返回 API_DATA_SOURCES (default 是 VANILLA_CHUNKS, 不改则 DH 分流到
  generateChunks, generateLod 永不被调 — 本轮 javap 实证 default 方法体)
- mode 过滤 (S2b 姿态): SURFACE/INTERNAL_SERVER 干活, FEATURES/PRE_EXISTING_ONLY 跳过 (联调日志定案)
- 首调日志 dump generateLod 全参数 (posX/posZ 单位 + 实际请求档位定案用)
- seed 不符 → 跳过本数据源 (不调 consumer), 日志限流

## S2b 进度
- [x] 侦查封箱 (本案卷)
- [x] TdLodTranslator (纯函数: DH 参数 → TD 查询矩形; 列 → 中心块采样)
- [x] TdDhWorldGenerator (generateLod = runAsync 壳 + generateInternal 真逻辑)
- [x] DhCompat 真注册 (LevelLoad 事件 + 守卫过滤 + worldGenOverrides)
- [x] TdConfig (JSON 三键)
- [x] 烟雾 → max 已实测 TEST 联跑 (2026-11-15): 开机雷根修 6ba4e32 (versionRange [2.3,9.4)); 实测暴露远距零生成 → 已定案 2026-11-15 05:12 首调日志: mode=FEATURES 被守卫 2 静默拒 (DH 队列 mode 直传 config chunkGeneratorMode, 默认 FEATURES, 合法值无 SURFACE → 守卫 SURFACE 分支为死分支, 黑名单反拦默认流量); 修法: 守卫 2 反转白名单只拒 PRE_EXISTING_ONLY; 已修+部署 TEST, 待重测; build 绿链: fc5aa05 + 1770612 + 6ba4e32 (3e5f985 假绿案见 memory 080)


## 2026-11-15 07:10 · 数据正确性案根因定案 (S2b 重测轮, max 睡眠期间完成)

**重测结果**: LOD 显示 = 全链路通, 零生成案正式结案。新症状: 地形重复 / 网格不对齐 / 冲天石柱 / 精细度坏 / 部分块闪现闪消。

**根因 (双重 64 倍, 三路独立实证)**:
1. pos 单位错: generateLod 的 posX/posZ 单位 = 数据源边长(块) = 2^(apiDl+6), dl0 即 64 块, 不是块坐标。
   证据: (a) WorldGenerationQueue 调用点字节码: DhSectionPos.getX/getZ, 核心dl = apiDl+6, 段坐标 1 单位 = 2^核心dl 块; (b) DhWorldGenerator.generateLod 开头 powerOfTwo(apiDl+6) = 数据源边长; (c) 双会话首调 chunkMin/pos 比值恒 4 (chunk 16 块 x 4 = 64)。
2. span 错: FullDataSourceV2 恒 64x64 数据列, dl0 列宽 1 块, 总边长 64 块。旧代码 span = columnWidthBlocks x widthInColumns = 4096, 大 64 倍。

**症状映射**: 约 16 个数据源全查原点附近同一 4096x4096 区域 (pos 未乘 64, 值仅 20 上下), 写入循环只取返回数组左上 64x64 角落 -> 每块 LOD 贴同一片地 = 重复+错位; 错位数据下采样 = 精细度坏。冲天石柱当时推测"模型边缘垃圾高度", 已改判 (见下方案 II: 实为 yBottom 4032 回绕, 元案独立 bug)。放大消失/闪现闪消未归因, 案 II 修后复查。

**修法 (已应用 d759a33, 已构建部署, 重测验证生效 2026-11-15 20:11 会话: 首调乘 64 精确落 chunkMin, 每 tile 自采区域, 生成提速)**: TdLodTranslator.dataSourceBlockBounds:

    int size = columnWidthBlocks(apiDetailLevel); // 数据源边长(块), dl0 = 64
    int bx = posX * size;
    int bz = posZ * size;
    return new int[]{bz, bx, bz + size, bx + size};

widthInColumns 参数保留 (dl>0 时列宽 2^dl, 未来扩展); 建议同时在生成器加 data.width 与 cols 一致性校验。

**明早验证清单**: (1) 修后重测: 重复/错位应消失 (2) TD 64x64 小查询的 data.width 契约 (应 = 64) (3) i/j 轴序 (Z,X) 视觉实证 (4) 残留症状单独再评 (5) 单查询采样 16.7M -> 4K, DH 生成速率应显著回升。

**环境事实存档**: 06:40 会话 mode=FEATURES (守卫 2 放行路径实证), ds=FullDataSourceV2, 全程零 warn; 世界 105 sqlite 5.5MB; latest.log 06:54:59; java 已退出。

---

### 数据正确性案 II: yBottom=4032 冲天石柱 (2026-11-15 夜, memory 092)

**重测 (20:11 会话, max 开新世界 seed=3306015219772967962, 世界 105 基线保全)**: 坐标修复现场验证生效 — 首调 pos=(21,-26)x64 精确落 chunkMin=(84,-104), 每 tile 自采区域, 新世界 DH 库 28MB (105 全生涯 5.5MB), max 体感"更快"。但症状主体仍在: 冲天石柱遍地且更快。

**根因 (实证)**: 生成器实体段 bottom 喂 levelWrapper.getMinHeight() = -64 (主世界); DH 存储层 y 为 12 位无符号, -64 回绕 = 4032 (-64 & 0xFFF; 孤儿值 4033 = -63 & 0xFFF 同律); bottom(4032) > top(64~82 原样入库) 几何倒挂 → 主渲染路径画 y70~4032 冲天石柱 (柱顶随地形起伏, 柱底钉 4032), 邻接数据加载路径抛 "Negative y size for the renderDataPoint" (14.6 万条/13min ≈ 10MB/min 刷屏, Y-:4032 占 99.996%)。旧会话同错 10.4 万条 = 元案独立 bug, 与坐标修复无关; 坐标修复使坏 bottom 从集中一片变遍地 = "更快"闭环。官方模板 (0,h)+(h,顶) 的 0 是承重契约 (存储 y 非负), 偏离踩雷。

**修法 (已应用 bff0ce4; 2026-11-15 22:14 部署, javap 验尸真绿)**: TdDhWorldGenerator.generateInternal: 新增 dataBottom = max(minY, 0) 作实体段底; solidTop/waterTop 钳位下界 minY → dataBottom; 顶保持绝对坐标 (实证正确)。钳位保证 bottom ≤ top 恒成立。y<0 区间不写段 (地下不可见, 与官方模板同构)。

**部署与验尸证据 (091/090 证据原则)**: 四件套配方构建 (TD_MIRROR=1 + GRADLE_USER_HOME=F:\MOVED\.gradle + JAVA_HOME=zulu-17 + TEMP/TMP=D:\temp) 20s BUILD SUCCESSFUL, 13KB jar 部署 TEST mods (mtime 2026-11-15 22:14:22); javap 直验部署物 (mods 里游戏实际加载那份, 非 build/libs): getMinHeight:()I → iconst_0 → invokestatic Math.max:(II)I → istore dataBottom, 反汇编存 D:\temp\tdh-javap.txt, 排除假绿 (080 前科)。构建链绕路两轮根因 = exec 环境缺四件套 + 通道假读数误导 (DNS 污染本身是真坑但非本案死因), 教训入 memory 093。

**案 II 验证清单 (重测看点)**: (1) Negative y size 刷屏应归零 (2) 石柱应消失 (3) 地形高度正确 — 若整体下沉 64 = DH 语义实为相对 y → 顶转相对 (分支预案, memory 092) (4) 重复/错位/tile 复制粘贴感复查 (石柱 bug 曾主导视觉, 修后才能判) (5) 放大消失/闪现闪消若残留 = 独立案 (6) DH 生成速率维持回升。

**案 II 重测终局 (2026-11-15 深夜, max 实测通过, 案销)**: 视觉问题全清 — Negative y size 刷屏归零, 石柱消失, 复制粘贴感/错位无残留; 生成速率 500 chunks/sec, 87% 时间满速, ETA 30min (原版 RD5 + DH RD512 全图完成)。看点 (3) 分支预案命中: LOD 整体矮 ~64 → DH 存储层 y 语义 = 距世界底偏移 (与 bottom=0 契约自洽), 待小修: 顶转相对 (top - minY)。新独立案: 地表方块全石头 (裸 DH 无此问题; 疑 TD 管线只输出高度图、表面方块类型未喂, 根源待查证后定论, 勿提前下结论)。
### 案 III: LOD 整体矮 64 (案 II 看点(3) 分支预案命中, 2026-11-16 00:18 修复, memory 095)

**根因**: DH 存储层 y 语义 = 距世界底偏移 (相对 y), 与案 II 的 bottom=0 契约互证 — bottom=0 被解释为世界底而非绝对 y=0。案 II 修复时 top 保持绝对坐标 → 渲染位置 = 世界底(绝对-64) + 绝对y → 整体矮 |minY| = 64。

**修法 (08606e2, 已部署 TEST)**: generateInternal 内全部 y 统一转相对 (yRel = yAbs - minY):
- dataBottom = 0 (相对语义: 0 即世界底, 主世界对应绝对 -64)
- maxY = getMaxHeight() - minY (主世界 384)
- solidTop / waterTop 各 -minY (clampY 钳位域随之相对化)

**证据链 (090/091 原则)**: diff 三 hunk 逐字验证 → 构建 35s 绿 (schtasks tdhb1115) → 产物 13123B → 部署 MD5 双端一致 (F531D151AA2B2313570C2CAECFCD421A) → javap 直验部署物: 两处 convertToMinecraftHeight 后均见 iconst_1 iadd + iload minY + isub + clampY (偏移 425-440 / 471-486), 旧 jar 同检索零匹配 → push fa60d99..08606e2 → 回滚锚 D:\temp\tdh-010-s2b.bak。

**重测清单 (待 max)**: (1) 必须新世界或删旧世界 data\DistantHorizons.sqlite — 旧库缓存矮64 LOD, DH 不重刷已生成数据 (2) RD5 真实地形与 LOD 衔接地平线高度差应归零, 水面高度同查 (3) 生成速率应不变 (y 改动不碰 xz/数据量) (4) 若仍不对: 嫌疑 convertToMinecraftHeight 本身或 top+1 边界语义, 拿具体坐标点高度差逐一对。

### 案② 地表全石 定性与选项 (2026-11-16, 呈 max 待答)

**定性: S2b 设计债, 非 bug**。TdConfig surfaceBlock 默认 minecraft:stone (S2b 占位, 注释明写 S4 换真数据); 本模组走高度图翻译, 方块类型天然缺席, 裸 DH 逐 chunk 扫真实方块故无此问题。TD 查询面 (getRiverTerrainData) 侧 waterMask/waterSurface 随 withBiomes=false 白送, 但方块类型不在输出里。

**选项 (2026-11-16 夜呈报, 未答不动)**: 0 实例 config 改 grass_block (零代码, 全图均匀草绿) / a 高度启发式假数据 (水下沙-低地草-高山石-山顶雪, ~25行, 视觉可信, 算 S2c) / b TD 真群系 (withBiomes=true + keyForIndex 映射, S4 正主, 查询负载 ~3.5 倍) / c 保持石头等 S4。

## 2026-11-16 02:30 · 案①+案②α 双修落地 (commit 923275a, 部署+验尸全绿)

**案① (LOD 顶面高 1 格) 定案与修法**:
- 根因: convertToMinecraftHeight 语义 = "第一个空气 y" — density 函数数学 / FeaturePlacer 使用姿势 / mixin 注释 /
  DH 半开区间端点 / 实测高 1 格, 五证合一; 旧码 +1 属双重补偿 → LOD 实体段整体高 1 格。
- 修法: solidTop / waterTop 两处删 +1。
- 字节码验尸 (javap -p -c 直验部署物): convert 调用点 (偏移 450/506) 后直接 iload+isub, 无 iconst_1 iadd;
  局部槽 12→13 (withBiomes 新局部) 佐证验的是新码。

**案②α (群系驱动表面方块/色调)**:
- TdSurfaceBlockMap (新): 65 群系全表 (主导表面/水下顶部/冰盖三元组), vanilla surface rule 的
  "LOD 输入可达分支" 剪枝复刻 — 数据 (biomeIndexes) 与规则 (群系->主导方块) 均与 chunk 生成同源;
  NETHER/END/CAVE 16 条纯防御 fallback。
- TdConfig: +useBiomeSurface (withBiomes 门控; 内存 ~520MB vs ~150MB TEST 实测; false 一键退纯几何),
  +surfaceBlockOverrides 稀疏覆盖 (仅地表字段); surfaceBlock/fillerBiome 降为 fallback。
- TdDhWorldGenerator: withBiomes 门控查询; biomeIndexes → keyForIndex → ColumnStyle (ConcurrentHashMap 缓存,
  DH 池多线程, 良性竞争); 水列顶部用群系水下方块 (河床/海床); 冻河/冻洋水段顶换冰; 群系 wrapper 进
  data point (DH 远距渲染吃 biome tint, 色调随群系)。
- API 风险预杀: 编译期 td_jar 与 TEST 部署物 MD5 双端一致 (5314B5B7...), javap 部署物 keyForIndex/instance
  全 public → 编译面=运行面, NoSuchMethodError 不可能。

**部署与验尸证据链 (090/091 原则)**:
- build 37s 真绿 (EXIT=0 + 大小写敏感 BUILD SUCCESSFUL + mtime, 080 假绿前科不复犯)。
- jar 13123B → 18090B; MD5 SRC=DST=70FDE76E5E55B93CE41CC79655308900; 回滚锚 D:\temp\tdh-pre-alpha.bak
  (F531D151... = 08606e2 版原部署物, 血统可溯)。
- zip 字节级直搜: 表类 grass_block/orange_terracotta/minecraft:ice 全 True;
  Generator minecraft:ice/keyForIndex/surfaceBlockOverrides 全 True。

**重测指引 (max)**:
- 必须新世界, 或删 saves\<世界>\data\DistantHorizons.sqlite (LOD 缓存不刷新, 旧数据掩盖新生成)。
- 验收: 案① LOD 顶面与近处真实地形齐平; 案② 草原绿/沙漠黄/雪原白/恶地橙 + 远景色调随群系 + 冻河冰面。
- 观察项: TerrainBiomeRegistry 懒 init 双载 (评估低风险, 首报重测日志); 内存峰值 (true 档 ~520MB 量级)。

**本轮事故与遗留**:
- 指令格式事故三起 (12 条 replace 双块未闭合全灭 / 部署块孤立标签毒化 / memory+remember 内容嵌标签截断),
  全部零副作用恢复, 教训入 memory 099/100。
- .gitignore 工作区损毁 (注释丢失/条目丢失/粘连; 非本会话所改, 疑框架手笔), 未 commit 未恢复, 待 max 定夺;
  副作用: libs/ 与 build-last.log 脱离忽略名单 (status 挂未跟踪)。

## 2026-11-16 凌晨 · 案②α 表面审计全案 (侦查关门, 8 项待 max 拍板, 未动一行)

### W 水判定双嫌疑 (必修)
- 嫌疑一 (边缘水): waterMask 值 1-7 是抗锯齿格, TD chunk 侧对 <8 的水格跳过不落地,
  本模组现码 (waterMask[idx] != 0) 照收 → LOD 河道边缘比 chunk 宽一圈
- 嫌疑二 (幽灵水): waterSurf 为 NaN 时 (short)NaN = 0 → convertToMinecraftHeight(0) = 63,
  地形顶 < 63 的列凭空多出一段水到海平面, 高发河道边缘带
- 修法 (一行): fluvial 判定改 (waterMask[idx] & 0xFF) >= 8 && Float.isFinite(waterSurf[idx])

### O 干海床 (定案, 建议必修)
- 根因: BiomeClassifier 源码 isOcean = elevation < 0f + 注释明文海洋 cell 的 elevation
  是负米海床深度 (deep_* 门限 < -250) → Generator 负值走压缩曲线 (-250m → y49),
  上叠空气 → LOD 海洋 = 渲染 gravel/sand 表面的巨型干坑; Generator 全文 318 行零海平面处理
- y63 海平面三路实锤: HeightConverter / ScaledAltitude / ReefSpires / SeaStack 四常量全 63;
  FarLookupHeightMixin 撞水返回 max(surface, 63) 行为证明; 0m ↔ y63 恒等锚点 (任意 scale 不变,
  负海拔压缩曲线最小落 y62 → 海洋列水段恒 >= 1 格, 无零厚度边角)
- 修法: oceanCol = elev[idx] < 0f → 水段 [海床, seaTop]; seaTop = convert(0) - minY 循环外常量;
  与 fluvial 互斥 (applyRiverBiomesFromWindow 对 ocean cell continue), 防御取 coverTop 最大;
  frozen_ocean 冰盖走现有 iceCover 免费生效
- 遗留矛盾: max 实测未报干海床 (测试区无海 or 未到海边, 信息在 max 手里)

### A1 river 表行 (必修)
- river / frozen_river 表行 sand → grass_block (vanilla 河群系河岸是草, 河床归 C 或水下字段)

### A2 注释纠错 (必修)
- 表 L29: underwater 字段 "河床/海床" 注释失真 (当前仅 fluvial 水列生效; O 批后海床才真走此字段)
- 表 L55: old_growth podzol 注释错 (podzol 属 feature 层表述需修)
- 表 L110: 河流段注释错
- Generator 侧 "1=水下" 注释同步修

### B1/B2/B3 (拍板项)
- B1: snowy_plains / snowy_taiga 保 snow_block (建议保)
- B2: snowy_beach → sand (倾向改)
- B3: old_growth → podzol (倾向改)

### C 河床分档 (建议做, ~5 行)
- fluvial 水列底段: strength < 72 → sand (弱水经验配比 沙 62.5% 砾 37.5%),
  >= 72 → gravel (强水 砾 85.2% clay 14.8%); strength = (waterMask[idx] & 0xFF) 与 W 共用;
  需 resolveWrappers 加 gravel/sand 两 wrapper (per-column, 不进 styleCache)

### 三耦合 (拍板联动)
- 表 L29 underwater 注释 ↔ O: O 批 = 注释天然对, 不批 = 必改
- river.underwater 字段 ↔ C: C 批 = 死字段 (注释即可), 不批 = 应改 gravel
- 对称性: O 杀 ocean.surface (海洋列全水列), C 杀 river.underwater, 落地后表语义干净:
  surface 管旱地 / underwater 管海床 / fluvial 河床归强度; 底段优先级 fluvial > ocean > surface

### 落点行号 (已锁定, 拍板后纯机械执行)
- 表 TdSurfaceBlockMap (152 行): L29 / L55-57 / L72-77 / L78 / L110-112
- Generator TdDhWorldGenerator (318 行): L189-235 区水判定流 + resolveWrappers

### 8 项决策面板 (待 max 回字母组合)
W 必修 / A1 必修 / A2 必修 / B1 建议保 / B2 倾向改 / B3 倾向改 / C 建议做 / O 建议必修
回复后执行: 改 → build 三判据 → commit 前验 diff → 部署 MD5 双验 → javap → push

### 其他遗留
- chunk 强制薄流层 LOD 缺失 = 已知损失, 不追
- .gitignore 工作区损毁 (前轮遗留, 待 max 定夺)

## 2026-11-16 早晨 · 案②α 审计执行落地 (8 项全批, 已部署 TEST 待重测)

### 执行记录
- max 拍板: W/O/A1/A2/C 执行 + B3 改 podzol + B1/B2 保 snow_block (B2 顶沙白雪归 snow precip 群系统一近似)
- 表: river/frozen_river surface 改 grass_block (A1); old_growth 系改 podzol (B3); underwater 注释改海床语义 (A2); 雪盖/河流段注释纠错 (A2)
- Generator: waterMask 0-255 强度语义 (>=8 有效, <8 边缘抗锯齿格) + Float.isFinite 双杀 (W); oceanCol = elev<0 填水段 [海床, seaTop] (O); 河床强度分档 弱水<72 沙62.5%/砾37.5%, 强水 砾85.2%/黏土14.8%, 空间散列键=世界块坐标 跨数据源稳定 (C); sand/gravel/clay 三 wrapper 懒取, per-column 不进 styleCache; close 三置空; 残留旧注释清理 (与新逻辑矛盾的两行)
- 构建: BUILD SUCCESSFUL in 47s, EXIT 0, jar 18575B (旧 18090B, +485B)
- commit 4d78783 (2 files, +52/-16)
- 部署: TEST mods 同名覆盖; MD5 双端一致 3BA214EF8BE07BB9A59B5E1BB822EFD9; 回滚锚 D:\temp\tdh-pre-audit-923275a.bak (旧版 18090B)
- javap 部署物直验: iand / Float.isFinite / fcmpg / imul x2 / sand+gravel+clay 字符串 / podzol x2 全中

### 重测清单 (TEST 实例)
- 前置: 新世界或删 saves 下世界 data 内 DistantHorizons.sqlite (旧 LOD 不带新表面)
- 看点: 河道边缘不再宽一圈 / 无幽灵水 / 近海干海床消失变海面 / 河床沙砾黏土混合 / 河岸草色 / old_growth 系暗棕 podzol

### 遗留
- .gitignore 已由 max 修复 (2026-11-17, 15 行标准列表)
- DH 版本议题销案: 实体从来都是 3.3.3, "2.3.2-b" 是 mods 内 jar 文件名误名 (memory 080/087)
- chunk 强制薄流层 LOD 缺失 = 已知损失, 不追
- mods 内 DH jar 已正名 DistantHorizons-3.3.3-1.20.1-forge-fabric.jar (去中文前缀, max 授权, 2026-11-17)
- .agent 三文件定夺: 入库, .gitignore 不加 .agent/ 条目 (max, 2026-11-17)
- 源码 L23 注释已更新: modid 实测验证 + 2.3.2-b 勘误注记
- README 双语正式版: max 过目通过, 两处手改用词已同步英文

---

## L 系立项案卷 (2026-11-18, max 批准"干吧", 出门期间自动模式推进)

### 立项与批次
- 可行性报告 (docs/feature-structure-feasibility.md) 五档全批, 顺序: L1 (半天) → L2 (卖点级) → L3 (先钉报告§5.3) → L4 (先钉§5.4, 树先行草殿后)。
- 配置基建提前为第 0 步 (所有档位开关的承载)。
- 旧阶段计划区 (S0-S5) 待统一梳理勾选, 本案卷为准。

### 配置迁移 (第 0 步, 完成 2026-11-17)
- 实况: night-config compileOnly 直用一次过, 未降 implementation; 实现三节六键 ([general]/[terrain]/[vegetation]), [structures]/[features] 节留给 L3/L4; 旧 JSON 检出仅日志提示。README 已同步。
- TdConfig: Gson+JSON (config/terraindiffusionhorizons.json, 五键) → night-config TOML。
- 新路径: config/terrain-diffusion-mc/terrain-diffusion-horizons.toml (与主模组同文件夹), 中文注释。
- 依赖: com.electronwill.night-config:core+toml 3.6.7 (gradle 缓存双版本 3.6.4/3.6.7 已实证), compileOnly 起步 (Forge 运行时自带), 联编失败降 implementation。
- 选 night-config 直用而非 ModConfigSpec: surfaceBlockOverrides 是动态 map 键, ModConfigSpec 不支持 (硬伤)。
- 播种式 + 坏文件不覆盖模式从现 TdConfig 平移; 旧 JSON 不自动迁移 (无存量用户, 检出 log 提示, 旧文件不删)。
- 节: [general] enabled / [terrain] surfaceBlock, fillerBiome, useBiomeSurface, surfaceBlockOverrides / [vegetation] coloring / [structures] async / [features] async, skipBelowSurface。

### 新配置键 (全部默认 true)
- vegetation.coloring: L1 植被上色总开关。
- structures.async / features.async: 异步开关, 关 = 同步模式 (地形 LOD 扣住, 等对应车道跑完一次性完整出图, 复刻 vanilla 完整性语义, 供以速度换视觉完整的玩家)。两开关独立成栅栏: 只关地物等地物, 只关结构等结构, 全关等全部。

### 执行架构 (已裁决)
- 两车道: Pass A 地形 (TERRAIN 步, 出了就渲染) + Pass B 结构/地物 (FEATURES 步, 独立低优先级线程池吃 A 完成队列, updateFromDataSource 增量 + 向父级传播)。
- DH 侧机械已确认: WorldGenerationQueue / FullDataUpdatePropagatorV2 / DelayedDataSourceSaveCache。
- 车道基建随 L4 引入, 增量式无返工; 同步模式跑炸走异常隔离 (catch + 黑名单), 栅栏不死锁。

### 沉没过滤器 [临时方案]
- 一切生成物位于该列 TD 实心表面高程以下的方块一律跳过。判据 = 列表面高程 (非海平面, 神殿不误杀), 与 FakeLevel.getHeight 同列缓存同校准。
- L4 落点 = FakeLevel.setBlock 咽喉 (y < 表面 → 丢弃且返回 true 假成功); L3 落点 = 折叠逐列裁剪; step 类别粗滤保留为省 CPU 第一道。
- [临时] 理由: 现状 TD 无地下数据, 地下看 LOD 侧面本就纯色/空; 地下数据路线提上日程时重审 (洞穴内可见结构部分会被吞)。开关进配置 (features.skipBelowSurface)。

### L1 植被统计近似 (完成 2026-11-17, 构建 13s 绿)
- 实现: TdVegetationMap (29 群系密度表, 逐条 def 实数, 非估值) + 干列树冠段; 确定性双散列 (命中散列对密度 / 高度散列折进 [heightMin, heightMax]), 同列永不跳变; 树冠段与水段互斥, 每列仍 ≤3 段。
- 配置: [vegetation] coloring, 默认 true; ColumnStyle 扩展 veg/vegBlock 字段 (resolveStyle 构造)。
- tint 侦查结论已入长期记忆 (标签 tint), 本节不重述。
- 事故: 树冠段抬 coverTop 后, 水段裸条件 (coverTop > solidTop) 在干列误发 → 树冠上叠同区间水膜; 修正 = 水段加 waterCol 门, 对旧路径纯等价 (coverTop 抬升点仅两水列分支, 均置 waterCol)。commit 前通读列循环自查抓获 — 编译绿不等于语义绿。

### 软默认 (待 max 过目, 不对即推翻)
1. 同步开关组合 = 独立栅栏语义。
2. 跑炸 = catch + 黑名单, 代价仅该 feature 缺席。
3. 可行性报告随首批代码一起 commit。

### 事故记录 (协作质量)
- 2026-11-18 两起: remember 标签损坏 → 短期记忆被清空后重建 (长期记忆 120); recon10 PowerShell 末行引号 typo → 脚本解析失败零输出, 重发修正。教训: 多行指令发出前核对标签配对与引号闭合。
- 2026-11-17 五起 (自动模式): ①构建裸跑漏 TD_MIRROR 四件套 (三犯, 089 剧本重演, 白耗一轮) ②README 中文河床条目措辞照代码注释脑补 (锚了未读区间) → replace miss ③两处行中子串当锚 (replace 匹配单位 = 整行) → miss ④树冠段抬 coverTop 未同步水段条件 → 水膜 bug, commit 前读全列循环自查抓获 ⑤日期漂移: 本案卷早期条目标 11-18, 系统时钟与文件系统 (jar mtime) 实证 11-17, 新条目以 11-17 为准 (旧条目不追改, 处置归 max)。教训: 未读区间不锚; 行锚必须整行; 语义改动前通读受影响函数全文。
- 2026-11-17 六起+讽刺一击: 发明不存在的 write 指令 (14 行全被当独立指令拒绝, 零副作用), 正主是 create; 且本条第一次补录时又拿行中子串当锚 miss — 写 "行锚必须整行" 教训的人自己犯之, 二次用整行锚才落。教训: 拿不准的指令名先 @@help fast; 锚, 整行, 无例外。

## 2026-11-18 · A批 L1 植被虚拟树格重构 (aad924c, 已部署 TEST 待重测)

- 旧 density 观感表退役 (回收站可恢复), 数据全源重推: vanilla worldgen json 三目录 (biome/placed/configured) + javap 类常量 (蘑菇茎/竹竿高/竹噪声).
- TdVegetationMap: TreeType + 池千分比 + VegStat{cell, radiusCells}; 29 群系; 权重和=1000 与覆盖充分性静态校验.
- Generator: cell 格哈希树 — 干段 + 悬空冠段 (锚树心干顶, conical 锥) + 竹噪声列层 (Biome.BIOME_INFO_NOISE 直引, chunk 中心采样) + 冠下缝显式 air; 段游标 cursor 无缝平铺.
- 近似声明全套入 javadoc. jar 28638B 部署 TEST mods (旧 jar .bak-20261118); 世界(6) LOD sqlite 移 D:\temp 备份 (其余 7 世界不动).
- 待 max: 重测 (悬空冠段渲染 = 全案唯一未实测项, 兜底 = 冠段贴地退化) + 三分支决定 (竹两层/蘑菇双倍茎/竹 chunk 块状采样).
- 事故: replace 旧文本凭记忆 miss 一发 (BROWN_MUSH 双倍茎), read 原文后二发落; 铁律: replace 旧文本只能来自 read.

## 2026-11-18 · B批立项 (设计稿待 max 过审, docs/batch-b-design.md)

- 车道 = 计算核心 (纯函数 region→段) + 调度外壳 (async 开关; false = 生成线程内联, 零等待原语); 缓存表 = 车道与 generate 唯一交界面.
- 里程碑: B1 骨架+两 async 键 → B2 oracle 撒点+locate 对照 → B3 视觉 (甲=不渲染等 L3 [推荐] / 乙=锚点色块, 呈 max 裁决).
- 待验 5 项见设计稿 §7 (B1 首件事 = DH 刷新 API javap). create 渠道截断事故: 头部 §0-3 未落盘 (3845 字符刀口), 分段补写中.

## B批: 异步车道 / L2 结构撒点 / TOML 配置 (2026-11-18 启动)

立项令 (max 2026-11-17, 逐字存档 [长期记忆: 123]): 结构和地物 LOD 与地形 LOD 分开不阻塞; 快的就快跑, 慢的就慢慢跑; 结构/地物异步单独两个配置项; 配置改 TOML 带注释; 挪进 config/terrain-diffusion-mc/; 关了 = 同步模式 (地形 LOD 生成前等地物结构全跑完才显示); 默认开.

- 设计稿: docs/batch-b-design.md — §10 侦查终稿 (DH 无主动刷新 API, 路径1判死; 数据面获取链全闭环: provider.queuePositionForRetrieval, 全 public 零反射)
- 范围: B批 = 车道基建 + TdStructureOracle (L2 撒点) + TOML + 同步语义; L3 结构组装 = C批; L4 逐株地物 = D批
- 架构 (设计稿 §2): 车道 = 计算核心 (纯函数, 无状态无锁) + 调度外壳 (async 开关唯一职责 = 决定核心执行位置); 缓存表 = 车道与 generate 的唯一交界面; 同步模式 = generate 调用栈内联, 零等待原语, 非跨线程等待
- B1 落地 (commit 816051d): dh/lane/ 五文件空载荷骨架 (LaneCore 接口 / LaneSegment record, 方块 ID 字符串 wrapper 转换留 B3 / LaneRegionKey 缓存键 / LaneManager 调度外壳: 自起池懒起 daemon + in-flight 去重 + 异常黑名单不连坐 / LaneManagers 两车道聚合绑配置四键) + TdConfig [structure]/[features] 四键与 TOML 模板两段 + DhCompat 追订 LevelUnload 清缓存 + generator seed 守卫后插桩 — cores 空恒短路, 行为与 A 批零差异 (B1 验收基线)
- 两点裁决执行记录: [vegetation] 段不动 (L1 花草 = 同步快路径, 开关归 [vegetation]); [features] 为 L3/L4 真地物车道占位; executor = 自起池 (懒起单线程 daemon; 与 DH 生成链解耦 + core 内部池版本漂移风险大 + 黑名单自包含) — 依据设计稿 §4.1/§4.2 + max 开工令执行, TEST 交付透明呈现, 可逆
- B1 验收 TEST 协议: ① config 播种两新段带注释 ② "车道"日志零出现 (cores 空短路) ③ LOD 零回归 (与 A 批同观感) ④ 退世界出现 "车道缓存已清"
- B2 预告: 刷新链路打通 (待验 #6: 已有 LOD 的 section 再 submit 是否短路) + TdStructureOracle 撒点 + /locate 同 seed 对照 (max 亲跑, 眼见为实)
- B3: L2 视觉 (设计稿 §6 甲/乙, max 未裁决; 推荐 = 甲: B批不渲染结构视觉, L3 一次到位真方块)
- 待验残留: #2 concentricRings 性能 (B2) / #3 多人 registry 同步 (B2) / #6 LOD 短路 (B2)

## B2: 结构撒点载荷 + 刷新链 (2026-11-20 落地)

- 侦查全闭环 (六轮): 撒点数学全字节码钉死 (potential / 四 reducer / 排除区递归), DH 刷新链全 public (SharedApi.tryGetDhServerWorld -> getOrLoadServerLevel -> getFullDataProvider -> queuePositionForRetrieval), 参数源 = 服务端 ResourceManager 读 vanilla structure_set json (fork 无覆盖 + 无 openloader 实证)
- 数学策略: 零复刻 — WorldgenRandom / LegacyRandomSource / setLargeFeatureWithSalt / setLargeFeatureSeed / evaluate 全 vanilla public 直调, 魔法常量一行不抄 (例外: mineshaft reducer 盐 10387320 为 vanilla 硬编码, 注释标字节码出处); /locate 对照从"验实现"降为"验参数读取"
- 载荷模型: sealed LanePayload permits LaneSegment / StructureHit; B2 = 坐标事实 (StructureHit: setName, chunkX, chunkZ), 零视觉 (设计稿 §6 甲/乙呈 max, B3 门)
- 文件: 新 6 (LanePayload / StructureHit / LaneRefreshHook / StructureSetParams / TdStructureSpreadCore / DhRefreshHook) + 改 3 (LaneManager 泛型换 LanePayload + 刷新钩子 + 完成日志 + unload 静音; LaneSegment 接口挂接; DhCompat 注册核心 + 参数装配 + 生命周期)
- 白名单 15 overworld 集合, namespace=minecraft only (模组 structure_set = 悬案 #3); 出局 4 (strongholds rings / end_cities / nether_complexes / nether_fossils)
- 刷新: encodeContaining((byte)(dl+6), 数据源中心块) 规避段网格半宽偏移疑云; provider 懒解析 (LevelLoad 时序未验, 规避); 生成器 DL 界 0/0 -> DH 仅 dl0 拉取, submitRetrievalTask 界检查天然放行
- 验收: 异步模式进世界 -> TDH-Lane 完成日志 (命中列表带 block 坐标) -> max tp 远 LOD 圈 /locate village -> 包含性对照 (oracle ⊇ locate; locate 含 TD 群系过滤, 过滤属 L3 层)
- 待验 #6 观察点: 完成日志后 LOD 是否刷新 (静止 = 短路证据, 退 canRegenerate 方案); #2 rings = 白名单跳过即销; #3 多人 registry = B2 只读 vanilla json 已规避单人侧

### B2 冒烟结论 (2026-11-20 02:4x 收口, 世界"新的世界(14)" seed=5303470317317397359)

- 六看点全 PASS: 撒点装配 15 集合 / 车道核心注册 / region 完成行格式 / 缓存命中 / 退世界清理 / 生成器注册 seed。TDH 错误行 0。
- 吞吐: 3702 region 约 6 分钟活跃期, 车道 1 核约 10 region/s, 事件链 (首调-线程池-完成流-缓存命中-清理) 全程贯通。
- 15 类型全命中, 数量级与 vanilla spacing 直觉一致 (buried_treasures 577 最多 / woodland_mansions 7 最稀 / villages 56)。
- locate 同源数学验证: oracle 撒点 villages@chunk(464,55)=block(7424,880) 与 vanilla locate 返回 [7424, ~, 880] 逐位相等 (正向硬证据); snowy 属 LOD 圈外 NOT TESTED 非失败 (locate 坐标可从 ChatComponent 日志行找回, LocateCommand 本体只记耗时)。
- 待验清算: #6 缓存复用方向实证 (tp 后 LOD 重拉 11 条命中); #2 rings 白名单已规避; #3 多人 registry 本阶段只读 vanilla json 未触碰。submit 短路方向 B2 无视觉通道可观 (结构零渲染), 留 B3。
- B2 = 坐标事实层收口; 结构视觉方案 (设计稿 §6 甲/乙) 留 B3 门呈 max 裁决。完整数据: docs/smoke-b2.md。

## 2026-11-20 05:00 · B3 主题空缺, 边界裁决待 max

- [长期记忆: 138] §6 裁决取消 B3 原主题 (视觉) 后, 剩余问题 = biome 过滤 (BF 滤) 归 B3 单独做还是并入 L3 (C 批)。选项分析: docs/b3-l3-boundary-decision.md (甲=并入 L3 推荐 / 乙=B3 单独)。
- .agent 三文件: 非悬案 — max 2026-11-17 已定夺入库, .gitignore 不加 .agent/ 条目 (GOAL-PLAN 案卷 grep ".agent 三文件定夺" 可查)。勘误: 前一条自称销 "待决策 5", 编号系臆造 (待决策节仅 4 条) 且属重复销案, 已改写; 备忘录 "薪火相传" 原话是 PokerAgent 框架 .gitignore 模板语境, 仅同向旁证。
- 自动模式边界: 准备工作全落盘, 不替决, 等 max 回 A/B。

## 2026-11-20 (max 归) · 裁决落定: 甲案, B 批收口, C 批开工

- max 拍板 (原话 "1干吧,4随便,其他不用管"): 甲案 = BF 滤 (biome 过滤) 并入 L3, B 批就地收口, B3 批号空缺。L3 主题 = biome 过滤 + 组装 + 剪影可见层 (原 B3 视觉并入, [长期记忆: 138])。选项分析存档: docs/b3-l3-boundary-decision.md。
- 同场销案: tdseedprobe 悬案 (max "不用管"); 备忘录 tdh 分区 "审查硬编码,配置化" 维持备忘录不动。
- commit 授权 "随便" = 本轮自行落; push 未提及 = 不推。

## 2026-11-20 22:4x · C1 侦查收口 (L3 开工前)

- 主题: L3 (BF 滤 + 组装 + 剪影) 开工前侦查, 全结论 docs/c1-recon.md; 长期记忆 142–145
- 三问: ① biome 谓词 = Structure.isValidBiome 单点查询 (起点→quart→getNoiseBiome→test), 构造 = structure.biomes()::contains 直传 generate 第十参 ② locate 走全链 → B2 oracle = superset 最终确认, L3 靶 = 与 locate 全量逐位一致 ③ Structure.generate 十参全 public, GenerationContext record 直构, 每 chunk 独立 random 流 (可并行)
- 增量: 多 entry 集合 5 个 (villages 5 / ruined_portals 7 / mineshafts·ocean_ruins·shipwrecks 各 2) 须复刻 setLargeFeatureSeed 加权消元, 逐轮与谓词交互, 全 w1 不免复刻; 谓词数据源 = 活 structure registry 对象 (tag 已解析, Forge 修改免费兼容); 高度权威 = 活 generator (LevelLoad 攥 ServerLevel) + beginFarLookup 会话 (fork 现成捷径: iterateNoiseColumn → TD heightmap 直答; 折损 = rivers/carving); ruined_portal_nether TD 源永不返回 nether → 自动淘汰
- 折损分层: 地表结构 ≈ 0; ancient_cities 类 = TD 地下补丁 (deep_dark/lush/dripstone) vs vanilla 3D climate 偏差 (未量化); TD 源 quart 自转 block / sampler 忽略 / DCL / tile 外 default→PLAINS
- 材料学: NFRT 三类 jar 地图 (decompile=SRG 源码 / recompile=mojmap class / mergeWithSources=mojmap 源码; CG.java 抽至 D:\temp\c1src\moj); vanilla worldgen json 固定落 D:\temp\van_wg_x (52 json); 坑: 跨行签名漏匹配 + token 搜前验 jar 映射风格
- L3 首日材料 (未读非决策): ChunkGeneratorMixin 全文 (locate 链 biome 疑有 coarse map 捷径, 影响 L3 预热设计) / TDBS 内 far-lookup 开关宿主方法
- 本轮本地 commit (不 push); push 时机归 max

## 2026-11-21 凌晨 · C 批完工静审 + fork 禁用案破案 (max 睡眠期间自动模式)

- C 批代码落地: L3 结构组装管线五件套 (StructureSetParams/SpreadCore/Context/SilentLevel/AssembleCore), commit 0790b59 [长期记忆: 146]; 链条: 753154f 侦查 → 3a210bd 设计稿 → 0790b59 实现, 全部 local 未 push (push 时机归 max)。jar 已部署 TEST mods (11/21 00:22)。
- fork 禁用案破案 [长期记忆: 148/149]: 11/19 三连 crash = 环境事故 (terrain-diffusion-models 路径当时为非目录体, Files.createDirectories 抛 FileAlreadyExists), 20:18 后已手动修复, 21:00 与 11/20 02:08 双会话模型 SHA 全 verified 实证; fork 源码 crash 后零改动。fork 被禁 = 02:18 收工后 TD 全家清场 (fork + 旧 horizons jar 双 zip 化), 与 crash 无因果, 解禁风险 ≈ 0。
- config 兼容排查: B2 时代播种 toml (11/20 02:08) 无 C 批新键 [structure] pad_chunks, night-config getOrElse 默认 16 宽容生效, 无害 [长期记忆: 150]; 若要新键带注释可见, 启动前删 toml 重播种 (当前文件全默认值零手改, 零损失)。
- 勘误 (协作质量): 曾据静态 import 判"不解禁启动即 NoClassDefFoundError", 实为主类 ModList.isLoaded 双守卫 → fork 缺席时 horizons 哑火不崩 (白跑一次, 日志可见 Terrain Diffusion=false) [长期记忆: 148]。
- 四决策悬置归 max: ① fork 解禁 (mods 下 rename 回 .jar) ② push 三 commit (DNS 污染环境, gh-cli 旁路待选) ③ mods 尸体清理 (.jar.zip 57696B 旧 B2 + .bak-20261118) ④ 实跑时机。
- 实跑 SOP 要点: 建议新世界 (防旧 DH LOD 缓存遮蔽) + 日志观察 + locate 对照 (与 B2 验收同构); 观察点细则实跑当轮重出 (含 C 批首验项: 结构剪影视觉 — B2 零视觉, 本批首次可见)。

## 2026-11-21 凌晨 · C批首跑验尸 + tick 通道根因修复 (23a36f1)

- 首跑实况 (world 15, 02:16-02:40): 管线全绿 (15 集合/28 entry/assemble 3709 region/0 ERROR 0 黑名单), 汇总 = 命中 132365 / 组装 27210 / 列段 920581, DH sqlite 90MB 落盘; 视觉验收未完成 (0 条 /locate, 剪影未问出).
- 根因: placeInChunk 失败 22495 次 (~45% 放置全灭) = TdSilentLevel tick 族 UOE 被液体方块踩爆 (模板放液体 → LiquidBlock.updateShape → scheduleTick → getFluidTicks UOE → 整 chunk 放置报废); 种类 = OceanRuin 10820 / Monument 8784 / Jigsaw(村庄) 1814 / RuinedPortal 975 / SwampHut 102; 日志洪水 65MB = 22495 异常 × ~19 行栈帧, 账全平; B2 冒烟无液体结构 → 绊线零响放行, 绊线设计本身无罪.
- 修复 (23a36f1, 已部署 TEST 78742B): SilentTickAccess<T> 嵌套类 (schedule 吞 / hasScheduledTick·willTickThisTick false / count 0), block+fluid 双通道单例 (沙砾下落走 block 通道), nextSubTickCount 改自增 long (ScheduledTick 构造参数层, 车道单线程下自增即唯一); 官方映射名 recompile_1ab23873 jar javap 实证; 难度/chunkSource/lightEngine UOE 留作绊线.
- 待重测: 直接进 world 15 不删 sqlite (车道会话级重算覆写; 残影则删 DistantHorizons.sqlite 重进); 靶 = placeInChunk 归零 / 列段 92 万跳升 / 日志回 MB 级 / 村庄剪影.
- push 冻结: ahead 13 / behind 2; 远端 = [English] 锚 + issue 260 链接共 4 行, 与本地 README 头部擦碰待解, max 验收后 rebase+push.

## 2026-11-21 清晨 · C批修复#2: 难度通道 (实体结构 finalizeSpawn 参数求值位)

- 二验数字 (placeInChunk 失败 22495→8329): RuinedPortal 975→0, tick UOE 归零 = 修复#1 实锤生效; 残余失败全为实体结构 (OceanRuin 3821 / Jigsaw 2597 / Monument 1905 / SwampHut 6), 根因 = getCurrentDifficultyAt UOE.
- 根因链 (decompile 5 现场实证): Mob.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), STRUCTURE, ...) 参数求值位 — Monument 远古守卫者 L1446 / OceanRuin 溺尸 L197 / SwampHut 女巫 L96+猫 L115 / WoodlandMansion L1056 / StructureTemplate 实体处理器 L404 (Jigsaw 村庄村民走此路).
- 修复: getCurrentDifficultyAt 返回静态 DifficultyInstance(NORMAL, 0, 0, 0) 快照 (构造器签名 recompile jar javap 实证); 难度值只影响 AI/掉落/装备, 哑世界实体蒸发无副作用面.
- "看不出区别"结案: DH realTimeUpdate 半径 256 chunks = 4096 格 > 最远村庄 3967 格, 渲染距离无罪; 主因 = 结构仍在第二层洋葱皮死亡.
- LevelWriter.addFreshEntity 状态: 本轮 javap 验明 (若 default false = 实体蒸发链天然闭合, 无需实现).

## 2026-11-21 上午 · C批·C-light 多段折叠 + B案贴地换色

- 动机: C 批首跑列段 92 万落盘但视觉 = 通天单色柱 (旧 columnTop 单段: 整列首块色, 腿/内腔/层全糊); 路/农田埋地无观感 (表面段与结构段零交互).
- C-light 折叠端 (AssembleCore.columnTop 全重写): 自顶向下单趟状态机 — 空气/structure_void 闭合段; 同块延伸; 异块且名额内 (segCount+1 < limit) 闭合+开新; 名额尽吞底 (块色保持段首, 保高不浮空); 空 section = 16 格空气同闭合 (塔尖/柱基同 id 不跨 section 误并); 列底 flush. limit = structureColumnSegments (默认 6); **limit=1 恰好复现旧单段 = 配置级回滚开关**. runBlock 用 Block 单例 ==, id 仅 emit 时取. 2026-12-03 变更: 配置键 column_segments 整删 — 段数上限取消, 每处异块切新段 (max 拍板: 完全还原), 吞底分支退场, limit=1 回滚开关随之消亡 [长期记忆: 214].
- 消费端 (TdDhWorldGenerator): structSegs 改 List[cols*cols] 列链 (dl0 块坐标与数据点 1:1 — TdLodTranslator 实证; 曾疑 dl>0 块偏移越界丢段, 证伪: 声明 [0,0] + 守卫拦非 dl0). 平铺: 倒读自底向上, sTop<=coverTop 跳过 (埋地/水下), 截断裁剪, 缝隙 air 垫 (DH 段堆叠不变量), wrapper 失败段降级 air.
- B 案贴地换色: 列内首个 segTop <= solidTop 段, 差 <= surfaceBlendDepth (默认 3, 负=关) → 表面 1 格结构色, 床段拆两截; 换色列禁花草帽 (修麦田混花); 水列不换 (海面语义, 沉船归 D 案). 白捡: 灯柱 = fence+torch 帽, 女巫小屋分层.
- 构建+部署: BUILD SUCCESSFUL 24s (唯一警告 = 树格遗留 BIOME_INFO_NOISE 有意 deprecation); jar 79828B 部署 TEST mods, MD5 双绿.
- 风险登记: wheat/cross 段抬列高 = 帽段事故同族 (cherry 14% 命中 → quad +56% → FPS 500→300 实测), 农田集区可能同量级; 备选 = cross 压制配置.
- 待实测 7 项: 小屋分层 / 灯柱 / 路色带 / 农田 wheat / 树两段 / FPS / 回滚开关. 实测路径归 max: A = 删 world15 库重算 / B = 新世界. TEST toml 已预置三键 (pad_chunks/column_segments/surface_blend_depth, 全默认值零行为变更), [structure] 段头注释同步正名 (旧文还停在"B1 骨架占位").

## 2026-11-21 深夜 · D批·埋地段三明治 (水下/埋地结构入渲染)

- 动机 (max 实测观感): 海里 monument/沉船全灭. 根因 = 平铺端 sT <= coverTop 整段跳过 — 水列 coverTop = 水面, 水下结构段必死; 埋地段同罪. 指令: 照做, 不要画蛇添足.
- 侦察定形: 基础段先写满 [世界底, 地表) 实心大段 → 字面删跳过 = 区间重叠炸段堆叠不变量 (帽段事故同族). 正确形态 = 三明治: 发射前自底向上铺埋地段 (sT <= envCover = 水面/地表快照), 床/水垫填缝, 平铺端跳过条件原样保留, 语义转"已发射".
- 改动三处 (Generator): ① 基础段 → 三明治循环 + 尾垫 (B案换色列顶格段让位 1 格防重叠; wrapper 失败降 air; 钳位/退化防御; 零埋地列输出与旧版逐字节等价 = 回归安全); ② 旧独立水段发射删除, 并入尾垫; ③ 平铺端仅改注释. 弃点: 帽上 1 格夹缝段; 窗口外顶格结构列花帽仍可掷 (B案既有边缘, 未动).
- 构建波折: TD_MIRROR 四件套漏设四犯 [长期记忆: 089, 药方在回执里只喂了 --offline], 白耗两轮; 四件套 + --offline 10s 绿. 部署 80876B (C批 79828B +1048B) MD5 双绿; world15 sqlite 149MB 删 (wal/shm 不在场); commit 68a0463.
- 待实测: ① 海里 monument/沉船 — 斜角/剖面看, 俯视 topmost 大概率仍水色 (DH 列式渲染顶面取色), 若俯视也不可见 → 迭代方向 = 水面换色 (B案水版, 改动极小); ② 山壁矿井/要塞剖面色带; ③ 村庄路/农田 scol 不回归; ④ FPS (埋地列段数 ~3 → 至 ~15); ⑤ 日志 grep gap/overlap + placeInChunk 基线对比.

## 2026-11-23 早晨 · E批·SpreadCore 频率门对调 (幽灵矿井走廊修复闭环)

- 动机 (max V6 实地五发后实测): DH 远景存在矿井走廊 (幽灵), vanilla 实际无对应生成 — 频率门撒点与真实生成不同源错位。
- 根因 [长期记忆: 163]: TdStructureSpreadCore 频率门 type_2/type_3 两 case 数学对调 — legacy_type_2 应为 setLargeFeatureWithSalt(seed,x,z,10387320)+nextFloat, legacy_type_3 应为 setLargeFeatureSeed(seed,x,z)+nextDouble, 原实现互吃错门。证据链三层互证: 字节码 BootstrapMethods + mojang 反编译源码 + V6 实地五发。影响面: vanilla 全数据包仅 mineshafts(type_3) 与 buried_treasures(type_2) 踩此两门, 一处对调双治; 宝藏侧依 max 拍板不验 (数学同源)。
- 修复: commit d016b21 (+10/-7) — 两 case 对调 + 各 case 内 [长期记忆:163] 引用注释 + javadoc 勘误 (标明 legacy_type_2 的盐, 勿再对调)。
- 构建波折 [长期记忆: 165]: 裸跑四件套漏设 = 第五犯 (089 药方在档知而不用); 补四件套后 --offline 仍死 = nashorn-core-15.3 (NFRT 传递依赖) 双 home modules-2 均无缓存, 此前 offline 快构建的隐含前提 = createMinecraftArtifacts UP-TO-DATE 不触发解析; 正解 = 四件套 + 在线 (repo.maven.apache.org 直连可达), 22s 绿。
- 部署: jar 80877B, MD5 对账过; 旧 80876B 备份 .jar.bak-20261123 (删否归 max)。新旧净差 1B = reobf 压缩巧合, 部署 hash 已对。
- 终验 (max 实测通过): /tp -1488 80 2620 (V6 五发位) DH 幽灵矿井走廊消失, 频率门计算与 vanilla 实际生成对齐, E 批闭环 [长期记忆: 164]。
- 遗留 (非阻塞): ① TdStructureAssembleCore.java 编译 deprecation 注记 (既有代码, 非本案引入, 未排查); ② .agent/ 三文件 git 常脏 (框架状态, 11-17 max 已定夺入库不 ignore, 本案未提交它们)。

## 2026-11-23 · F批·L4 地物装饰 (applyBiomeDecoration feature 步复刻)

- 动机: 远景 LOD 缺植被/雪 — vanilla 装饰流的 LOD 侧空缺。设计稿 docs/batch-l4-design.md (§1 源码全实证; §4 折损表 9 项显式声明)。
- 新增三件: TdBiomeDecorator (feature 循环复刻: setDecorationSeed 逐 chunk 确定流 / biome 集 quart 直采 / FeatureSorter 步表同源重建 / feature 级事务回滚+黑名单); TdDecorateLevelView (装饰态包装: 写入优先+空读回退近似背景两态 [y<envH 草 / y>=envH 空气, envH=MOTION_BLOCKING 与雪锚共缓存], writableBox 溢出护栏, 高度双键缓存); TdSilentLevel 增面 (本地 BiomeManager = NoiseBiomeSource 自持, obfuscateSeed 同 WGR 构造 — [长期记忆: 166] 药方落实, biome 查询全程车道线程私有, 拆 L3 透传真身的主线程 join round trip)。
- 决策五项落点: ①步集 A ([features].decoration_steps 默认 vegetal_decoration + top_layer_modification) ②帽段守卫 (花草掷点 colChain==null, L4 段列禁 L1 帽段) ③L3 随机源勘误随批修 (placeInChunk 构造 XoroshiroRandomSource, ChunkGenerator L278 同式, AssembleCore L153) ④TdVegetationMap 待 TEST 后退役 ⑤门 dl0 (decoration_max_detail_level 默认 0)。2026-12-03 变更: 该键整删 (>0 静默死区, 负数关闭与空步集冗余), 门控硬编码 dl0 行为不变 [长期记忆: 211]。
- 构建波折: 首编译 5 错 = 2 真符号 (EntityTypeTest / LevelData 包路径) + 3 级联; 修法 = 地面真值 (同接口面 TdSilentLevel 的 import 照抄 + moj 源文件自身 import 行), 14s 绿。
- 部署: jar 93016B 覆盖拷入 TEST mods (11-23 12:21); .bak-20261123 (80876B) = D 批 jar 仍为 mods 内回滚锚; E 批 80877B 无 mods 备份 (git d016b21 可重建)。
- 待实测 (TEST): ①删 saves\<世界>\data\DistantHorizons.sqlite (+wal/shm) 或开新世界 — 缓存不删装饰不跑; ②视觉 dl0: 远景树剪影 + 开阔地雪盖; 沙漠无仙人掌 / 水面无冰无水草 = 预期折损 (#8/#4/#9); ③日志: [decorate] chunks[..] feature 尝试 N 次 / [decorate] feature 异常 (warn 黑名单) / [assemble] region 列段数较 C 批回升; ④全过后收口: TdVegetationMap 退役 (决策④) + commit + 折损终验。
- 遗留 (非阻塞): ①设计稿 §7 工作量表被 11-23 勘误引用块拦腰截断 (L150-155 插在表格中, Config 行 L156 挤出表体) — 排版事故待修 (replace -l 150-156 勘误块移表后); ②补账说明: F 批施工期间未及时入 GOAL-PLAN, 本轮补记。

## 2026-11-24 · L4 排障案卷 (F 批实测异常四案, 读码全闭环, 未动代码)

- 动机: F 批部署后 max 实测回报: 湖上浮树浮花 / 方格式错树与空片 / cocoa 刷屏 / 鸡 143 次异常。TD fork + TDH 全链读码定位, 源码级闭环。
- 案① 浮树浮花 (根因实证): FarLookupHeightMixin (TD fork) — far-lookup 内 getBaseHeight 对含水谓词 (MOTION_BLOCKING/WORLD_SURFACE) 返回 max(湖床, SEA_LEVEL=63) → 水列装饰锚定 = 水面; 高地湖 (水面>63) 例外锚湖床 (花沉水底, 可实测验证)。修复方案: TdDecorateLevelView 背景两态改三态 (OCEAN_FLOOR 以下固体, OF~WS 间水, WS 以上空气; 双 type 高度查询, heightCache type 分桶现成)。红利: 水草海带冰盖背景复活。尾巴: 高地河 waterSurf 两套水面差几格 (far-lookup 不知 waterSurf), 精确对齐需 View 直查 TD 三件套 (权衡待 max)。
- 案④ 方格 (根因实证, 双层): 装饰在 TDH 车道线程 far-lookup 会话内 → 高度 (mixin) 与 biome (TDBS getNoiseBiome → fetchHeightmap) 双源: 热 tile (hydrology 驻留) = resident 真值; 冷 tile = approximateHeightmap 粗图近似 (高度双线性差几米 / biome 512 格硬切一格一 biome)。渲染侧 getRiverTerrainData → INFERENCE_EXECUTOR 线程隔离 (ThreadLocal 天然失效) → buildRiverTerrainData (LTP) → hydrologyProvider.getRegion 生成式真值。错位边界 = 2048 格 hydrology tile 冷热边界 + 冷区内 512 格 biome 硬切 = 双层方格。近似路径不调 noteTerrainInterest → 冷区 tiles 永不驻留 (warmer 不知情) = 稳态方格非过渡态。TD 作者 LTP 注释明文警告 chunk generation must never run inside far-lookup — L3/L4 的 far-lookup 包裹即该预言场景。修复方案 A: AssembleCore 开 far-lookup 前非 far-lookup prefetch fetchHeightmap (region+pad 界) — 冷区走 genHeightmap 阻塞 GPU (车道后台无感), 驻留后全 resident 真值; PENDING FutureTask 去重与渲染侧共享同一 GPU 任务; 红利: warmer 激活 (修永远近似) + L3 结构锚定负担减轻。代价: 装饰先于地形到冷区竞态下树晚 10-30s (无感级)。
- 案② cocoa 刷屏: vanilla 装饰器自身 bug (树多数完整仅日志刷屏); 佐证: wrapper 失败 0 / placeInChunk 失败 0, 异常簇坐标两片 jungle 区。治理: 同 feature 异常首栈 + 后续计数 (warn 去重)。
- 案③ 鸡 143 次: entity spawn 走 getLevel() 真身通道 (View 转发), 与浮树同源, P3 后置。
- 雪盖 (旁支): SnowAndFreezeFeatureMixin (TD fork) 激活条件走 getLevel() 真身链 → LOD 装饰路径同样触发; 树冠雪被树冠非屋顶规则改写; 冷 tile 近似无 snowLayers → 雪深回落 1 层 → 开阔地雪或现逐 tile 深浅差; 树冠无雪归因 = TDH #7 + 此 mixin 双层叠加。
- max 待答四项 (判别): ①方格走近消失否 ②错树 = 丛林树否 (cocoa 簇 -160..-185, 216..236 与 -167..-186, 134..151 两片可对位) ③开阔地雪盖有无 + 深浅分片 ④湖海拔 (高地湖 → 花在水下)。
- 修复裁决位 (方案 1 prefetch / 2 三态背景 / 3 warn 去重) 全部待 max 拍板, 拍板前不动代码。证据链: 长期记忆 [168] [169]。
- 方案 A 插点实证 (AssembleCore.compute): region 界 L73-77 在 beginFarLookup L93 之前, 双空早退 L84 在前 (双空不 prefetch), 插入位 = L93 前; fetchHeightmap 坐标序 i=Z j=X, 端点 exclusive; TDBS 后续 tile 对齐窗口 CACHE key 与 prefetch 的 region 界不同, 但 resident 检查 canonical tiles 驻留即命中 (仅数组组装级开销, 无重新推理). 未验证点: HydrologyProvider tile 级并发去重未直读 (两线程同时冷启动同一 tile 最坏各算一遍, 不损正确性仅浪费 GPU), 实施前补读 getRegion.
- max 判别回执 (2026-11-24): ① 方格进入 vanilla 渲染距离才消失 (渲染权顶替, 非数据修复), LOD 区间内稳态不消失 → 冷 tile 从不驻留实证强化, 方案 1 必要性升为实证级; ② 错树非丛林树 → cocoa 簇 (jungle 区, 近似正常分支) 与错树解耦两现象, 错树形态待澄清 (PLAINS fallback 平原树 vs 高度错位, 均归案④近似双源, 方案 1 统一修); ③ LOD 雪盖未观察 (旁支, 下次顺手看); ④ 湖面不高 (≈63) → 案①浮树浮花根因吻合 (锚=水面)。

## 2026-11-24 · L4 排障施工 (三方案落地, commit 待打)

改动四文件 (构建绿 28s, 已部署 TEST):

1. **TdConfig**: +decoration_prefetch / +decoration_water_background (默认 true, 独立回滚开关).
2. **TdStructureAssembleCore**: beginFarLookup 前插 prefetchDecorationHeightmap (far-lookup 会话外; 窗 = region ± DECORATION_PAD_CHUNKS; 双空早退在其前 — 双空不 prefetch), decorData 透传 decorateRegion.
3. **TdBiomeDecorator**: decorateRegion +waterData 参; 新增 prefetchDecorationHeightmap (配置门 → fetchHeightmap(z0,x0,z1e,x1e) catch → null); feature 异常 warn 去重 (签名 = 异常类@步:全局索引, 首条全栈 + region 末汇总, 磁盘冲刷根除).
4. **TdDecorateLevelView**: 背景三态 — 窗内列 bedTop = convert(heightmap)-1; 水顶 = fluvial 有效 (判据逐条同 RiverDecorator L42-44: strength≥8 && surface≠NO_FLUVIAL && surface≥床) → convert(surface)-1, 无效且床顶在海面下 → 海平面-1 (ScaledAltitude.SEA_LEVEL, HeightConverter.SEA_LEVEL 是 private 够不着); y≤bedTop 草 / y≤水顶水 / else 空气; 窗外·无数据·配置关 = 旧两态回退.

**测试观察点 (max 实跑)**:
- 案①湖上浮树浮花: 水背景生效 → 树苗 would_survive 被水拒 → 消失 (看日志背景模式 = "三态(水)").
- 案④方格错树: prefetch 驻留 → 装饰期高度全 resident 真值 → 方格消失 (判据: LOD 区间内稳态消失, 非渲染权顶替).
- 方案3: cocoa 刷屏 → 首条全栈 + "region[...] feature 异常汇总: N 次 / M 签名 {...}".
- 观察: prefetch 失败 warn (getRegionIfResident flag 匹配未实证, 风险挂单).
- 旁支顺手看: LOD 雪盖有无 + 深浅分片; 错树形态 (PLAINS fallback?).


## 2026-11-25 · L4 收口 (F 批 + 排障修复, 验收全绿, commit 打包)

- 验收 (清 DH 库从零实跑, 107,075 行日志真生成): UOE 85,670→0 / IOOBE 148→0 / 三态(水) 18,195 行零回退 / 湖中树·树叠树·结构顶长树消失 / 冷区雪盖 + 水岸冰恢复 / max 肉眼复核通过.
- 缓存诊断: F 批部署后"还是原样" = 329MB 旧 DH 库回放坏 LOD (16 世界库仅 (15) 活跃); 锚名 .bak-20261125 隔离, 新库从零长 458MB.
- 注记: 方格 (案④) max 未单独回报, prefetch 已落地, 下次留意; pale_garden biome WARN ×1 = DH 自身噪声 (1.20.1 无此 biome).
- commit: 车道 + 排障修复打包一 commit (中途未打过 F 批中间态, 按文件拆会把修复混入, 历史失真), version 0.1.0 → 0.1.1 (0.1.0 已以坏行为版本存在过).
- 遗留: ①②③ 已于 2026-11-25 全部收口 (树格退役执行 / §7 排版销案·现场核查正常 / 锚清理 ~462MB), 见下方 "2026-11-25 · 退役+清理案卷".

## 2026-11-25 · 退役+清理案卷 (L1 树格退役 / 锚清理 / §7 销案)

- L1 虚拟树格退役 (设计稿决策④ + max 2026-11-18 裁决 [长期记忆: 126] 的既定执行):
  TdVegetationMap.java 整文件删除 (29 群系统计表, git 历史可溯). TdDhWorldGenerator 删
  (行号为手术前): 树格发射块 L400-531 (vegEnabled 恒假死门, 11-18 起零可达) / ColumnStyle
  的 veg·logs·leaves·bamboo 四字段与构造 / resolveStyle 植被池构造 (红利: 每群系样式构造
  省喂死数据的 wrapper 工厂调用) / Biome import (竹噪声层唯一消费者). 花草层不连坐 (裁决
  原文 "vegetationColoring 归还花草上色层"): vegetationColoring / TdFlowerMap / VegPool /
  FlowerStyle / 帽段发射全保留. 行为零变化, version 维持 0.1.1 (纯死码删除), mods 部署同步.
- 排障记录 (协作质量): 初判 "非死代码" 系双重失误 — ① grep 'Vegetation' 大小写漏 vegEnabled
  ② 设计稿 L128 "现 vegEnabled 恒关" 被读反; 二轮 grep 铁证翻案 (L167 硬编码 false + 注释
  嵌裁决原文). 教训: 开关名 grep 必须全小写; 决策文档的前提句逐字读.
- 锚清理 (max 批准 "23干了吧"): mods 0.1.0.jar.bak-20261125 + .bak-20261123 + (15) 库坏
  缓存 .bak-20261125 (329MB) + D:\temp\dh-sqlite-bak-20261124 (目录 155MB), 共释放 ~462MB.
  历史版本 git 可重建.
- 设计稿 §7 排版事故销案: 现场核查 L138-158 表体完整 (9 行 + Config 行 L149 在表内), 勘误
  块 L153-158 在表后 — 旧记录 "拦腰截断" 失实 (疑施工期已顺手修复未记), 无残留动作.
- README 同步: vegetation.coloring 描述改花草色斑 (旧 "树冠近似" 文案自 11-18 断开起失实
  7 天), 架构表 TdVegetationMap 行删 (双语), 数据流段树冠措辞改并补车道输入.
- 遗留更新 (2026-11-25 README 修复批): ①②③ 已修 (见下方 README 修复案卷) ④dl1+ 远景无树 = 11-18 起现状, 高 detail 植被归后续路线 ⑤push 本批执行 (a77b033 + README commit 同推). ⑥同日已修 (见下方 pad_chunks 播种补档案卷).

## 2026-11-25 · README 修复案卷 (全文事实巡检 + push)

- 动机: 退役批手术中逮到 EN 配置节结构腐烂 (Dependencies 节躺着键表 / Installation 后裸 TOML / Configuration 残段), 批范围扩为全文事实巡检 (max 批 "俩小活直接干").
- 修复 (README 双语 20 处): EN Dependencies 节换回真依赖表 (配置键表系历批错插未清), Installation 补第 4 步 + 删裸 TOML 残段, Configuration 键表补全 (含 L4 四键) + toml 示例重建; CN toml 示例重建 ([terrain] 三键归位, useBiomeSurface 旧块写进 [features] 段 = 播种级错误) + 键表补 L4 四键; Known Limitations 首条重写 ("无地物与结构" 自 B 批起失实 → 同源近似 + 折损要点); Features 补结构/装饰两弹; How-It-Works 补车道小节; 架构表 6 行类清单 → 23 类按包分组 (双语); dl0 行 "64 块/列" 勘误 (一列 = 1 块, [长期记忆: 123]); 性能节 "段数上限 3" 勘误 (ArrayList(3) = 容量提示).
- 根因层: 配置三件套 (键表 / toml 示例 / 播种模板) 互为对账单却从未对账 — B1 加键只动键表, C/D 加段只动 CN toml 且改坏 (terrain 键漂出段头), L4 四键从未入档, EN 节序错插无人巡检. 教训: 配置面改动 = 三处同步 + 双语对称, 缺一即烂.
- 顺修: 退役批的 GOAL-PLAN 尾行替换实际未删旧行 (numstat 25/0 纯增量铁证, 陈旧行残留), 本批删除; 手术函数补 head/tail 边界守卫 (首行/末行操作时 PowerShell 降序区间回卷风险).
- 呈 max: TdConfig 播种模板漏 pad_chunks (键表/fromToml/README 三处有, 播种不写 — 新用户播种看不见该键, getOrElse 默认 16 兜底; max 当场裁定修, 见下一案卷).
- push: 本 commit 与 a77b033 同推 origin master.

## 2026-11-25 · pad_chunks 播种补档 (模板自述正名)

- TdConfig TEMPLATE [structure] 段补 pad_chunks = 16 + 注释 (键表/fromToml/README 三处早有,
  播种模板漏 — 新用户首跑播种看不见该键, getOrElse 默认 16 兜底; max 当场裁定修).
- 顺修同病灶 (自我描述失实): [structure]/[features] 模板段头 + features 字段 javadoc 的
  "B1 骨架占位 / L3/L4 真地物载荷占位" 正名; 车道节段头注释 "异步车道四键 (骨架空载荷,
  B2 起消费)" → 车道配置键 (该节实有 11 键, "四键" 数值失实) — L61 为二轮新增顺修, 已呈 max.
- 手术复盘 (协作质量): 一轮手写切片犯双 off-by-one (L222 插入头/中重叠复制 async 行 — 断言
  不可见; L217 替换尾未跳原行 — 原行幸存被陈旧措辞断言拦下), 零落盘; 二轮 Apply-Ops 的
  L231 post 锚写错行 (段头与 enabled 间还有总开关注释行, 读模板跳行), 陈旧措辞断言前置再拦,
  仍零落盘; 三轮锚修正后全绿. 教训: 锚必须从回执现场逐行抄, 不可凭记忆写; 先断言后落盘的
  纪律两轮连本带利回本.
- 零行为变化 (模板仅首次播种用, 已有 toml 的环境不受影响); version 维持 0.1.1; 构建+部署
  同步; commit + push 同批.

## 2026-11-25 · README 玩家面受众清洗 (规则21执行)

- 审查范围: README 双语 How-It-Works 之前所有节 + TdConfig 播种模板注释 (玩家可见面);
  How It Works 是开发者节, 豁免.
- 原则: 玩家面只留现象 + 调了会怎样. 机制词 (车道/哑世界/列段/dl0/批号 B2·L3·L4/C-light/
  B 案/设计稿 §4/排障方案/far-lookup/预取驻留/枚举名/留口/花池/干列/步集/门控/同源) 退回
  How-It-Works 或删; 依赖表删 API 名; JSON 迁移句删 (JSON 时代无外部用户); "播种"→"自动生成".
- 量: README 中文 33 处 + 英文 32 处 + 模板 22 块, 全部等行替换; 后验黑名单三区扫描全零,
  README 行数不变, TdConfig 255 不变. 英文黑名单用正则词边界 (segment 禁词不误伤
  column_segments 合法键名, 首跑被自产断言拦一次, 零落盘后修正重跑).
- 顺修: 模板头 "重启游戏生效"→"重进世界生效" (读取时机=进世界时注册, 与 README 键表区口径
  统一); "只覆地表字段"→"只改地表那一格".
- max 授权: "干吧, 都听你的" (三裁量点均按我方倾向: 删 API 名/删 JSON 句/一 commit).
- 零行为变化 (纯注释/文档); version 维持 0.1.1; 构建+部署同步; commit + push 同批.

## 2026-11-26 · v1.0.0 发布 (两案并结 + 命名配方 + 首个稳定版)

- 两案并结 (max 觉食裁决不实测直发): 案1 河床散列 = TdDhWorldGenerator 混列键改 mix64 非线性流 (键/阈值/配比不动, 根因=LOD 跳步抽样混叠成宽条纹); 案2 冻河河岸 = TdSurfaceBlockMap frozen_river surface grass_block→snow_block (B1/B2 雪盖系一近似: vanilla 冻河=草+顶雪层, LOD 单方块丢雪层露绿; 冰盖与 underwater 死字段不动, L110 注释同步)。
- 版本 0.1.1→1.0.0: 0.1.1 期间 B2~F 批 (结构车道/L3 组装/L4 装饰/植被退役/README 清洗) 全未发版, 1.0.0 = 功能齐装后的首个稳定版。
- 分发命名配方 (max 指令): 移植 TD fork versions/1.20.1/build.gradle L228-251, reobfJar 产物 = terrain-diffusion-horizons-1.0.0+1.20.1+forge-<时间戳>.jar; 时间戳=构建配置时刻, 只进文件名不进 version/MANIFEST/mods.toml (rootProject.ext 守卫缓存, Provider 惰性求值, 上游 jar 保持默认命名)。
- 发布链: commit 四连 (fix/build/docs/chore) → tag v1.0.0 → push → gh release create (双语 notes + jar asset)。
- TEST mods 换装 1.0.0 jar (旧 0.1.1 改 .bak 留档)。
- 遗留: README L29 "水面没有植物" (G 案) 待进游戏实测。

## [2026-11-27] 1.1.0 迁移设计案落盘

侦察全收官（TD/DH jar API 面 javap 实锚、LogFilter 骨架全读、DH 22 类三版本零漂移实证），设计案落盘 **docs/migration-1.1.0-design.md**：构建骨架照抄 LogFilter v6，TD 依赖全面反射化（TdHostBridge，哨兵=RiverTerrainData 类存在性），DH 直连保留，五节点跑原版 TD 降级路。决策面板 D1-D6（vcsVersion/软依赖/水段降级深度/发布流/节奏/forge 版本锚）待 max 拍板后开工。
## 2026-11-27 · Phase A 收官 — stonecutter 迁移 1.1.0 (编译 + 出包双闭环)

- commit 2734ce7: Phase A 反射桥手术 (td/ 桥包三新件 + Bootstrap + platform/forge/ForgeMod + dh/ 6 文件桥化 + 主类退役, 12 files +585/-87)
- commit c5776de: javadoc 六处注释裸 < 转义 &lt; (4 files +7/-7)
- 编译面: 烟测#14 compileJava 全绿 — 34 个 com.github.xandergos.* 错误清零, 编译期 TD 依赖归零 (design 4.2)
- 出包面: build#19 buildAndCollect 全链绿 (18s): compileJava - javadoc - javadocJar - reobfJar - sourcesJar - assemble - check; 三 jar 收集根 build/libs/1.1.0-SNAPSHOT/ (SRG 分发 99485B / javadoc 245KB / sources 90KB)
- 部署: SRG 分发 jar 已入 TEST mods (MD5 51C41C7D... 双端一致; 旧 v1.0.0 转存 .bak-20261127-v110; TDF fork + DH 3.3.3 在场)

过程三案:
1. TdConfig 手术笔误: 行级合并的字段名提取 bug 产出 "Path = = null;" 三行 (34 错误降到 6), 按编译输出原文逐行修复。教训: 修复 pattern 必须先读错误原文, 勿凭记忆重建。
2. javadoc 门: 真因仅 6 处注释裸 < (malformed HTML); 其余 96 条 doclint 诊断实为 warning 不阻塞 (javadoc @options + 英文 locale 复现: 修前 error=6, 修后 0, exit=0)。中文构建 log 的 "错误:" 字样是 locale 显示烟雾。96 条 warning 处置待 max (建议 Phase D 发布前统一还债, 或容忍 — javadoc 为开发文档不进玩家视野)。
3. build#17/#18 死案: bat 注释行含中文, cmd.exe 以 GBK 解析 UTF-8 字节流时破坏后续 set 行, TD_MIRROR 静默丢失 - td-mirror init 不激活 - NFRT (neoform-runtime) 解析直连 maven.neoforged.net (DNS 污染, IP 每次查询都变) refused。纯 ASCII rem 重写 bat 后 #19 全绿 (mirror print 15 行)。铁律: bat 一律纯 ASCII。

待办: [待 max] 开机 TEST 验收 (Phase A 终验收): ①TD 桥能力=TDF_FULL ②壳启动 ③DH 兼容挂钩 ④生成器注册 ⑤LOD 渲染 TDF 地形。latest.log 为 GBK 编码; 建议新世界或清 saves/<世界>/data/DistantHorizons.sqlite (含 -wal/-shm 伴随文件)。
## 2026-11-30 · Phase A 终验收 (TEST 实例 log 侧) — 五判据过, TDH 零错误

会话: TEST 1.20.1-Forge_47.4.10 / 新世界 (16) seed=-8250675909517330684 / 10:06-10:35 / latest.log 24541 行
- ① 桥: TD 桥能力=TDF_FULL (riverTile=true, keyForIndex=true, tdActive=true, beginFar=true) — 反射桥 MethodHandle 四探针全绿
- ② 壳启动: TD 桥能力=TDF_FULL
- ③ DH 挂钩: 注册返回 DhApiResult; DH-World Gen Thread 直接驱动 TDH-Generator (mode=FEATURES, ds=FullDataSourceV2)
- ④ 生成器注册: [minecraft:overworld], seed 全链一致
- ⑤ LOD 数据面: structure/features 车道大产出 (buried_treasures/mineshafts/ancient_cities/jungle_temples; 草/树叶/木板/铁轨; 三态水背景), DH sqlite 已落盘 — 视觉侧待 max 确认
- 错误面: ERROR/FATAL 32 条全属他模组, TDH 相关 0; 反射零异常
- 勘误: 本实例 latest.log 实为 UTF-8 (旧记 GBK 过时; 配方改为先 UTF-8 严格试解, 失败再 936)
- 噪声备案: "Missing metadata in pack mod:terraindiffusionhorizons" 为 Forge 例行良性警告; TD fork ONNX 走 CPU (jar 未带 CUDA EP) 属 fork 侧事实- config 自播种 OK: DistantHorizons.toml

## 2026-11-30 · pack.mcmeta 回归修复 (Missing metadata 弹窗案)

max 验收后裁定修弹窗。根因: 1.1.0 迁移把 pack.mcmeta 列进 mod-platform
excludedResources (Loader.kt 当时注释 "无 AT 无 pack.mcmeta"), 旧 MDK 构建链
自带的 mcmeta 被挡在 jar 外 → Forge "Missing metadata in pack" + 进世界弹
数据包警告窗 (v0.1.1/v1.0.0 jar 实证均含 mcmeta 106B, 1.1.0 丢失)。
修复 (生成管线统一): Loader 基类 generatePackMcmeta (三 loader 同待遇) +
Context.packFormat 版本映射 (1.20-1.20.1=15 旧 jar 运行实证; 1.20.2=18 /
1.20.3-4=22 记忆值, 节点激活时以 version.json 校准; 未覆盖版本 fail-loud)
+ GenerateModManifestTask 双输出 (provider 惰性, configure 期不求值) +
excludedResources 三处去排除 + 删 src/main/resources 手写 mcmeta (与生成
管线双源, Gradle duplicate FAIL)。build#21 全链绿, jar 54 entries
(pack.mcmeta 落位 format=15), TEST mods 重部署 (旧 1.1.0-nomcmeta → .bak)。
待 max 开机复验: Missing metadata 警告与数据包弹窗应双双消失。
### 2026-11-30 补记 · pack.mcmeta 案复验通过

max 开机 TEST 实测通过: "Missing metadata in pack" 警告与进世界数据包
弹窗双消, 案彻底结案 (修复 commit 3888a46, 部署 jar 20261130113613)。
Phase A + 迁移回归修复全部收口。下一步: Phase B (fabric 节点编译闭环)
侦察启动, 范围待 max 拍板。
### 2026-11-30 · Phase B (1.20.1-fabric) 构建侧闭环

FabricMod.java 新建 (platform/fabric, ModInitializer → Bootstrap.boot(configDir)),
smoke#23 编译绿 13s; buildAndCollect 首跑 17s 全链绿 (remapJar /
processIncludeJars / build 全通)。分发 jar 56 entries: FabricMod.class +
fabric.mod.json (entrypoints 接生成端) + pack.mcmeta (format 15) + pack.png +
nightconfig core+toml 3.6.7 jar-in-jar (META-INF/jars/) + DH 零打包
(compileOnly 正确)。loomx modJar 挂账解除: fabric 分发 jar = remapJar,
时间戳命名生效。运行期复验待 fabric 游戏实例 (Phase C 前)。
### 2026-11-30 · javadoc 96 warning 清零 (52 组, 19 文件)

doclint missing 全修复: @param 49 / @return 21 / @throws 1 / no-comment 25
(enum 单行 4 连警展开为逐常量注释)。六动作: 字段单行 / 方法完整块 /
单行块展开保原文 / 多行块 tag 签名序插入 / 尾注升格 (内容零丢失) /
enum 展开。v1 启发式手术失败已回滚 (教训: 先读原文再手术)。
验证: compileJava 绿 + javadoc 直跑 warning=0 error=0。
纯注释改动, 运行时零变化; buildAndCollect 重出 jar 保源码-产物一致性。
### 2026-11-30 · Phase C 开工 (max 拍板: "直接干吧, 都听你的")
顺序: 1.21.1-fabric 先修 (9 错, 1.21.11 子集) -> 1.21.11-fabric (31 错) ->
1.21.1/1.21.11-neoforge 编译 -> pack_format 按版本校准 -> 6 节点全编译回归网 -> commit。
方式: stonecutter //? 版本门控, 一份源码按节点分叉, 1.20.1 分支零改动。
纪律: API 新写法先对 loom 缓存 named MC jar javap 实证, 禁猜。
靶标图: D:/temp/tdh-phaseC-drift.txt。

## Phase C 完成记录 (2026-11-30)

门控手术 (//? 注释状态交换, 26+13 处, 五文件):
- TdSilentLevel / TdDecorateLevelView: getMinBuildHeight→getMinY,
  getMaxBuildHeight→getMinY+getHeight 组合, setBlockState false→0,
  playSound/levelEvent Player→Entity, dayTime <1.21.11 包裹,
  environmentAttributes (EnvironmentAttributeReader) 预置,
  ProtoChunk/LevelChunkSection 构造器 Registry→PalettedContainerFactory
- TdStructureContext: registryOrThrow→lookupOrThrow, Registry.get→getValue
  嵌套门控三态 (1.21.11 / 1.21.1 / 1.20.1)
- TdStructureAssembleCore: generate 十参→十二参 (wrapAsHolder+dimension)
- TdBiomeDecorator: 高度调用点三组 (qyMax 加法括号防移位优先级)

pack_format 实证 (Context.kt, fail-loud 保持):
- 1.21-1.21.1→34 / 1.21.11→75; 证据 = client jar version.json resource 字段
  (1.21.1: resource=34,data=48 / 1.21.11: resource_major=75,data_major=94)
  + DetectedVersion 字节码交叉验证; 1.21.2-1.21.10 未考证仍 fail-loud

验证链 (烟测 bat pc1-pc7):
- pc1/pc3: fabric 1.21.1/1.21.11 compileJava 绿 (31 错→7 错→0 错)
- pc6: 六节点回归网绿 (4×compileJava + 2×stonecutterGenerate)
- pc7: processResources 三节点端到端绿, pack.mcmeta 实物 15/34/75
- neoforge generated 树与 fabric 同版本 27/28 全同 (唯一差异=平台禁用标记)

挂账: neoforge compileJava = CI-only (mergetool SNI 阻断); fabric 运行期复验
(1.21.11 jar 待进游戏; 整数 75 写法在 1.21.11 复合版本下兼容性观察)

## 2026-12-03 README 内容层验证案（1.1.1 后置补验）
- 结论: 配置注释 18 键三方零偏差; README 主体全过 (28 类七包/版本矩阵/降级机制/双语一致)。
- 三处问题均在依赖章节: ①「fork 已发布 1.20.1/1.21.1/1.21.11」与仓库实态不符 (零 release 零 tag, 11 分支为源码) ②「仅 1.21.1/1.21.11 有原版实证」无案卷依据 ③表 TD 列 2.3.0 为上游基线口径 (fork jar 实为 230.1.x.0)。
- max 拍板 (2026-12-03): 实证句「没测过, 删了」→ 本 commit 删除双语两处; 「1.20.1-forge」澄清 = 版本节点 (versions 目录), 非 git 分支。
- 待决: 「已发布」句处置 / 2.3.0 口径 / Modrinth / D:\temp 清理。
## 2026-12-03 README fork 状态措辞勘误（第二处）
- 仓库实态: fork 零 release 零 tag，原句「已发布 1.20.1 / 1.21.1 / 1.21.11」误导玩家去找不存在的下载。max 拍板: 改措辞而非发布（版本表 2.3.0 口径维持）。
- 改动: 中英两处 → 「源码在 LMax-master 分支（覆盖三版本），暂未发布 jar，需自行构建」。
- 顺带悬点: fork 仓库自身 README 是否有构建说明未验证，玩家「自行构建」链路能否走通待观察。