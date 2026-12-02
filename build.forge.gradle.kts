// Forge 节点构建脚本 (TDH: LogFilter 模板 + DH 本地 jar; 1.20.1 单节点, D1 日常活跃)
// 本地构建: 任意 GRADLE_USER_HOME 均可 (2026-12-02 六节点探针实证, 含 1.20.1-forge 全冷链绿)
// 受限网络三件套见 README 编译章节; paths 只列 64 位 JDK — 32 位在 NFRT decompile -Xmx4G 处炸 (见 [长期记忆: 032] 同源网络坑)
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
	// [TDH] NeoForged 官方文件 CDN: maven.neoforged.net 在本地被 SNI 阻断 (见 [长期记忆: 032]),
	// forgecdn.net/releases 与官方 releases 仓同源且直连可达 (2026-12-01 实测); CI 上同样可达, content filter 限 net.neoforged 系组
	// (对称 build.neoforge.gradle.kts 同款声明; legacyforge 链的 neoform-runtime 等构件解析亦受益)
	maven("https://neoforged.forgecdn.net/releases/") {
		name = "NeoForgedCDN"
		content { includeGroup("com.google.code.gson"); includeGroup("cpw.mods"); includeGroup("info.picocli"); includeGroup("io.codechicken"); includeGroup("net.fabricmc"); includeGroup("net.minecraftforge"); includeGroup("net.neoforged"); includeGroup("net.neoforged.accesstransformers"); includeGroup("net.neoforged.fancymodloader"); includeGroup("net.neoforged.installertools"); includeGroup("net.neoforged.jst"); includeGroup("org.eclipse.jdt") }
	}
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
