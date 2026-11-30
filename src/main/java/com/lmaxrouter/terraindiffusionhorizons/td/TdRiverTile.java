package com.lmaxrouter.terraindiffusionhorizons.td;

/**
 * RiverTerrainData 镜像 POJO (migration 1.1.0 design 4.2).
 *
 * <p>字段与 TDF RiverTerrainData 逐一对应 (桥统一命名: biomeIndexes);
 * 原版路 (VANILLA) 不产出本 POJO - 原版无 getRiverTerrainData.</p>
 */
public final class TdRiverTile {

    /** 模型海拔米 (逐列). */
    public final float[] elevation;
    /** 气候特征 (逐列). */
    public final float[] climate;
    /** 群系索引 (逐列; 桥统一命名, TDF 字段名即 biomeIndexes). */
    public final short[] biomeIndexes;
    /** 水掩码 (逐列). */
    public final byte[] waterMask;
    /** 稳定河湖水面 (模型海拔米; NaN = 无河湖水; 可为 null). */
    public final float[] waterSurface;
    /** X 向列数. */
    public final int width;
    /** Z 向列数. */
    public final int height;

    /**
     * 构造: 持有各数据数组 (引用直持, 只读约定).
     *
     * @param elevation   高程 (逐列)
     * @param climate     气候特征 (逐列)
     * @param biomeIndexes 群系索引 (逐列)
     * @param waterMask   水掩码 (逐列)
     * @param waterSurface 稳定河湖水面 (模型海拔米; NaN = 无河湖水)
     * @param width       X 向列数
     * @param height      Z 向列数
     */
    public TdRiverTile(float[] elevation, float[] climate, short[] biomeIndexes,
                       byte[] waterMask, float[] waterSurface, int width, int height) {
        this.elevation = elevation;
        this.climate = climate;
        this.biomeIndexes = biomeIndexes;
        this.waterMask = waterMask;
        this.waterSurface = waterSurface;
        this.width = width;
        this.height = height;
    }
}
