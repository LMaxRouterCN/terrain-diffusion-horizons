package com.lmaxrouter.terraindiffusionhorizons.td;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;

/**
 * TD (Terrain Diffusion) 存在性裁判 + 签名稳定化桥 (migration 1.1.0 design 4.2/4.3).
 *
 * <p>六节点共用一份实现: TD 签名与 MC 类型零纠缠, 编译期零 TD 依赖 (td_jar 退役).
 * 探测: LocalTerrainProvider 在场且其嵌套 RiverTerrainData 在场 - TDF_FULL;
 * 仅 LocalTerrainProvider 公开面在场 - VANILLA; 类缺失或公共面残缺 - ABSENT.</p>
 *
 * <p>全部方法签名纯原语/数组 (javap 实证), MethodHandle 在 init 期一次性解析,
 * 运行期零反射查找; 静态便捷门面 (seed()/riverTile()/...) 供 dh/ 层单 token
 * 替换原直连调用. NO_FLUVIAL_WATER / SEA_LEVEL 反射读宿主值防漂移, 读取失败
 * 回落设计真值.</p>
 *
 * <p>原版降级语义 (design 4.3): tdActive() 原版路恒 true (TD 在场即注册,
 * generate 首调异常静默兜底); begin/endFarLookup no-op; biomeKey() 返回
 * null (色调降级).</p>
 */
public final class TdHostBridge {

    /** 能力档位 (init 时 Class.forName 探测定性). */
    public enum Capability {
        /** TD fork 全功能 (河流水面 + 群系色调). */
        TDF_FULL,
        /** 原版 TD (降级: 无河流水面/群系色调). */
        VANILLA,
        /** TD 缺席 (桥离线, 数据面全兜底). */
        ABSENT
    }

    private static final Logger LOG = LoggerFactory.getLogger("TerrainDiffusionHorizons");

    private static final String LTP_CLASS = "com.github.xandergos.terraindiffusionmc.pipeline.LocalTerrainProvider";
    private static final String WSM_CLASS = "com.github.xandergos.terraindiffusionmc.world.WorldScaleManager";
    private static final String HC_CLASS = "com.github.xandergos.terraindiffusionmc.world.HeightConverter";
    private static final String TBR_CLASS = "com.github.xandergos.terraindiffusionmc.biome.TerrainBiomeRegistry";
    private static final String SA_CLASS = "com.github.xandergos.terraindiffusionmc.world.ScaledAltitude";

    /** 设计真值回落 (反射读取失败时): NO_FLUVIAL_WATER = Short.MIN_VALUE = -32768. */
    private static final short FALLBACK_NO_FLUVIAL_WATER = Short.MIN_VALUE;
    /** 设计真值回落: 海平面 63 (HeightConverter.convertToMinecraftHeight(0) = 63). */
    private static final int FALLBACK_SEA_LEVEL = 63;

    private static volatile TdHostBridge instance;

    private final Capability capability;
    private final MethodHandle mhGetInstance;  // static () - LocalTerrainProvider
    private final MethodHandle mhFetch;        // virtual (int,int,int,int) - HeightmapData
    private final MethodHandle mhSeed;         // static () - long
    private final MethodHandle mhRiverTile;    // static (int,int,int,int,boolean) - RiverTerrainData [TDF]
    private final MethodHandle mhBeginFar;     // static () - void [TDF]
    private final MethodHandle mhEndFar;       // static () - void [TDF]
    private final MethodHandle mhTdActive;     // static () - boolean [TDF: WSM]
    private final Object tbrInstance;          // TerrainBiomeRegistry.instance() 单例 [TDF]
    private final MethodHandle mhKeyForIndex;  // virtual (short) - String [TDF]
    private final MethodHandle mhConvert;      // static (short) - int [公共: HeightConverter]
    private final Field[] rtdFields;           // RiverTerrainData 7 字段 [TDF]
    private final Field[] hmdFields;           // HeightmapData 7 字段 [公共; TDF 独有 3 字段可缺席]
    private final int seaLevel;
    private final short noFluvialWater;

