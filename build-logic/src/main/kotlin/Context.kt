import dev.kikugie.stonecutter.build.StonecutterBuildExtension
import me.modmuss50.mpp.platforms.modrinth.ModrinthEnvironment
import org.gradle.api.JavaVersion
import org.gradle.api.Project

class Context(
	val project: Project,
	val extension: ModPlatformExtension,
	val loader: Loader,
	val stonecutter: StonecutterBuildExtension
) {
	private fun require(key: String): String =
		runCatching { project.sc.properties.getAs<String>(key) }.getOrNull()?.takeIf { it.isNotBlank() }
			?: error("Missing required property '$key' in stonecutter.properties.toml")

	private fun optional(key: String, fallback: String = ""): String =
		runCatching { project.sc.properties.getAs<String>(key) }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback

	val currentMcVersion: String by lazy {
		stonecutter.current.version
	}

	val modId: String by lazy { require("mod.id") }
	val modName: String by lazy { require("mod.name") }
	val modGroup: String by lazy { require("mod.group") }
	val modVersion: String by lazy { require("mod.version") }
	val channelTag: String by lazy { optional("mod.channel_tag") }
	val description: String by lazy { optional("mod.description") }
	val licenseName: String by lazy { require("mod.license.name") }
	val licenseUrl: String by lazy { require("mod.license.url") }
	val licenseDist: String by lazy { optional("mod.license.dist", "repo") }
	val inceptionYear: String by lazy { optional("mod.inception_year") }
	// [TDH] 图标路径可配置: fabric.mod.json 的 icon 与 mods.toml 的 logoFile/iconFile 共用 (本体 pack.png)
	val icon: String by lazy { optional("mod.icon", "assets/icon.png") }

	// [TDH] pack.mcmeta 的 pack_format (MC 资源/数据包格式号, mod jar 挂载为内置包时校验):
	// - 1.20-1.20.1=15: v1.0.0 jar 的 pack.mcmeta 实物在 TEST 1.20.1-forge 长期运行, 运行实证
	// - 1.20.2=18 / 1.20.3-1.20.4=22: 记忆值未实证, 对应节点激活时以 version.json packVersion 校准
		// - 1.21-1.21.1=34 / 1.21.11=75: client jar version.json resource 字段实证 (1.21.1: resource=34/data=48; 1.21.11: resource_major=75/data_major=94; protocol 767/774 交叉)
	// - 未覆盖版本 fail-loud: build 期炸出校准点 (lazy 保证 configure 期不求值)
	val packFormat: Int by lazy {
		when {
			stonecutter.eval(currentMcVersion, ">=1.20") && !stonecutter.eval(currentMcVersion, ">=1.20.2") -> 15
			!stonecutter.eval(currentMcVersion, ">=1.20.3") -> 18
			!stonecutter.eval(currentMcVersion, ">=1.20.5") -> 22
			stonecutter.eval(currentMcVersion, ">=1.21") && !stonecutter.eval(currentMcVersion, ">=1.21.2") -> 34 // [TDH] 1.21-1.21.1 (client jar version.json resource=34 实证)
			stonecutter.eval(currentMcVersion, ">=1.21.11") && !stonecutter.eval(currentMcVersion, ">=1.22") -> 75 // [TDH] 仅 1.21.11 (version.json resource_major=75, DetectedVersion 字节码 bipush 75 交叉); 1.21.2-1.21.10 仍 fail-loud
			else -> error("pack_format for MC $currentMcVersion not verified - check version.json packVersion")
		}
	}

	val environment: ModrinthEnvironment by lazy {
		val env = require("mod.environment")
		runCatching { ModrinthEnvironment.valueOf(env.uppercase()) }.getOrElse {
			val entries = ModrinthEnvironment.entries.joinToString { it.name.lowercase() }
			error("""
				Invalid mod.environment '$env' in stonecutter.properties.toml.
				Valid values: $entries
				See https://github.com/modmuss50/mod-publish-plugin/blob/main/src/main/kotlin/me/modmuss50/mpp/platforms/modrinth/ModrinthEnvironment.kt for documentation.
			""".trimIndent()
			)
		}
	}
	val environmentPhysicalClient: Boolean by lazy {
		when (environment) {
			ModrinthEnvironment.DEDICATED_SERVER_ONLY -> false

			ModrinthEnvironment.CLIENT_ONLY,
			ModrinthEnvironment.SERVER_ONLY,
			ModrinthEnvironment.CLIENT_AND_SERVER,
			ModrinthEnvironment.SERVER_ONLY_CLIENT_OPTIONAL,
			ModrinthEnvironment.CLIENT_ONLY_SERVER_OPTIONAL,
			ModrinthEnvironment.CLIENT_OR_SERVER_PREFERS_BOTH,
			ModrinthEnvironment.CLIENT_OR_SERVER,
			ModrinthEnvironment.SINGLEPLAYER_ONLY -> true
		}
	}
	val environmentPhysicalServer: Boolean by lazy {
		when (environment) {
			ModrinthEnvironment.CLIENT_ONLY,
			ModrinthEnvironment.SINGLEPLAYER_ONLY -> false

			ModrinthEnvironment.SERVER_ONLY,
			ModrinthEnvironment.DEDICATED_SERVER_ONLY,
			ModrinthEnvironment.CLIENT_AND_SERVER,
			ModrinthEnvironment.SERVER_ONLY_CLIENT_OPTIONAL,
			ModrinthEnvironment.CLIENT_ONLY_SERVER_OPTIONAL,
			ModrinthEnvironment.CLIENT_OR_SERVER_PREFERS_BOTH,
			ModrinthEnvironment.CLIENT_OR_SERVER -> true
		}
	}

	val authors: List<String> by lazy {
		runCatching {
			project.sc.properties.raw("mod.authors").asList().map { it.toString() }
		}.getOrElse { error("Missing or malformed 'mod.authors' in stonecutter.properties.toml") }
	}

	val contributors: List<String> by lazy {
		runCatching {
			project.sc.properties.raw("mod.contributors").asList().map { it.toString() }
		}.getOrElse { emptyList() }
	}

	val sourcesUrl: String by lazy { require("mod.sources_url") }
	val homepageUrl: String by lazy { require("mod.homepage_url") }
	val discordUrl: String by lazy { optional("mod.discord_url") }
	val issuesUrl: String by lazy { optional("mod.issues_url", "$sourcesUrl/issues") }

	val isSnapshot: Boolean by lazy { !project.envTrue("MOD_IS_RELEASE") }
	val baseVersion: String by lazy { "$modVersion$channelTag" }
	val snapshotSuffix: String by lazy { if (isSnapshot) "-SNAPSHOT" else "" }
	val fullVersion: String by lazy { "$baseVersion-${loader.id}+$currentMcVersion$snapshotSuffix" }
	val basicVersion: String by lazy { "$baseVersion$snapshotSuffix" }

	val publishAdditionalVersions: List<String> by lazy {
		project.sc.properties.rawOrNull("publish.additionalVersions")?.to<List<String>>().orEmpty()
	}

	val javaVersion: JavaVersion by lazy {
		when {
			stonecutter.eval(currentMcVersion, ">=26") -> JavaVersion.VERSION_25
			stonecutter.eval(currentMcVersion, ">=1.20.5") -> JavaVersion.VERSION_21
			stonecutter.eval(currentMcVersion, ">=1.18") -> JavaVersion.VERSION_17
			stonecutter.eval(currentMcVersion, ">=1.17") -> JavaVersion.VERSION_16
			else -> JavaVersion.VERSION_1_8
		}
	}
}
