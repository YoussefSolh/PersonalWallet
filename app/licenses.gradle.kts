import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.gradle.maven.MavenModule
import org.gradle.maven.MavenPomArtifact
import org.w3c.dom.Element
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/*
 * Lists the open-source software in the app for Settings > About, as the raw resource
 * open_source.json. The list is made anew whenever the libraries of the release build change, from
 *
 *  - the licences that the build file (POM) of each library names,
 *  - the licence texts and notices that lie inside the libraries,
 *  - the lists that Google's Play services libraries carry of what is in them,
 *  - app/licenses/licenses.json, for what no build file says.
 *
 * When a library brings something the folder app/licenses does not know, the build stops and says
 * what is missing. There are three cases:
 *
 *  - A licence without an entry: add it under "licenses", with a part of its web address and the
 *    file with its text.
 *  - A licence that names its authors, such as MIT or BSD, in a library without a licence file:
 *    add the text from the library's website under "textsOfLibraries".
 *  - "oneOf": a library no longer contains any of the things it could contain. Find out what it
 *    contains now and describe that under "inside". The "sign" is something that is only in the
 *    library when the described software is: the path of a class, or words in its native code.
 *
 * What lies in this project itself and was made by others, such as the icons, stands under "copied",
 * with "onlyWith" if a switch in gradle.properties decides whether it is in the app.
 */

/** What the build file of a library says. */
class Pom(file: File) {
    private val project: Element = DocumentBuilderFactory.newInstance()
        .apply { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        .newDocumentBuilder().parse(file).documentElement

    val name: String? = project.text("name")?.takeIf { "\${" !in it && ":" !in it }

    /** Name and address of each licence, as they stand there. */
    val licenses: List<String> = project.all("licenses").flatMap { it.all("license") }
        .map { listOfNotNull(it.text("name"), it.text("url")).joinToString(" ") }

    val parent: String? = project.all("parent").firstOrNull()
        ?.let { "${it.text("groupId")}:${it.text("artifactId")}:${it.text("version")}" }

    private fun Element.all(tag: String): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }.filter { it.tagName == tag }

    private fun Element.text(tag: String): String? =
        all(tag).firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }
}

/** The licences, notices and signs inside a library, and inside the jar files in it. */
class LibraryFile(file: File, private val wantedSigns: Collection<String>) {
    val licenses = mutableListOf<String>()
    val notices = mutableListOf<String>()
    val signs = mutableSetOf<String>()

    /** From the lists in Google's libraries: name and licence text of each part. */
    val parts = mutableListOf<Pair<String, String>>()

    init {
        val lists = mutableMapOf<String, ByteArray>()
        file.inputStream().use { read(it, lists) }
        val index = lists["third_party_licenses.json"]
        val texts = lists["third_party_licenses.txt"]
        if (index != null && texts != null) {
            @Suppress("UNCHECKED_CAST")
            val places = JsonSlurper().parse(index) as Map<String, Map<String, Int>>
            places.forEach { (name, place) ->
                parts += name to String(texts, place.getValue("start"), place.getValue("length"))
            }
        }
    }

    private fun read(input: InputStream, lists: MutableMap<String, ByteArray>) {
        val zip = ZipInputStream(input.buffered())
        generateSequence { zip.nextEntry }.filterNot { it.isDirectory }.forEach { entry ->
            val name = entry.name.substringAfterLast('/')
            signs += wantedSigns.filter { it in entry.name }
            when {
                name.endsWith(".jar") -> read(zip.readBytes().inputStream(), lists)
                name.endsWith(".so") -> {
                    val code = String(zip.readBytes(), Charsets.ISO_8859_1)
                    signs += wantedSigns.filter { it in code }
                }
                name.startsWith("third_party_licenses.") -> lists[name] = zip.readBytes()
                LICENSE.matches(name) -> licenses += String(zip.readBytes())
                NOTICE.matches(name) -> notices += String(zip.readBytes())
            }
        }
    }

    private companion object {
        val LICENSE = Regex("(LICEN[CS]E|COPYING)(\\.txt|\\.md)?", RegexOption.IGNORE_CASE)
        val NOTICE = Regex("NOTICE(\\.txt|\\.md)?", RegexOption.IGNORE_CASE)
    }
}

/** Keeps every text once, however many libraries bring it. A text is referred to by its place in [all]. */
class Texts {
    val all = mutableListOf<String>()
    private val places = mutableMapOf<String, Int>()

    fun add(text: String): Int = places.getOrPut(key(text)) {
        all += tidy(text)
        all.lastIndex
    }

