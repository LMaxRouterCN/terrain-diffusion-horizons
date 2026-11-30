import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.provider.Property
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.api.tasks.Copy
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.javadoc.Javadoc
import org.gradle.external.javadoc.StandardJavadocDocletOptions
import org.gradle.api.tasks.TaskAction
import org.gradle.jvm.tasks.Jar
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.assign
import org.gradle.kotlin.dsl.attributes
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.expand
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.the
import org.gradle.kotlin.dsl.withType
import org.gradle.language.jvm.tasks.ProcessResources
import org.gradle.plugins.ide.idea.model.IdeaModel
import javax.inject.Inject

abstract class ModPlatformPlugin @Inject constructor() : Plugin<Project> {
	override fun apply(project: Project) = with(project) {
		val inferredLoader = Loader.of(project.buildFile.name.substringAfter('.').replace(".gradle.kts", ""))

		val extension = extensions.create("platform", ModPlatformExtension::class.java).apply {
			loader.convention(inferredLoader.id)
		}

		when (inferredLoader) {
			is Loader.Fabric -> {
				// [TDH] fabric 分发 jar = loomx modJar (remap 产物): convention 用 provider 惰性求值,
				// loom-back-compat 在本插件之后应用, apply 期强取会炸 (configureEach 内取才安全)
				extension.jarTask.convention(providers.provider {
					extensions.getByType<dev.kikugie.loomx.LoomCompatProjectExtension>().modJar.name
				})
				extension.sourcesJarTask.convention(providers.provider {
					extensions.getByType<dev.kikugie.loomx.LoomCompatProjectExtension>().modSourcesJar.name
				})
			}

			is Loader.Forge -> {
				extension.jarTask.convention("reobfJar")
				extension.sourcesJarTask.convention("sourcesJar")
			}

			else -> {
				extension.jarTask.convention("jar")
				extension.sourcesJarTask.convention("sourcesJar")
			}
		}

		// [TDH] 纯 Java mod: 只保留发布插件 (kotlin/ksp/fletching 已砍, LogFilter 裁剪形态)
		apply(plugin = "me.modmuss50.mod-publish-plugin")

		val (version, loader) = name.split('-', limit = 2)
		project.sc.properties.tags(version, loader)

		val ctx = Context(
			project = this,
			extension = extension,
			loader = Loader.of(extension.loader.get()),
			stonecutter = project.sc
		)
		configureProject(ctx)
	}

	private fun Project.configureProject(ctx: Context) {
		version = ctx.fullVersion

		listOf("java", "idea").forEach { apply(plugin = it) }
		ctx.extension.requiredJava.set(ctx.javaVersion)

		if (ctx.loader.isFabricLike) {
			ctx.extension.dependencies {
				required("java") { fabricLikeVersionRange = ">=${ctx.javaVersion.majorVersion}" }
			}
		}

		registerGenerateManifestTask(ctx)
		configureJarTask(ctx)
		configureIdea()
		configureProcessResources(ctx)
		configureJava(ctx)
		registerBuildAndCollectTask(ctx)

		configureModPublishing(ctx)
	}

