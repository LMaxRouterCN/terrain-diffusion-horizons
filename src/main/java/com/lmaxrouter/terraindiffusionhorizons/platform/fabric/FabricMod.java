package com.lmaxrouter.terraindiffusionhorizons.platform.fabric;

import com.lmaxrouter.terraindiffusionhorizons.Bootstrap;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Fabric 壳 (migration 1.1.0 design 4.4): ModInitializer 入口 + config 目录注入 → 通用 Bootstrap.
 *
 * <p>fabric.mod.json 由 build-logic 生成, entrypoints.main = 本类 (Loader.kt 生成端
 * 已指向 modGroup.platform.fabric.FabricMod — LogFilter entrypoint 拼错 ClassNotFound
 * 教训的镜像位)。FabricLoader.getConfigDir() 仅在 platform 壳层出现 — TdConfig 已去
 * loader 化。onInitialize 与 forge 壳构造器同为 loader 生命周期早段, Bootstrap.boot
 * 语义等价 (双端: fabric.mod.json environment=* 生成端已定)。</p>
 */
public final class FabricMod implements ModInitializer {

    @Override
    public void onInitialize() {
        // [TDH] fabric 壳唯一职责: config 目录注入 → 通用 Bootstrap (design 4.4)
        Bootstrap.boot(FabricLoader.getInstance().getConfigDir());
    }
}