    private TdHostBridge(Capability capability, MethodHandle mhGetInstance, MethodHandle mhFetch,
                         MethodHandle mhSeed, MethodHandle mhRiverTile, MethodHandle mhBeginFar,
                         MethodHandle mhEndFar, MethodHandle mhTdActive, Object tbrInstance,
                         MethodHandle mhKeyForIndex, MethodHandle mhConvert, Field[] rtdFields,
                         Field[] hmdFields, int seaLevel, short noFluvialWater) {
        this.capability = capability;
        this.mhGetInstance = mhGetInstance;
        this.mhFetch = mhFetch;
        this.mhSeed = mhSeed;
        this.mhRiverTile = mhRiverTile;
        this.mhBeginFar = mhBeginFar;
        this.mhEndFar = mhEndFar;
        this.mhTdActive = mhTdActive;
        this.tbrInstance = tbrInstance;
        this.mhKeyForIndex = mhKeyForIndex;
        this.mhConvert = mhConvert;
        this.rtdFields = rtdFields;
        this.hmdFields = hmdFields;
        this.seaLevel = seaLevel;
        this.noFluvialWater = noFluvialWater;
    }

    // ==================================================================
    // 初始化 (启动期一次; get() 惰性兜底防调用序意外)
    // ==================================================================

    /**
     * 初始化桥 (启动期一次; 幂等, 双检锁).
     *
     * @return 桥实例
     */
    public static TdHostBridge init() {
        TdHostBridge b = instance;
        if (b != null) return b;
        synchronized (TdHostBridge.class) {
            if (instance == null) instance = doInit();
            return instance;
        }
    }

    /**
     * 取桥实例 (未初始化时触发 init).
     *
     * @return 桥实例
     */
    public static TdHostBridge get() {
        TdHostBridge b = instance;
        return (b != null) ? b : init();
    }

    /**
     * 当前能力档位.
     *
     * @return 能力档位
     */
    public Capability capability() { return capability; }

    private static TdHostBridge doInit() {
        Class<?> ltp = tryClass(LTP_CLASS);
        if (ltp == null) {
            LOG.info("TD 桥: LocalTerrainProvider 不在场 (ABSENT), 兼容层闲置 (设计内行为)");
            return absent();
        }
        Class<?> rtd = findNested(ltp, "RiverTerrainData");
        Class<?> hmd = findNested(ltp, "HeightmapData");
        MethodHandles.Lookup lookup = MethodHandles.lookup();

        MethodHandle getInstance = null;
        MethodHandle fetch = null;
        MethodHandle seed = null;
        try {
            getInstance = lookup.findStatic(ltp, "getInstance", MethodType.methodType(ltp));
            seed = lookup.findStatic(ltp, "getSeed", MethodType.methodType(long.class));
            if (hmd != null) {
                fetch = lookup.findVirtual(ltp, "fetchHeightmap",
                        MethodType.methodType(hmd, int.class, int.class, int.class, int.class));
            }
        } catch (Throwable t) {
            LOG.warn("TD 桥: 公共面解析失败: " + t);
        }
        if (getInstance == null || seed == null || fetch == null) {
            LOG.warn("TD 桥: 公共面残缺 (getInstance/seed/fetch), 按 ABSENT 处理");
            return absent();
        }

        MethodHandle riverTile = null;
        MethodHandle beginFar = null;
        MethodHandle endFar = null;
        MethodHandle tdActive = null;
        Object tbrInstance = null;
        MethodHandle keyForIndex = null;
        Field[] rtdFields = null;
        boolean tdf = (rtd != null);
        if (tdf) {
            try {
                riverTile = lookup.findStatic(ltp, "getRiverTerrainData",
                        MethodType.methodType(rtd, int.class, int.class, int.class, int.class, boolean.class));
            } catch (Throwable t) {
                LOG.warn("TD 桥: getRiverTerrainData 解析失败: " + t);
            }
            try {
                beginFar = lookup.findStatic(ltp, "beginFarLookup", MethodType.methodType(void.class));
            } catch (Throwable ignored) { }
            try {
                endFar = lookup.findStatic(ltp, "endFarLookup", MethodType.methodType(void.class));
            } catch (Throwable ignored) { }
            Class<?> wsm = tryClass(WSM_CLASS);
            try {
                if (wsm != null) {
                    tdActive = lookup.findStatic(wsm, "isTerrainDiffusionWorldActive",
                            MethodType.methodType(boolean.class));
                }
            } catch (Throwable ignored) { }
            Class<?> tbrClass = tryClass(TBR_CLASS);
            if (tbrClass != null) {
                try {
                    MethodHandle mhTbrOf = lookup.findStatic(tbrClass, "instance", MethodType.methodType(tbrClass));
                    tbrInstance = mhTbrOf.invoke();
                    keyForIndex = lookup.findVirtual(tbrClass, "keyForIndex",
                            MethodType.methodType(String.class, short.class));
                } catch (Throwable t) {
                    tbrInstance = null;
                    keyForIndex = null;
                    LOG.warn("TD 桥: TerrainBiomeRegistry 解析失败: " + t);
                }
            }
            rtdFields = resolveFields(rtd,
                    "elevation", "climate", "biomeIndexes", "waterMask", "waterSurface", "width", "height");
        }

        MethodHandle convert = null;
        Class<?> hc = tryClass(HC_CLASS);
        try {
            if (hc != null) {
                convert = lookup.findStatic(hc, "convertToMinecraftHeight",
                        MethodType.methodType(int.class, short.class));
            }
        } catch (Throwable t) {
            LOG.warn("TD 桥: HeightConverter 解析失败: " + t);
        }

        Field[] hmdFields = resolveFields(hmd,
                "heightmap", "biomeIndexes", "riverWater", "riverWaterSurface", "snowLayers", "width", "height");
        // [原版兼容] vanilla HeightmapData 群系字段名为 biomeIds — 桥统一读入 POJO.biomeIndexes (design §2 字段分叉)
        if (hmdFields != null && hmdFields[1] == null) {
            try {
                hmdFields[1] = hmd.getField("biomeIds");
                hmdFields[1].setAccessible(true);
            } catch (Throwable ignored) { }
        }

        short noFlu = FALLBACK_NO_FLUVIAL_WATER;
        if (hmd != null) {
            try { noFlu = hmd.getField("NO_FLUVIAL_WATER").getShort(null); } catch (Throwable ignored) { }
        }
        int sea = FALLBACK_SEA_LEVEL;
        Class<?> sa = tryClass(SA_CLASS);
        try { if (sa != null) sea = sa.getField("SEA_LEVEL").getInt(null); } catch (Throwable ignored) { }

        Capability cap = tdf ? Capability.TDF_FULL : Capability.VANILLA;
        LOG.info("TD 桥: 能力=" + cap + " (riverTile=" + (riverTile != null)
                + ", keyForIndex=" + (keyForIndex != null)
                + ", tdActive=" + (tdActive != null)
                + ", beginFar=" + (beginFar != null) + ")");
        return new TdHostBridge(cap, getInstance, fetch, seed, riverTile, beginFar, endFar,
                tdActive, tbrInstance, keyForIndex, convert, rtdFields, hmdFields, sea, noFlu);
    }