	private fun Project.configureJava(ctx: Context) {
		extensions.configure<JavaPluginExtension>("java") {
			withSourcesJar()
			withJavadocJar()
			sourceCompatibility = ctx.javaVersion
			targetCompatibility = ctx.javaVersion
			toolchain {
				languageVersion.set(JavaLanguageVersion.of(ctx.javaVersion.majorVersion))
			}
		}
		// [2026-11-03 编码钉版] 源码为 UTF-8 (中文注释): javac 走 daemon 侥幸通过,
		// javadoc.exe 由 toolchain fork, 中文 Windows 默认 GBK 读 UTF-8 报不可映射字符;
		// 根治: 编译与 javadoc 显式声明源编码, 不依赖任何平台默认 (LogFilter 同款)
		tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }
		tasks.withType<Javadoc>().configureEach {
			options.encoding = "UTF-8"
			(options as? StandardJavadocDocletOptions)?.apply {
				charSet = "UTF-8"
				docEncoding = "UTF-8"
			}
		}
	}

	private fun Project.registerGenerateManifestTask(ctx: Context) {
		val manifestOutputDir = layout.buildDirectory.dir("generated/modManifest")
		abstract class GenerateModManifestTask : DefaultTask() {
			@get:Input
			abstract val content: Property<String>

			// [TDH] pack.mcmeta 内容与落点 (GenerateModManifestTask 双输出)
			@get:Input
			abstract val packMetadata: Property<String>

			@get:OutputFile
			abstract val packMetadataFile: RegularFileProperty

			@get:OutputFile
			abstract val outputFile: RegularFileProperty

			@TaskAction
			fun generate() {
				val file = outputFile.get().asFile
				file.parentFile.mkdirs()
				file.writeText(content.get())
				// [TDH] pack.mcmeta 写盘 (与 manifest 同任务, 一次配置一次落盘)
				val packFile = packMetadataFile.get().asFile
				packFile.parentFile.mkdirs()
				packFile.writeText(packMetadata.get())
			}
		}
		val generateTask = tasks.register<GenerateModManifestTask>("generateModManifest") {
			content.set(ctx.loader.generateManifest(ctx))
			outputFile.set(layout.buildDirectory.file("generated/modManifest/${ctx.loader.modManifestPath}"))
			// [TDH] pack.mcmeta 同任务产出; provider 惰性 — packFormat 对未考证版本 fail-loud,
			// 未激活节点 (1.21.1 等) configure 期不求值, 其 build 时才触发校准点
			packMetadata.set(providers.provider { ctx.loader.generatePackMcmeta(ctx) })
			packMetadataFile.set(layout.buildDirectory.file("generated/modManifest/${ctx.loader.packMcmetaPath}"))
		}

		the<JavaPluginExtension>().sourceSets.named("main") { resources.srcDir(manifestOutputDir) }
		tasks.named<ProcessResources>("processResources") { dependsOn(generateTask) }
	}

	private fun Project.configureProcessResources(ctx: Context) {
		val javaVersionValue = "JAVA_${ctx.javaVersion.majorVersion}"
		val excluded = ctx.loader.excludedResources
		tasks.named<ProcessResources>("processResources") {
			// [TDH] 无 Kotlin/KSP: 仅依赖 stonecutterGenerate
			dependsOn(tasks.named("stonecutterGenerate"))
			filesMatching("*.mixins.json") {
				expand("java" to javaVersionValue)
			}
			exclude(excluded)
		}
	}

	private fun Project.configureJarTask(ctx: Context) {
		val generateTask = tasks.named("generateModManifest")
		tasks.withType<Jar>().configureEach {
			archiveBaseName.set(ctx.modId)
			dependsOn(generateTask)
		}

		// ==== [TDH] 分发 jar 时间戳命名 (v1.0.0 配方移植 [长期记忆: 060]) ====
		// <rootProject.name>-<basicVersion>+<mc>+<loader>-<yyyyMMddHHmmss>.jar
		// 例: terrain-diffusion-horizons-1.1.0+1.20.1+forge-20261127070000.jar
		// - 只重命名最终分发产物 (forge=reobfJar / fabric=loomx modJar / neo=jar);
		//   sources/javadoc/dev 开发 jar 保持默认命名 (中间产物改名断下游任务链)
		// - 时间戳 = 构建配置时刻, 同一 gradle 进程内六节点共用 (rootProject.ext 守卫缓存)
		// - 惰性求值硬要求: jarTask 名比对推迟到 afterEvaluate (见下方 afterEvaluate 块) —
		//   fabric 的 loomx 扩展在本插件 apply 期尚未注册, 强取会炸 (烟测#5 实证)
		val rootExtra = rootProject.extensions.extraProperties
		if (!rootExtra.has("tdhBuildTimestamp")) {
			rootExtra.set(
				"tdhBuildTimestamp",
				java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
			)
		}
		val buildTimestamp = rootExtra.get("tdhBuildTimestamp").toString()
		val jarTaskName = ctx.extension.jarTask
		val distArchiveName = rootProject.provider {
			"${rootProject.name}-${ctx.basicVersion}+${ctx.currentMcVersion}+${ctx.loader.id}-${buildTimestamp}.jar"
		}
		afterEvaluate {
			// [烟测#5 修复] 原实现把 name == jarTaskName.orNull 比对放在 apply 期注册的
			// configureEach 里: loom-back-compat 构造 LoomCompatProjectExtension 途中 apply
			// fabric-loom 并急切创建 remapJar, 钩子当场触发, orNull 强求尚未注册的 loomx 扩展
			// → UnknownDomainObjectException. afterEvaluate 时全部插件已应用、loomx 扩展已注册;
			// configureEach 对已 realize 任务立即命中, 对晚 realize 任务 (forge reobfJar) 在其
			// realize 时命中
			val distTaskName = jarTaskName.orNull
			if (distTaskName != null) {
				tasks.withType<AbstractArchiveTask>().configureEach {
					if (name == distTaskName) {
						archiveFileName.set(distArchiveName)
					}
				}
			}
		}
	}

	private fun Project.configureIdea() {
		extensions.configure<IdeaModel>("idea") {
			module {
				isDownloadJavadoc = true
				isDownloadSources = true
			}
		}
	}

	private fun Project.registerBuildAndCollectTask(ctx: Context) {
		tasks.register<Copy>("buildAndCollect") {
			from(
				tasks.named(ctx.extension.jarTask.get()),
				tasks.named(ctx.extension.sourcesJarTask.get()),
				tasks.named("javadocJar")
			)
			into(rootProject.layout.buildDirectory.file("libs/${ctx.basicVersion}"))
			dependsOn("build")
			group = "build"
		}
	}
}
