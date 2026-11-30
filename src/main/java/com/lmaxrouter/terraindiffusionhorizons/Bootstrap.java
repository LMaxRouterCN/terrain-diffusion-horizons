package com.lmaxrouter.terraindiffusionhorizons;

import com.lmaxrouter.terraindiffusionhorizons.dh.DhCompat;
import com.lmaxrouter.terraindiffusionhorizons.td.TdHostBridge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * 通用启动序 (loader 无关; migration 1.1.0 design 4.4).
 *
 * <p>platform 壳 (forge/fabric/neoforge) 构造期唯一入口:
 * config 目录注入 → TD 桥 init (Class.forName 能力探测) → DhCompat 挂钩.
 * loader 侧探测退役 (design 4.3): TD 在场性由桥裁判,
 * DH 在场性由 DhCompat 类引用的 NoClassDefFoundError 兜底 —
 * 双宿主语义与 v1.0.0 主类 (ModList.isLoaded) 等价.</p>
 */
public final class Bootstrap {

    /** modid (stonecutter.properties.toml mod.id 的唯一权威). */
    public static final String MOD_ID = "terraindiffusionhorizons";
    /** 全局日志器 (loader 无关). */
    public static final Logger LOG = LoggerFactory.getLogger("TerrainDiffusionHorizons");

    private Bootstrap() {
    }

    /**
     * platform 壳构造期调用 (唯一入口).
     *
     * @param gameConfigDir 游戏实例 config 根目录 (forge 壳: FMLPaths.CONFIGDIR.get())
     */
    public static void boot(Path gameConfigDir) {
        try {
            TdConfig.inject(gameConfigDir);
        } catch (Throwable t) {
            LOG.warn("config 目录注入失败 (配置走默认值): {}", t.toString());
        }
        try {
            TdHostBridge bridge = TdHostBridge.init();
            LOG.info("壳启动: TD 桥能力 = {}", bridge.capability());
        } catch (Throwable t) {
            LOG.warn("TD 桥初始化异常 (后续按缺席语义兜底): {}", t.toString());
        }
        try {
            DhCompat.register();
        } catch (NoClassDefFoundError e) {
            LOG.info("Distant Horizons 不在场, 兼容层闲置 (这是设计内行为, 非错误)");
        }
    }
}