    private static TdHostBridge absent() {
        return new TdHostBridge(Capability.ABSENT, null, null, null, null, null, null,
                null, null, null, null, null, null, FALLBACK_SEA_LEVEL, FALLBACK_NO_FLUVIAL_WATER);
    }

    private static Class<?> tryClass(String name) {
        try { return Class.forName(name, false, TdHostBridge.class.getClassLoader()); }
        catch (Throwable t) { return null; }
    }

    private static Class<?> findNested(Class<?> outer, String simpleName) {
        for (Class<?> n : outer.getDeclaredClasses()) {
            if (n.getSimpleName().equals(simpleName)) return n;
        }
        return null;
    }

    /** 字段逐名解析; 个别缺席 (原版路 TDF 独有字段) 置 null, POJO 对应位 null. */
    private static Field[] resolveFields(Class<?> c, String... names) {
        if (c == null) return null;
        Field[] out = new Field[names.length];
        boolean any = false;
        for (int i = 0; i < names.length; i++) {
            try {
                out[i] = c.getField(names[i]);
                out[i].setAccessible(true);
                any = true;
            } catch (Throwable t) {
                out[i] = null;
                LOG.debug("TD 桥: 字段缺席 " + c.getSimpleName() + "." + names[i]);
            }
        }
        return any ? out : null;
    }

    // ==================================================================
    // 静态便捷门面 (dh/ 层手术的单 token 替换目标)
    // ==================================================================

    /**
     * TDF: WSM.isTerrainDiffusionWorldActive 精确判定; 原版: TD 在场即 true; ABSENT: false.
     *
     * @return TD 世界是否激活 (语义按能力档位, 见方法体)
     */
    public static boolean tdActive() {
        TdHostBridge b = get();
        if (b.capability == Capability.ABSENT) return false;
        if (b.mhTdActive == null) return true;
        try { return (Boolean) b.mhTdActive.invoke(); }
        catch (Throwable t) { LOG.warn("TD 桥: isTerrainDiffusionWorldActive 调用失败, 按激活处理: " + t); return true; }
    }

    /**
     * LocalTerrainProvider.getSeed (静态). 仅注册后调用; ABSENT 返回 Long.MIN_VALUE 哨兵.
     *
     * @return 世界种子 (ABSENT 返回 Long.MIN_VALUE 哨兵)
     */
    public static long seed() {
        TdHostBridge b = get();
        if (b.mhSeed == null) return Long.MIN_VALUE;
        try { return (Long) b.mhSeed.invoke(); }
        catch (Throwable t) { throw new RuntimeException("TD 桥: getSeed 调用失败", t); }
    }

