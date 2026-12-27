package io.github.blackrelaxoo.foyarr.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** One library as its POM describes it. */
internal data class PomInfo(
    val coordinates: String,
    val name: String?,
    val url: String?,
    val licences: List<Pair<String, String?>>,
    val parent: String?,
)

/** Reads name, web address, licences and parent of a Maven POM. */
internal object Poms {
    fun read(coordinates: String, file: File): PomInfo {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            // POMs come from Maven repositories: no external entities.
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val root = factory.newDocumentBuilder().parse(file).documentElement
        fun Element.child(name: String): Element? =
            (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>().firstOrNull { it.tagName == name }
        fun Element.text(name: String): String? = child(name)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
        val licences = root.child("licenses")?.let { list ->
            (0 until list.childNodes.length).map { list.childNodes.item(it) }.filterIsInstance<Element>()
                .filter { it.tagName == "license" }
                .mapNotNull { licence -> licence.text("name")?.let { it to licence.text("url") } }
        }.orEmpty()
        val parent = root.child("parent")?.let { p ->
            listOfNotNull(p.text("groupId"), p.text("artifactId"), p.text("version")).takeIf { it.size == 3 }?.joinToString(":")
        }
        return PomInfo(coordinates, root.text("name"), root.text("url"), licences, parent)
    }

    /** SPDX id for the licences the app ships texts for; null for any other. */
    fun spdx(name: String, url: String?): String? {
        val text = "$name ${url.orEmpty()}".lowercase()
        return when {
            // Before the others: OpenJDK's library code, for every program whatever its licence.
            "classpath exception" in text && "2" in text -> "GPL-2.0-with-classpath-exception"
            "apache" in text && "2" in text -> "Apache-2.0"
            text.startsWith("mit") || "opensource.org/licenses/mit" in text || " mit " in " $text " -> "MIT"
            ("bsd" in text && "3" in text) || "bsd-3" in text || "new bsd" in text -> "BSD-3-Clause"
            "bsd" in text && "2" in text -> "BSD-2-Clause"
            ("lesser" in text || "lgpl" in text) && "3" in text -> "LGPL-3.0"
            ("eclipse public" in text || "epl" in text) && "2" in text -> "EPL-2.0"
            ("eclipse public" in text || "epl" in text) && "1" in text -> "EPL-1.0"
            "mozilla" in text && "2" in text -> "MPL-2.0"
            "ofl" in text || "open font" in text -> "OFL-1.1"
            else -> null
        }
    }
}

/**
 * Writes `licences.json` into the APK's assets: every library in the app's runtime classpath and the
 * Java library for older Androids (desugaring), which goes into the APK without being on that path,
 * grouped by Maven group, with the licences their POMs name (looking at parent POMs where a POM
 * names none). Fails when a library declares no licence at all, so a new dependency is noticed.
 */
@CacheableTask
abstract class LicencesTask : DefaultTask() {
    /** "group:name:version|path" of each POM, libraries and their parents. */
    @get:Input abstract val poms: ListProperty<String>

    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) abstract val pomFiles: ConfigurableFileCollection

    /** The libraries in the APK, "group:name:version". */
    @get:Input abstract val libraries: ListProperty<String>

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun write() {
        val infos = poms.get().associate { line ->
            val (coordinates, path) = line.split('|', limit = 2)
            coordinates to Poms.read(coordinates, File(path))
        }
        fun licencesOf(coordinates: String, depth: Int = 0): List<Pair<String, String?>> {
            Licences.KNOWN[coordinates.substringBeforeLast(':')]?.let { return listOf(it) }
            val info = infos[coordinates] ?: return emptyList()
            if (info.licences.isNotEmpty() || depth > 3) return info.licences
            return info.parent?.let { licencesOf(it, depth + 1) }.orEmpty()
        }
        val missing = mutableListOf<String>()
        val entries = libraries.get().sorted().map { coordinates ->
            val info = infos[coordinates]
            val licences = licencesOf(coordinates)
            if (licences.isEmpty()) missing += coordinates
            Triple(coordinates, info, licences)
        }
        if (missing.isNotEmpty()) {
            throw GradleException("These libraries name no licence in their POM; add them to Licences.KNOWN or remove them: ${missing.joinToString()}")
        }
        val groups = entries.groupBy { it.first.substringBefore(':') }.toSortedMap()
        val json = buildString {
            append("[\n")
            groups.entries.forEachIndexed { index, (group, members) ->
                val licences = members.flatMap { it.third }.distinctBy { Poms.spdx(it.first, it.second) ?: it.first }
                append("  {\"group\": ").append(quote(group)).append(", \"libraries\": [")
                append(members.joinToString(", ") { (coordinates, info, _) ->
                    val (_, name, version) = coordinates.split(':')
                    "{\"name\": ${quote(info?.name ?: name)}, \"artifact\": ${quote(name)}, \"version\": ${quote(version)}" +
                        (info?.url?.let { ", \"url\": ${quote(it)}" } ?: "") + "}"
                })
                append("], \"licences\": [")
                append(licences.joinToString(", ") { (name, url) ->
                    "{\"name\": ${quote(name)}" + (Poms.spdx(name, url)?.let { ", \"spdx\": ${quote(it)}" } ?: "") +
                        (url?.let { ", \"url\": ${quote(it)}" } ?: "") + "}"
                })
                append("]}")
                append(if (index < groups.size - 1) ",\n" else "\n")
            }
            append("]\n")
        }
        val dir = outputDir.get().asFile
        dir.deleteRecursively()
        dir.mkdirs()
        File(dir, "licences.json").writeText(json)
    }

