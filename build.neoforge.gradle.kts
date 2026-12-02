// NeoForge 节点构建脚本 (TDH: LogFilter 模板 + DH 本地 jar; 1.21.1 + 1.21.11 两节点)
// 本地可构建 (2026-12-02 探针实证 1.21.1/1.21.11 冷链绿: forgecdn+init 覆盖全部构件, 工具件走 Gradle 层解析注入 NFRT, 见 README 编译章节); 旧 "仅 CI" 结论作废
plugins {
	id("mod-platform")
	id("net.neoforged.moddev")
}

stonecutter {
	// 1.21.11+ mojmap 类名漂移: ResourceLocation -> Identifier
	replacements.string(current.parsed >= "1.21.11") {
		replace("ResourceLocation", "Identifier")
		replace("location()", "identifier()")
	}
	// active 节点裸编共享根 src: 排除另外两家平台源
	files.disable(true, "**/platform/fabric/**", "**/platform/forge/**")
}

platform {
	loader = "neoforge"
	dependencies {
		required("minecraft") {
			forgeLikeVersionRange = prop("deps.minecraft")
		}
		required("neoforge") {
			forgeLikeVersionRange.set("[${prop("deps.neoforge")},)")
		}
		// [TDH] 软依赖双宿主 (modid 实证): DH = distanthorizons / TD neo 侧 = terrain_diffusion_mc (下划线)
		optional("distanthorizons") {
			forgeLikeVersionRange.set("[3,)")
		}
		optional("terrain_diffusion_mc") {
			forgeLikeVersionRange.set("[0,)")
		}
	}
}

neoForge {
	version = prop("deps.neoforge")

	runs {
		val devJvmArgs = propsList("mod", "dev_jvm_args")
		register("client") {
			client()
			gameDirectory = file("run/")
			ideName = "NeoForge Client (${stonecutter.current.version})"
			programArgument("--username=Dev")
			jvmArguments.addAll(devJvmArgs)
		}
		register("server") {
			server()
			gameDirectory = file("run/")
			ideName = "NeoForge Server (${stonecutter.current.version})"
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
	// forgecdn.net/releases 与官方 releases 仓同源且直连可达 (2026-12-01 实测); CI 上同样可达, content filter 限 net.neoforged 组
	maven("https://neoforged.forgecdn.net/releases/") {
		name = "NeoForgedCDN"
		content { includeGroup("com.google.code.gson"); includeGroup("cpw.mods"); includeGroup("info.picocli"); includeGroup("io.codechicken"); includeGroup("net.fabricmc"); includeGroup("net.minecraftforge"); includeGroup("net.neoforged"); includeGroup("net.neoforged.accesstransformers"); includeGroup("net.neoforged.fancymodloader"); includeGroup("net.neoforged.installertools"); includeGroup("net.neoforged.jst"); includeGroup("org.eclipse.jdt") }
	}
}

dependencies {
	// NightConfig: 编译期需要, 运行期由 NeoForge 发行版自带, 仅 compileOnly 不嵌入
	compileOnly("com.electronwill.night-config:core:${prop("deps.nightconfig")}")
	compileOnly("com.electronwill.night-config:toml:${prop("deps.nightconfig")}")
	// [TDH] DH 发行 jar: compileOnly 本地文件 (R1 已闭, 同 fabric 节点注)
	compileOnly(rootProject.files("libs/${prop("deps.dh-jar")}"))
}

// moddev 的产物任务必须晚于 stonecutter 源码生成 (节点源码先切版本再编译)
tasks.named("createMinecraftArtifacts") {
	dependsOn(tasks.named("stonecutterGenerate"))
}