    /**
     * Copies of the same licence differ in spaces, and in whether instructions for its use follow.
     * Those are left out here only where nothing else comes after them.
     */
    private fun key(text: String): String {
        val plain = text.filterNot { it.isWhitespace() }.replace("https://", "http://")
        val terms = plain.substringBefore("APPENDIX:HowtoapplytheApacheLicensetoyourwork.")
        val instructions = plain.removePrefix(terms)
        return if (instructions.indexOf(INSTRUCTIONS_END) == instructions.length - INSTRUCTIONS_END.length) terms else plain
    }

    /** The texts are broken into lines for a page of eighty characters. On a phone the lines have to be free. */
    private fun tidy(text: String): String {
        val result = StringBuilder()
        var previous = ""
        text.lines().map { it.trim().removePrefix("//").trim() }.forEach { line ->
            if (line.isNotEmpty() || previous.isNotEmpty()) result.append(if (goesOn(previous, line)) " " else "\n").append(line)
            previous = line
        }
        return result.toString().trim()
    }

    /** Whether [line] only begins a new line because the one before it was full. */
    private fun goesOn(previous: String, line: String): Boolean = when {
        line.isEmpty() || previous.length < FULL_LINE || previous.startsWith("Copyright") -> false
        BULLET.matches(line) -> false
        // "7." can also be the end of a sentence about section 7
        NUMBER.matches(line) -> previous.last() !in ".:;"
        else -> true
    }

    private companion object {
        const val INSTRUCTIONS_END = "limitationsundertheLicense."
        const val FULL_LINE = 45
        val BULLET = Regex("[*•-] .*")
        val NUMBER = Regex("\\(?[0-9a-z]{1,2}[.)] .*")
    }
}

@CacheableTask
abstract class ListOpenSource : DefaultTask() {

    /** The libraries as group:name:version, in the same order as [files]. */
    @get:Input
    abstract val libraries: ListProperty<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val files: ListProperty<RegularFile>

    /** The build files of the libraries and of their parents. They belong to a version for good, so [libraries] covers them. */
    @get:Internal
    abstract val buildFiles: MapProperty<String, File>

    /** The folder app/licenses. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val known: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val licenseOfTheApp: RegularFileProperty

    /** What gradle.properties has turned on. Something copied can be in the app only with one of these. */
    @get:Input
    abstract val features: ListProperty<String>

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    private class License(val name: String, val addresses: List<String>, val text: String?)
    private class Inside(val library: String, val sign: String, val name: String, val license: String, val text: String?, val notice: String?, val oneOf: String?)

    @TaskAction
    fun list() {
        @Suppress("UNCHECKED_CAST")
        val config = JsonSlurper().parse(known.file("licenses.json").get().asFile) as Map<String, Any>
        val licenses = (config.getValue("licenses") as Map<*, *>).map { (name, entry) ->
            entry as Map<*, *>
            License(name as String, (entry["addresses"] as List<*>).map { it as String }, (entry["text"] as String?)?.let(::knownText))
        }
        val names = config.getValue("names") as Map<*, *>
        val textsOfLibraries = config.getValue("textsOfLibraries") as Map<*, *>
        val inside = (config.getValue("inside") as List<*>).map { entry ->
            fun value(key: String) = (entry as Map<*, *>)[key] as String?
            Inside(
                library = value("library")!!, sign = value("sign")!!, name = value("name")!!, license = value("license")!!,
                text = value("text")?.let(::knownText), notice = value("notice"), oneOf = value("oneOf")
            )
        }

        val texts = Texts()
        fun part(title: String, text: String) = mapOf("title" to title, "text" to texts.add(text))
        // First what the README adds to it, because nobody would find that below the long licence
        val appLicense = texts.add(knownText("Additional-permission.txt") + "\n" + licenseOfTheApp.get().asFile.readText())
        val entries = mutableListOf<Map<String, Any?>>()

        libraries.get().zip(files.get()).forEach { (library, file) ->
            val (group, module, version) = library.split(':')
            val poms = generateSequence(library) { buildFiles.get()[it]?.let(::Pom)?.parent }.mapNotNull { buildFiles.get()[it] }.map(::Pom)
            val content = LibraryFile(file.asFile, inside.filter { library.startsWith(it.library) }.map { it.sign })
            val ownText = textsOfLibraries.entries.firstOrNull { library.startsWith(it.key as String) }?.let { knownText(it.value as String) }
                ?: content.licenses.firstOrNull()

            val declared = poms.map { it.licenses }.firstOrNull { it.isNotEmpty() }.orEmpty()
            if (declared.isEmpty()) throw GradleException("The build file of $library names no licence. See app/licenses.gradle.kts.")
            val found = declared.map { text ->
                licenses.firstOrNull { license -> license.addresses.any { it in text.lowercase() } }
                    ?: throw GradleException("$library has the licence \"$text\", which app/licenses does not know. See app/licenses.gradle.kts.")
            }
            val licenseParts = found.map { license ->
                val text = license.text ?: ownText
                    ?: throw GradleException("$library is under the ${license.name}, which names its authors, but the library brings no text. See app/licenses.gradle.kts.")
                part(license.name, text)
            }
            val name = names["$group:$module"] as String? ?: poms.firstOrNull()?.name?.removeSuffix(".") ?: module
            entries += mapOf(
                "name" to name,
                "version" to version,
                "source" to "$group:$module",
                "licenses" to found.map { it.name },
                "parts" to (licenseParts + content.notices.map { part("NOTICE", it) } + thirdParties(content, texts)).distinct()
            )

            val here = inside.filter { library.startsWith(it.library) }
            here.filter { it.sign in content.signs }.forEach { item ->
                val text = item.text ?: licenses.first { it.name == item.license }.text!!
                entries += mapOf(
                    "name" to item.name,
                    "source" to name,
                    "licenses" to listOf(item.license),
                    "parts" to listOfNotNull(item.notice?.let { part("NOTICE", it) }, part(item.license, text))
                )
            }
            here.filter { it.oneOf != null }.groupBy { it.oneOf }.forEach { (what, choices) ->
                if (choices.none { it.sign in content.signs }) {
                    throw GradleException("$library no longer contains ${choices.joinToString(" or ") { it.name }}. Describe $what in app/licenses/licenses.json. See app/licenses.gradle.kts.")
                }
            }
        }

        (config.getValue("copied") as List<*>).filter { (it as Map<*, *>)["onlyWith"] in listOf(null) + features.get() }.forEach { item ->
            fun value(key: String) = (item as Map<*, *>)[key] as String
            entries += mapOf(
                "name" to value("name"),
                "source" to value("source"),
                "licenses" to listOf(value("license")),
                "parts" to listOf(part("NOTICE", value("notice")), part(value("license"), licenses.first { it.name == value("license") }.text!!))
            )
        }

        val list = mapOf(
            "appLicense" to appLicense,
            "software" to entries.sortedWith(compareBy({ (it["name"] as String).lowercase() }, { it["source"] as String })),
            "texts" to texts.all
        )
        val raw = output.dir("raw").get().asFile.apply { mkdirs() }
        raw.resolve("open_source.json").writeText(JsonOutput.toJson(list))
    }