    private fun quote(value: String): String = buildString {
        append('"')
        value.forEach { c ->
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r', '\t' -> append(' ')
                else -> append(c)
            }
        }
        append('"')
    }
}

/** Registers the licences task for one variant's runtime classpath. */
internal object Licences {
    /** Libraries whose POM names no licence, checked by hand at their project (group:name). */
    val KNOWN: Map<String, Pair<String, String?>> = mapOf(
        // Parts of Guava, published without a licence block; Guava is Apache 2.0.
        "com.google.guava:failureaccess" to ("Apache License, Version 2.0" to "https://www.apache.org/licenses/LICENSE-2.0.txt"),
        "com.google.guava:listenablefuture" to ("Apache License, Version 2.0" to "https://www.apache.org/licenses/LICENSE-2.0.txt"),
    )

    /** Modules (group:name) and parent POMs to follow, two levels deep. */
    private fun moduleIds(root: ResolvedComponentResult): List<String> {
        val seen = LinkedHashSet<String>()
        val queue = ArrayDeque(listOf(root))
        val visited = HashSet<Any>()
        while (queue.isNotEmpty()) {
            val component = queue.removeFirst()
            if (!visited.add(component.id)) continue
            (component.id as? ModuleComponentIdentifier)?.let { seen += "${it.group}:${it.module}:${it.version}" }
            component.dependencies.filterIsInstance<org.gradle.api.artifacts.result.ResolvedDependencyResult>().forEach { queue += it.selected }
        }
        return seen.toList()
    }

    fun register(project: Project, variant: String, runtime: Configuration): org.gradle.api.tasks.TaskProvider<LicencesTask> {
        // Only the library itself: what it depends on is a list of rules for the build.
        val desugaring = project.configurations.getByName("coreLibraryDesugaring").dependencies.map { "${it.group}:${it.name}:${it.version}" }
        val modules = runtime.incoming.resolutionResult.rootComponent.map { moduleIds(it) + desugaring }
        val first = project.configurations.create("${variant}LicencePoms") {
            isCanBeConsumed = false
            isTransitive = false
            withDependencies { modules.get().forEach { add(project.dependencies.create("$it@pom")) } }
        }
        fun parents(of: Configuration, name: String) = project.configurations.create(name) {
            isCanBeConsumed = false
            isTransitive = false
            withDependencies {
                of.incoming.artifacts.artifacts.mapNotNull { artifact ->
                    val id = artifact.id.componentIdentifier as? ModuleComponentIdentifier ?: return@mapNotNull null
                    Poms.read("${id.group}:${id.module}:${id.version}", artifact.file).parent
                }.distinct().forEach { add(project.dependencies.create("$it@pom")) }
            }
        }
        val second = parents(first, "${variant}LicenceParentPoms")
        val third = parents(second, "${variant}LicenceGrandparentPoms")
        val all = listOf(first, second, third)
        return project.tasks.register("${variant}Licences", LicencesTask::class.java) {
            libraries.set(modules)
            all.forEach { configuration ->
                pomFiles.from(configuration)
                poms.addAll(
                    configuration.incoming.artifacts.resolvedArtifacts.map { set ->
                        set.mapNotNull { artifact ->
                            val id = artifact.id.componentIdentifier as? ModuleComponentIdentifier ?: return@mapNotNull null
                            "${id.group}:${id.module}:${id.version}|${artifact.file.absolutePath}"
                        }
                    },
                )
            }
            outputDir.set(project.layout.buildDirectory.dir("generated/licences/$variant"))
        }
    }
}
