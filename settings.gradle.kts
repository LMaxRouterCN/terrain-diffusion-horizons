// 根设置: 插件源 + Stonecutter 多版本节点声明 (6 节点矩阵)
// Root settings: plugin repositories + Stonecutter version node declarations.
pluginManagement {
	// 仓库序: KikuGie 前置 (stonecutter / loom-back-compat 插件的发行处),
	// 本机网络对部分海外 maven 不稳定, 可靠源优先 (LogFilter 同配方, 2026-11-03 实证)
	repositories {
		mavenLocal()
		mavenCentral()
		gradlePluginPortal()
		maven("https://maven.kikugie.dev/releases") { name = "KikuGie Releases" }
		maven("https://maven.kikugie.dev/snapshots") { name = "KikuGie Snapshots" }
		maven("https://maven.fabricmc.net/") { name = "Fabric" }
		maven("https://maven.parchmentmc.org") { name = "ParchmentMC" }
		maven("https://maven.neoforged.net/releases/") { name = "NeoForged" } // 本地 DNS 污染不可达, 仅 CI 兜底
	}
	includeBuild("build-logic")
}

plugins {
	id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
	// Keep in sync with the `stonecutter` version in gradle/libs.versions.toml!
	id("dev.kikugie.stonecutter") version "0.10-beta.1"
	id("dev.kikugie.loom-back-compat") version "0.4.1"
}

// [目录名带空格] Gradle 项目名不容空格: 显式固定为连字符形.
// 分发 jar 命名 (rootProject.name-版本+mc+loader-时间戳) 与 ModRootPlugin 依赖此名.
rootProject.name = "terrain-diffusion-horizons"

stonecutter {
	create(rootProject) {
		fun match(version: String, vararg loaders: String) =
			loaders.forEach { version("$version-$it", version).buildscript = "build.$it.gradle.kts" }

		// [TDH 1.1.0] 6 节点矩阵: fabric x3 / forge x1 / neoforge x2
		// (v1.0.0 单节点 1.20.1-forge → 1.1.0 六环境)
		match("1.21.11", "fabric", "neoforge")
		match("1.21.1", "fabric", "neoforge")
		match("1.20.1", "fabric", "forge")

		// [D1 max 2026-11-27] 日常活跃节点 = 1.20.1-forge (与 v1.0.0 连续, TDF 全功能宿主)
		vcsVersion = "1.20.1-forge"
	}
}