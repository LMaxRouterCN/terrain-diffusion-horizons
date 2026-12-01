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

// [TDH] .sc_active_version = 本地 IDE 激活节点状态, 被 .gitignore 有意排除 (not for repo);
// CI 全新 runner / 新 clone 缺此文件时 stonecutter active 配置阶段直接 NoSuchFileException
// (实证: CI run 46765360016 / [长期记忆: 202]); 在此自播种默认节点, 任何环境开箱即跑 (配置自播种)。
// [TDH] Seed the git-ignored active-version state file when missing so fresh clones / CI work out of the box.
if (!file(".sc_active_version").exists()) file(".sc_active_version").writeText("1.20.1-forge")
stonecutter active file(".sc_active_version")

stonecutter parameters {
	// loader 常量: 节点源码里 //? fabric { } / //? forge { } / //? neoforge { } 块的开关依据
	// Loader constants: toggles for //? loader { } blocks in shared sources.
	constants.match(current.project.substringAfterLast('-'), "fabric", "forge", "neoforge")
	// [TDH] 无 Constants.java: 不声明 swaps (LogFilter 的 mod_version 占位符体系本项目不需要)
}