// 根构建脚本: mod-root 插件装配 + stonecutter 参数 (loader 常量)
// Root build script: applies mod-root plugin and declares stonecutter loader constants.
plugins {
	alias(libs.plugins.mod.publish.plugin)
	alias(libs.plugins.loom.back.compat).apply(false)
	alias(libs.plugins.neoforged.moddev).apply(false)
	// forge 节点脚本 id() 引用 (legacyforge 与 moddev 同 artifact 同版本)
	alias(libs.plugins.legacyforge.moddev).apply(false)
	id("mod-root")
}

stonecutter active file(".sc_active_version")

stonecutter parameters {
	// loader 常量: 节点源码里 //? fabric { } / //? forge { } / //? neoforge { } 块的开关依据
	// Loader constants: toggles for //? loader { } blocks in shared sources.
	constants.match(current.project.substringAfterLast('-'), "fabric", "forge", "neoforge")
	// [TDH] 无 Constants.java: 不声明 swaps (LogFilter 的 mod_version 占位符体系本项目不需要)
}