    /**
     * TDF 全功能路: LocalTerrainProvider.getRiverTerrainData (静态, throws Exception).
     *
     * @param z0 起点 Z
     * @param x0 起点 X
     * @param z1e 终点 Z
     * @param x1e 终点 X
     * @param withBiomes 是否附带群系索引
     * @return 河流地形瓦片 (TDF 全功能路)
     */
    public static TdRiverTile riverTile(int z0, int x0, int z1e, int x1e, boolean withBiomes) {
        TdHostBridge b = get();
        if (b.mhRiverTile == null) {
            throw new IllegalStateException("TD 桥: riverTile 仅 TDF 可用 (当前能力 " + b.capability + ")");
        }
        try {
            Object rtd = b.mhRiverTile.invoke(z0, x0, z1e, x1e, withBiomes);
            return b.toRiverTile(rtd);
        } catch (Throwable t) {
            throw new RuntimeException("TD 桥: getRiverTerrainData 调用失败", t);
        }
    }

    /**
     * 原版路: LocalTerrainProvider.getInstance().fetchHeightmap (实例方法).
     *
     * @param z0 起点 Z
     * @param x0 起点 X
     * @param z1e 终点 Z
     * @param x1e 终点 X
     * @return 高度图瓦片 (原版路)
     */
    public static TdHeightmapTile heightmap(int z0, int x0, int z1e, int x1e) {
        TdHostBridge b = get();
        if (b.mhFetch == null) {
            throw new IllegalStateException("TD 桥: heightmap 需要 TD 在场 (当前能力 " + b.capability + ")");
        }
        try {
            Object provider = b.mhGetInstance.invoke();
            Object hmd = b.mhFetch.invoke(provider, z0, x0, z1e, x1e);
            return b.toHeightmapTile(hmd);
        } catch (Throwable t) {
            throw new RuntimeException("TD 桥: fetchHeightmap 调用失败", t);
        }
    }

    /**
     * 统一地形瓦片入口 (design 4.2): TDF 全功能路转发 riverTile; 原版路 (VANILLA)
     * fetchHeightmap + adaptVanillaTile 适配 — 干地形 + 填海, 河流/气候字段缺席.
     * 两路均不在场 (ABSENT) 时由 heightmap 门面抛 IllegalStateException,
     * 调用方 catch 后走降级链 (design 4.3).
     *
     * @param z0 起点 Z
     * @param x0 起点 X
     * @param z1e 终点 Z
     * @param x1e 终点 X
     * @param withBiomes 是否附带群系索引
     * @return 统一为 TdRiverTile 形状的瓦片 (原版路 climate/waterMask/waterSurface = null)
     */
    public static TdRiverTile terrainTile(int z0, int x0, int z1e, int x1e, boolean withBiomes) {
        TdHostBridge b = get();
        if (b.mhRiverTile != null) {
            return riverTile(z0, x0, z1e, x1e, withBiomes); // TDF 全功能路直通
        }
        return adaptVanillaTile(heightmap(z0, x0, z1e, x1e), withBiomes); // 原版路 (ABSENT 由 heightmap 自抛)
    }

    /** TDF: beginFarLookup; 原版: no-op (性能优化非功能, design 4.3). */
    public static void beginFarLookup() {
        TdHostBridge b = get();
        if (b.mhBeginFar == null) return;
        try { b.mhBeginFar.invoke(); }
        catch (Throwable t) { LOG.debug("TD 桥: beginFarLookup 调用失败 (忽略)", t); }
    }

    /** TDF: endFarLookup; 原版: no-op. */
    public static void endFarLookup() {
        TdHostBridge b = get();
        if (b.mhEndFar == null) return;
        try { b.mhEndFar.invoke(); }
        catch (Throwable t) { LOG.debug("TD 桥: endFarLookup 调用失败 (忽略)", t); }
    }

    /**
     * TDF: TerrainBiomeRegistry.instance().keyForIndex; 原版/失败: null (色调降级).
     *
     * @param index 群系索引
     * @return 群系键 (不可用返回 null, 色调降级)
     */
    public static String biomeKey(short index) {
        TdHostBridge b = get();
        if (b.tbrInstance == null || b.mhKeyForIndex == null) return null;
        try { return (String) b.mhKeyForIndex.invoke(b.tbrInstance, index); }
        catch (Throwable t) { throw new RuntimeException("TD 桥: keyForIndex 调用失败", t); }
    }

