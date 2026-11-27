// Fabric 节点构建脚本 (TDH: LogFilter 模板裁剪 + DH 本地 jar compileOnly)
// Fabric node build script: LogFilter template, plus the DH jar on the compile classpath.
plugins {
	id("mod-platform")
	id("dev.kikugie.loom-back-compat")
}

stonecutter {
	// 1.21.11+ mojmap 类名漂移: ResourceLocation -> Identifier (LogFilter 同款 replacement)
	replacements.string(current.parsed >= "1.21.11") {
		replace("ResourceLocation", "Identifier")
		replace("location()", "identifier()")
	}
	// active 节点裸编共享根 src, //? 门控注释对 javac 不可见:
	// 排除另外两家平台源 (DisabledSourceSpec 路径排除, 相对 src/main)
	files.disable(true, "**/platform/forge/**", "**/platform/neoforge/**")
}

platform {
	loader = "fabric"
	dependencies {
		required("minecraft") {
			fabricLikeVersionRange = prop("deps.minecraft")
		}
		required("fabricloader") {
			fabricLikeVersionRange = ">=${prop("deps.fabric-loader")}"
		}
		// [TDH] 软依赖双宿主 (modid jar manifest 实证 2026-11-27):
		// DH = distanthorizons (全 loader 统一); TD fabric 侧 = terrain-diffusion-mc (连字符,
		// 与 forge/neo 侧的 terrain_diffusion_mc 下划线形态不同 — 各节点各声明各的, 勿互抄)
		optional("distanthorizons") {
			fabricLikeVersionRange = ">=3.0.0"
		}
		optional("terrain-diffusion-mc") {
			fabricLikeVersionRange = "*"
		}
		// [TDH] 不依赖 fabric-api: 消费面仅 fabric-loader + 原版 MC 类 (DH/TD 自带各自的声明)
	}
}

loom {
	val devJvmArgs = propsList("mod", "dev_jvm_args")
	runs.named("client") {
		client()
		generateRunConfig.set(true)
		runDirectory.set(layout.projectDirectory.dir("run"))
		programArguments.add("--username=Dev")
		jvmArguments.addAll(devJvmArgs)
		displayName.set("Fabric Client")
	}
	runs.named("server") {
		server()
		generateRunConfig.set(true)
		runDirectory.set(layout.projectDirectory.dir("run"))
		jvmArguments.addAll(devJvmArgs)
		displayName.set("Fabric Server")
	}
}

repositories {
	// NightConfig (core + toml) 在 Maven Central, 无需其他源
	mavenCentral()
}

configurations.all {
	resolutionStrategy {
		force("net.fabricmc:fabric-loader:${prop("deps.fabric-loader")}")
	}
}

dependencies {
	minecraft("com.mojang:minecraft:${prop("deps.minecraft")}")
	mappings(loom.layered {
		officialMojangMappings()
	})
	modImplementation("net.fabricmc:fabric-loader:${prop("deps.fabric-loader")}")
	// [TDH] DH 发行 jar (API 消费面, 22+ 类零 MC 型 javap 实证): compileOnly 本地文件依赖,
	// 不经 loom remap (R1 已闭). 运行期由玩家实例自带 DH 提供.
	// 注: files() 对缺失路径静默容错 (v1.0.0 坑) — 路径错表现为编译期 package does not exist, 显性可自愈
	compileOnly(rootProject.files("libs/${prop("deps.dh-jar")}"))
	// NightConfig: TOML 配置读取 (Apache-2.0), fabric 运行时无自带 → jar-in-jar 嵌入
	implementation(include("com.electronwill.night-config:core:${prop("deps.nightconfig")}")!!)
	implementation(include("com.electronwill.night-config:toml:${prop("deps.nightconfig")}")!!)
}