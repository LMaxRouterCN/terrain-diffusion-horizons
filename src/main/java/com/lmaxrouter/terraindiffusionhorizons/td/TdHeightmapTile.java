package com.lmaxrouter.terraindiffusionhorizons.td;

/**
 * HeightmapData 镜像 POJO (migration 1.1.0 design 4.2).
 *
 * <p>字段与 TD HeightmapData 对应 (桥统一命名: biomeIndexes - 原版字段名为
 * biomeIds, 桥转换时归一). riverWater / riverWaterSurface / snowLayers 为
 * TDF 独有, 原版路为 null, 消费方按可空处理.</p>
 */
public final class TdHeightmapTile {

    /** 高度图 (模型海拔米; 与 TD 同构). */
    public final short[][] heightmap;
    /** 群系索引 (桥统一命名; 原版=biomeIds). */
    public final short[][] biomeIndexes;
    /** 河水深度层; TDF 独有, 原版 null. */
    public final short[][] riverWater;
    /** 河湖水面 (模型海拔米; NO_FLUVIAL_WATER=无水); TDF 独有, 原版 null. */
    public final short[][] riverWaterSurface;
    /** 雪层计数 (1 = vanilla 单层); 未知为 null. */
    public final byte[][] snowLayers;
    /** X 向列数. */
    public final int width;
    /** Z 向列数. */
    public final int height;

    /**
     * 构造: 持有各数据矩阵 (引用直持, 只读约定).
     *
     * @param heightmap         高度矩阵
     * @param biomeIndexes      群系索引矩阵
     * @param riverWater        河水深度层 (TDF 独有, 原版 null)
     * @param riverWaterSurface 河湖水面 (模型海拔米; 哨兵 = 无水)
     * @param snowLayers        雪层计数 (1 = vanilla 单层; 未知 null)
     * @param width             X 向列数
     * @param height            Z 向列数
     */
    public TdHeightmapTile(short[][] heightmap, short[][] biomeIndexes, short[][] riverWater,
                           short[][] riverWaterSurface, byte[][] snowLayers, int width, int height) {
        this.heightmap = heightmap;
        this.biomeIndexes = biomeIndexes;
        this.riverWater = riverWater;
        this.riverWaterSurface = riverWaterSurface;
        this.snowLayers = snowLayers;
        this.width = width;
        this.height = height;
    }
}