    /**
     * HeightConverter.convertToMinecraftHeight (静态; 单一事实源, 不内置复刻防漂移).
     *
     * @param metres 模型海拔 (米)
     * @return Minecraft 高度 (方块)
     */
    public static int convertHeight(short metres) {
        TdHostBridge b = get();
        if (b.mhConvert == null) {
            throw new IllegalStateException("TD 桥: HeightConverter 不在场, 无法换算 (当前能力 " + b.capability + ")");
        }
        try { return (Integer) b.mhConvert.invoke(metres); }
        catch (Throwable t) { throw new RuntimeException("TD 桥: convertToMinecraftHeight 调用失败", t); }
    }

    /**
     * 海平面 (ScaledAltitude.SEA_LEVEL 反射读取; 回落 63).
     *
     * @return 海平面高度 (方块)
     */
    public static int seaLevel() { return get().seaLevel; }

    /**
     * 河湖水哨兵 (HeightmapData.NO_FLUVIAL_WATER 反射读取; 回落 Short.MIN_VALUE).
     *
     * @return 无河湖水哨兵值
     */
    public static short noFluvialWater() { return get().noFluvialWater; }

    // ==================================================================
    // POJO 转换 (Field 对象 init 期预解析, 转换期零查找)
    // ==================================================================

    private TdRiverTile toRiverTile(Object rtd) throws IllegalAccessException {
        if (rtd == null) return null;
        if (rtdFields == null) {
            throw new IllegalStateException("TD 桥: RiverTerrainData 字段未解析");
        }
        return new TdRiverTile(
                (float[]) fieldGet(rtdFields[0], rtd),
                (float[]) fieldGet(rtdFields[1], rtd),
                (short[]) fieldGet(rtdFields[2], rtd),
                (byte[]) fieldGet(rtdFields[3], rtd),
                (float[]) fieldGet(rtdFields[4], rtd),
                fieldGetInt(rtdFields[5], rtd),
                fieldGetInt(rtdFields[6], rtd));
    }

    private TdHeightmapTile toHeightmapTile(Object hmd) throws IllegalAccessException {
        if (hmd == null) return null;
        if (hmdFields == null) {
            throw new IllegalStateException("TD 桥: HeightmapData 字段未解析");
        }
        return new TdHeightmapTile(
                (short[][]) fieldGet(hmdFields[0], hmd),
                (short[][]) fieldGet(hmdFields[1], hmd),
                (short[][]) fieldGet(hmdFields[2], hmd),
                (short[][]) fieldGet(hmdFields[3], hmd),
                (byte[][]) fieldGet(hmdFields[4], hmd),
                fieldGetInt(hmdFields[5], hmd),
                fieldGetInt(hmdFields[6], hmd));
    }

    /**
     * 原版路适配器 (design 4.2): TdHeightmapTile 摊平为 TdRiverTile 形状.
     *
     * <p>heightmap 轴序 [localZ][localX] (fork 源码实证: 组装行对 Z, 列对 X), 按行主序
     * idx = z*width + x 摊平 — 与 TDF 路 elevation 同构, 下游零改动; 数值同为模型海拔米,
     * 无需换算. 气候/河流/水掩码原版路不存在, 置 null: 河流自然缺席 (生成器 null 容忍),
     * 海洋列由共享判据 elev &lt; 0 填海.</p>
     *
     * @param tile 高度图瓦片 (null 透传: fetchHeightmap 无结果时)
     * @param withBiomes 是否摊平群系索引 (原版 biomeIds 无条件填充; 反射缺席时防御跳过)
     * @return 统一形状瓦片; 入参 null 时返回 null
     */
    private static TdRiverTile adaptVanillaTile(TdHeightmapTile tile, boolean withBiomes) {
        if (tile == null) return null;
        int w = tile.width, h = tile.height;
        float[] elevation = new float[w * h];
        short[] biomeIdx = (withBiomes && tile.biomeIndexes != null) ? new short[w * h] : null;
        for (int z = 0; z < h; z++) {
            short[] elevRow = tile.heightmap[z];
            int base = z * w;
            for (int x = 0; x < w; x++) {
                elevation[base + x] = elevRow[x];
            }
            if (biomeIdx != null) {
                System.arraycopy(tile.biomeIndexes[z], 0, biomeIdx, base, w);
            }
        }
        return new TdRiverTile(elevation, null, biomeIdx, null, null, w, h);
    }

    private static Object fieldGet(Field f, Object target) throws IllegalAccessException {
        return (f != null) ? f.get(target) : null;
    }

    private static int fieldGetInt(Field f, Object target) throws IllegalAccessException {
        return (f != null) ? f.getInt(target) : 0;
    }
}
