import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.SerialName

@Serializable
data class FabricManifest(
	val schemaVersion: Int = 1,
	val id: String,
	val name: String,
	val version: String,
	val authors: List<String>,
	val contributors: List<String>,
	val contact: Map<String, String>,
	val custom: JsonObject? = null,
	val description: String,
	val icon: String,
	val license: String,
	val environment: String,
	val entrypoints: Map<String, List<String>>,
	// [TDH] 无 AW / mixin: 对应字段不存在 (沿 LogFilter 裁剪形态)
	val depends: Map<String, String> = emptyMap(),
	val recommends: Map<String, String> = emptyMap(),
	val breaks: Map<String, String> = emptyMap(),
	val provides: List<String> = emptyList()
)

@Serializable
data class ForgeManifest(
	val modLoader: String = "javafml",
	val loaderVersion: String = "[2,)",
	val license: String,
	val issueTrackerURL: String,
	val clientSideOnly: Boolean,
	val mods: List<ForgeMod>,
	val dependencies: Map<String, List<ForgeDependency>> = emptyMap()
)

@Serializable
data class ForgeMod(
	val modId: String,
	val displayName: String,
	val version: String,
	val displayURL: String,
	val modUrl: String,
	val logoFile: String,
	val iconFile: String,
	val authors: String,
	val logoBlur: Boolean = false,
	val credits: String,
	val description: String
)

@Serializable
data class ForgeDependency(
	val modId: String,
	val side: String,
	val versionRange: String,
	val mandatory: Boolean,
	val type: String
)

// [TDH] pack.mcmeta 序列化模型: pack_format 随 MC 版本映射 (Context.packFormat)
// 修复 1.1.0 迁移丢失 pack.mcmeta 的回归 (excludedResources 曾挡住, 已移除)
@Serializable
data class PackMcmeta(
	@SerialName("pack")
	val pack: PackInfo
)

@Serializable
data class PackInfo(
	val description: String,
	@SerialName("pack_format")
	val packFormat: Int
)
