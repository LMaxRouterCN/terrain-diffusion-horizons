// Forge 节点构建脚本 (TDH: LogFilter 模板 + DH 本地 jar; 1.20.1 单节点, D1 日常活跃)
// 本地构建配方: C 盘默认 home (moddev 2.0.147 marker 缓存在 C) + TD_MIRROR=1 + zulu-17 + D:\temp
// (修正四件套, 见 [长期记忆: 089/032]; neo 节点才必须走 CI)
plugins {
	id("mod-platform")
	id("net.neoforged.moddev.legacyforge")
}

stonecutter {
	// [TDH] 仅 1.20.1 单一 forge 节点: 无跨版本 replacement 需求 (parchment 已随设计退役, 共享面 mojmap)
	files.disable(true, "**/platform/fabric/**", "**/platform/neoforge/**")
}

platform {
	loader = "forge"
	dependencies {
		required("minecraft") {
			forgeLikeVersionRange = prop("deps.minecraft")
		}
		required("forge") {
			forgeLikeVersionRange.set("[${prop("deps.forge")},)")
		}
		// [TDH] 软依赖双宿主 (modid 实证): DH = distanthorizons / TD forge 侧 = terrain_diffusion_mc (下划线)
		// DH 域 [3,): max 2026-11-26 裁决 (坑史: 上界 2.4 曾挡 DH 3.3.3 开机)
		optional("distanthorizons") {
			forgeLikeVersionRange.set("[3,)")
		}
		optional("terrain_diffusion_mc") {
			forgeLikeVersionRange.set("[0,)")
		}
	}
}

legacyForge {
	// 版本拼接格式: <mc>-<forge>, 如 1.20.1-47.2.30
	version = "${prop("deps.minecraft")}-${prop("deps.forge")}"

	runs {
		val devJvmArgs = propsList("mod", "dev_jvm_args")
		register("client") {
			client()
			gameDirectory = file("run/")
			ideName = "Forge Client (${stonecutter.current.version})"
			programArgument("--username=Dev")
			jvmArguments.addAll(devJvmArgs)
		}
		register("server") {
			server()
			gameDirectory = file("run/")
			ideName = "Forge Server (${stonecutter.current.version})"
			jvmArguments.addAll(devJvmArgs)
		}
	}

	mods {
		register(prop("mod.id")) {
			sourceSet(sourceSets["main"])
		}
	}
}

repositories {
	mavenCentral()
}

dependencies {
	// NightConfig: 编译期需要 (TdConfig import), 运行期由 Forge 发行版自带, 仅 compileOnly 不嵌入
	compileOnly("com.electronwill.night-config:core:${prop("deps.nightconfig")}")
	compileOnly("com.electronwill.night-config:toml:${prop("deps.nightconfig")}")
	// [TDH] DH 发行 jar: compileOnly 本地文件 (R1 已闭, 同 fabric 节点注)
	compileOnly(rootProject.files("libs/${prop("deps.dh-jar")}"))
}

// legacyforge 的产物任务必须晚于 stonecutter 源码生成 (节点源码先切版本再编译)
tasks.named("createMinecraftArtifacts") {
	dependsOn(tasks.named("stonecutterGenerate"))
}