    private fun knownText(name: String): String = known.file(name).get().asFile.readText()

    /** The parts of one of Google's libraries, those with the same text together. */
    private fun thirdParties(content: LibraryFile, texts: Texts): List<Map<String, Any>> = content.parts
        .groupBy({ (_, text) -> texts.add(text) }, { (name, _) -> name })
        .map { (text, names) -> mapOf("title" to names.sortedBy { it.lowercase() }.joinToString(", "), "text" to text) }
}

/** The build files of [libraries] and of their parents, by group:name:version. */
fun buildFilesOf(libraries: List<String>): Map<String, File> {
    fun query(library: String): File? {
        val (group, name, version) = library.split(':')
        return dependencies.createArtifactResolutionQuery()
            .forModule(group, name, version)
            .withArtifacts(MavenModule::class, MavenPomArtifact::class)
            .execute().resolvedComponents
            .flatMap { it.getArtifacts(MavenPomArtifact::class) }
            .filterIsInstance<ResolvedArtifactResult>().firstOrNull()?.file
    }

    val found = mutableMapOf<String, File>()
    var open = libraries
    while (open.isNotEmpty()) {
        open.forEach { library -> query(library)?.let { found[library] = it } }
        open = open.mapNotNull { library -> found[library]?.let { Pom(it).parent } }.filterNot { it in found }.distinct()
    }
    return found
}

// What the app shows is about the release build, whichever build shows it
val released = provider { configurations.getByName("releaseRuntimeClasspath") }
    .flatMap { it.incoming.artifacts.resolvedArtifacts }
    .map { artifacts ->
        artifacts.mapNotNull { artifact -> (artifact.id.componentIdentifier as? ModuleComponentIdentifier)?.let { it to artifact.file } }
            .associate { (id, file) -> "${id.group}:${id.module}:${id.version}" to file }.toSortedMap()
    }

listOf("Debug", "Release").forEach { variant ->
    tasks.register<ListOpenSource>("listOpenSource$variant") {
        libraries = released.map { it.keys.toList() }
        files = released.map { libraries -> libraries.values.map { file -> layout.projectDirectory.file(file.path) } }
        buildFiles = released.map { buildFilesOf(it.keys.toList()) }
        known = layout.projectDirectory.dir("licenses")
        features = listOf("readsPrintedReceipts").filter { name -> listOf("readsReceipts", name).all { providers.gradleProperty("app.$it").orNull.toBoolean() } }
        licenseOfTheApp = rootProject.layout.projectDirectory.file("LICENSE")
    }
}
