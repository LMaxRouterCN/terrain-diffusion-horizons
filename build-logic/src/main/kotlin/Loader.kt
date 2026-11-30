@file:Suppress("unused")

import kotlinx.serialization.encodeToString
import me.modmuss50.mpp.platforms.modrinth.ModrinthEnvironment
import org.gradle.api.NamedDomainObjectContainer
import java.util.*

sealed class Loader(val id: String) {
	abstract val modManifestPath: String
	abstract val excludedResources: List<String>

	open val isFabricLike: Boolean = false

	abstract fun generateManifest(ctx: Context): String

	// [TDH] pack.mcmeta 统一生成 (修复 1.1.0 迁移回归: excludedResources 曾把它挡在 jar 外,
	// Forge 报 Missing metadata in pack + 进世界数据包警告窗, 2026-11-30 max 实测) —
	// pack_format 随 MC 版本走 (ctx.packFormat), 与 manifest 版本段同性质, 故同管线生成;
	// 三 loader 同待遇 (fabric 虽不消费 datapack 面也生成, 行为统一零成本)
	val packMcmetaPath: String get() = "pack.mcmeta"
	open fun generatePackMcmeta(ctx: Context): String {
		// description 空则回退 modName (空描述合法但不优雅)
		val desc = ctx.description.ifBlank { ctx.modName }
		return JSON.encodeToString(PackMcmeta(pack = PackInfo(description = desc, packFormat = ctx.packFormat)))
	}

	object Fabric : Loader("fabric") {
		override val isFabricLike = true
		override val modManifestPath = "fabric.mod.json"
		// [TDH] 无 AT: pack.mcmeta 改为基类统一生成 (不再排除, 见 generatePackMcmeta)
		override val excludedResources = listOf(
			"META-INF/mods.toml", "META-INF/neoforge.mods.toml", ".cache"
		)

		override fun generateManifest(ctx: Context): String {
			val manifest = FabricManifest(
				id = ctx.modId,
				name = ctx.modName,
				version = ctx.baseVersion,
				authors = ctx.authors,
				contributors = ctx.contributors,
				contact = mapOf(
					"sources" to ctx.sourcesUrl, "issues" to ctx.issuesUrl, "homepage" to ctx.homepageUrl
				),
				description = ctx.description,
				icon = ctx.icon,
				license = ctx.licenseName,
				environment = when (ctx.environment) {
					ModrinthEnvironment.CLIENT_ONLY, ModrinthEnvironment.SINGLEPLAYER_ONLY -> "client"

					ModrinthEnvironment.DEDICATED_SERVER_ONLY -> "server"

					ModrinthEnvironment.SERVER_ONLY, ModrinthEnvironment.SERVER_ONLY_CLIENT_OPTIONAL,
					ModrinthEnvironment.CLIENT_ONLY_SERVER_OPTIONAL, ModrinthEnvironment.CLIENT_AND_SERVER,
					ModrinthEnvironment.CLIENT_OR_SERVER_PREFERS_BOTH, ModrinthEnvironment.CLIENT_OR_SERVER -> "*"
				},
				// [TDH] entrypoints 仅 main (无 client 入口 / 无 datagen / 无 AW)
				// [LogFilter 2026-11-03 教训沿用] 包根 = modGroup (无 modId 段), 原模板 group.modid 拼法
				// 适配 com.example.modtemplate 型结构, 用在本项目 = 运行期 ClassNotFound
				entrypoints = mapOf(
					"main" to listOf("${ctx.modGroup}.platform.fabric.FabricMod")
				),
				depends = ctx.extension.dependencies.required.associate { it.modid.get() to it.fabricLikeVersionRange.get() },
				recommends = ctx.extension.dependencies.optional.associate { it.modid.get() to it.fabricLikeVersionRange.get() },
				breaks = ctx.extension.dependencies.incompatible.associate { it.modid.get() to it.fabricLikeVersionRange.get() },
				provides = ctx.extension.dependencies.embeds.map { it.modid.get() }
			)
			return JSON.encodeToString(manifest)
		}
	}

	sealed class ForgeLike(id: String) : Loader(id) {
		// [TDH] 无 AW: 砍 "aw/*.accesswidener" 死排除规则
		override val excludedResources = listOf(
			"fabric.mod.json", ".cache"
		)

		override fun generateManifest(ctx: Context): String {
			val forgeDeps = mutableListOf<ForgeDependency>()

			fun addDeps(container: NamedDomainObjectContainer<Dependency>, type: String) {
				container.forEach {
					forgeDeps.add(
						ForgeDependency(
							modId = it.modid.get(),
							side = it.environment.get().uppercase(Locale.ROOT),
							versionRange = it.forgeLikeVersionRange.get(),
							mandatory = type == "required",
							type = type
						)
					)
				}
			}

			addDeps(ctx.extension.dependencies.required, "required")
			addDeps(ctx.extension.dependencies.optional, "optional")
			addDeps(ctx.extension.dependencies.incompatible, "incompatible")

			val manifest = ForgeManifest(
				license = ctx.licenseName,
				issueTrackerURL = ctx.issuesUrl,
				clientSideOnly = !ctx.environmentPhysicalServer,
				mods = listOf(
					ForgeMod(
						modId = ctx.modId,
						displayName = ctx.modName,
						version = ctx.baseVersion,
						displayURL = ctx.homepageUrl,
						modUrl = ctx.homepageUrl,
						logoFile = ctx.icon,
						iconFile = ctx.icon,
						authors = ctx.authors.joinToString(", "),
						credits = "${ctx.authors.joinToString(", ")} Contributors: ${ctx.contributors.joinToString(", ")}",
						description = ctx.description
					)
				),
				dependencies = mapOf(ctx.modId to forgeDeps)
			)

			return TOML.encodeToString(manifest)
		}
	}

	object NeoForge : ForgeLike("neoforge") {
		override val modManifestPath = "META-INF/neoforge.mods.toml"
		override val excludedResources = super.excludedResources + "META-INF/mods.toml"
	}

	object Forge : ForgeLike("forge") {
		override val modManifestPath = "META-INF/mods.toml"
		// [TDH] loaderVersion 维持默认 "[2,)" 不参数化: 区间涵盖 Forge 47.x 与 NeoForge 21.x
		// 全部 javafml 版本 (LogFilter 跨 1.18.2-1.20.1 三 forge 节点实证 + 版本数学)
		override val excludedResources = super.excludedResources + "META-INF/neoforge.mods.toml"
	}

	companion object {
		fun of(id: String): Loader = when (id) {
			"fabric" -> Fabric
			"neoforge" -> NeoForge
			"forge" -> Forge
			else -> error("Unknown loader: '$id'")
		}
	}
}
