package com.lmaxrouter.terraindiffusionhorizons.platform.forge;

import com.lmaxrouter.terraindiffusionhorizons.Bootstrap;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Forge 壳 (migration 1.1.0 design 4.4): @Mod 入口 + config 目录注入 → 通用 Bootstrap.
 *
 * <p>javafml 入口 = 本类构造器 (mods.toml 由 build-logic 生成; 注解扫描发现,
 * 无 entrypoint 声明). FMLPaths 仅在 platform 壳层出现 — TdConfig 已去 loader 化.</p>
 */
@Mod(Bootstrap.MOD_ID)
public final class ForgeMod {

    /** javafml 入口 (config 目录注入 → 通用 Bootstrap). */
    public ForgeMod() {
        Bootstrap.boot(FMLPaths.CONFIGDIR.get());
    }
}
