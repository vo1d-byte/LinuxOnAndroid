package com.devwithzachary.completelinuxinstaller.ui.screens.editor

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Where the syntax parsers come from: one release whose files are replaced on each update. */
object ParserSource {
    const val REPOSITORY = "lzhiyong/tree-sitter-parser"
    const val TAG = "android-tree-sitter"
    const val BASE = "https://github.com/$REPOSITORY/releases/download/$TAG/"
    const val API = "https://api.github.com/repos/$REPOSITORY/releases/tags/$TAG"
    const val LANGUAGES_ASSET = "tree-sitter-languages-aarch64.zip"
    const val QUERIES_ASSET = "tree-sitter-queries.zip"
    const val CONFIGS_ASSET = "tree-sitter-configs.zip"
    const val SNIPPETS_ASSET = "tree-sitter-snippets.zip"
}

/**
 * The tree-sitter grammars (one `tree_sitter_<language>.so` each, arm64), their highlight
 * queries and the table of file types, downloaded from [ParserSource] when the user
 * agrees and kept in the app's files. Nothing of it is in the APK.
 *
 * Every download goes to a new folder; the old one is deleted when the new one is complete
 * (so a library that is already loaded is never replaced, and a failed update changes
 * nothing). A library is taken out of the archive the first time a file of its language is
 * opened.
 */
class ParserStore private constructor(context: Context) {

    class Info(val installedAt: Long, val languages: Int, val bytes: Long)

    enum class UpdateState { UP_TO_DATE, AVAILABLE, UNKNOWN }

    private class AssetMeta(val size: Long, val updatedAt: String, val digest: String?)

    private class FileTypes(val exact: Map<String, String>, val suffixes: List<Pair<String, String>>)

    private val appContext = context.applicationContext
    private val root = File(appContext.filesDir, "treesitter")
    private val prefs = appContext.getSharedPreferences("editor_parsers", Context.MODE_PRIVATE)
    private val lock = Any()

    private var queryCache = HashMap<String, String?>()
    private val snippetCache = HashMap<String, List<SnippetEntry>>()
    private var queryCacheStamp: String? = null
    private var fileTypes: FileTypes? = null
    private var fileTypesStamp: String? = null

    /** The grammars are built for arm64 only (as is the binding that loads them). */
    val isSupportedDevice: Boolean = Build.SUPPORTED_ABIS.contains("arm64-v8a")

    private val currentDir: File?
        get() {
            val name = prefs.getString(KEY_CURRENT, null) ?: return null
            val dir = File(root, name)
            return if (File(dir, LANGUAGES_ZIP).isFile && File(dir, QUERIES_ZIP).isFile) dir else null
        }

    val isInstalled: Boolean get() = currentDir != null

    /** Set when the user answered "not now": the first-open question is not asked again. */
    var promptDismissed: Boolean
        get() = prefs.getBoolean(KEY_DISMISSED, false)
        set(value) = prefs.edit().putBoolean(KEY_DISMISSED, value).apply()

    var lastUpdateCheck: Long
        get() = prefs.getLong(KEY_LAST_CHECK, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_CHECK, value).apply()

    fun info(): Info? {
        val dir = currentDir ?: return null
        val count = try {
            ZipFile(File(dir, LANGUAGES_ZIP)).use { it.size() }
        } catch (e: Exception) {
            0
        }
        val bytes = listOf(LANGUAGES_ZIP, QUERIES_ZIP, CONFIGS_ZIP, SNIPPETS_ZIP).sumOf { File(dir, it).length() }
        return Info(prefs.getLong(KEY_INSTALLED_AT, 0L), count, bytes)
    }

    // region snippets

    val hasSnippets: Boolean get() = currentDir?.let { File(it, SNIPPETS_ZIP).isFile } == true

    /** An install made before the snippets were part of it: fetches them alone (a small file). */
    suspend fun ensureSnippets(): Boolean = withContext(Dispatchers.IO) {
        val dir = currentDir ?: return@withContext false
        val file = File(dir, SNIPPETS_ZIP)
        if (file.isFile) return@withContext true
        try {
            val meta = fetchMeta()
            val part = File(dir, "$SNIPPETS_ZIP.part")
            download(ParserSource.BASE + ParserSource.SNIPPETS_ASSET, part, meta?.get(ParserSource.SNIPPETS_ASSET)?.digest) { }
            if (!part.renameTo(file)) {
                part.delete()
                return@withContext false
            }
            synchronized(lock) { snippetCache.clear() }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** The snippets of friendly-snippets for the language of [fileName]; empty when there are none. */
    fun snippetsFor(fileName: String): List<SnippetEntry> {
        val ids = SnippetLanguages.idsFor(fileName)
        if (ids.isEmpty()) return emptyList()
        val archive = currentDir?.let { File(it, SNIPPETS_ZIP) }?.takeIf { it.isFile } ?: return emptyList()
        val key = ids.joinToString(",")
        synchronized(lock) { snippetCache[key]?.let { return it } }
        val read = try {
            readSnippets(archive, ids)
        } catch (e: Exception) {
            emptyList()
        }
        synchronized(lock) { snippetCache[key] = read }
        return read
    }

    private fun readSnippets(archive: File, ids: List<String>): List<SnippetEntry> = ZipFile(archive).use { zip ->
        val manifest = zip.getEntry("package.json") ?: return@use emptyList()
        val files = JSONObject(zip.getInputStream(manifest).bufferedReader().use { it.readText() })
            .getJSONObject("contributes").getJSONArray("snippets")
        val seen = HashSet<String>()
        val out = ArrayList<SnippetEntry>()
        for (i in 0 until files.length()) {
            val item = files.getJSONObject(i)
            val languages = when (val value = item.opt("language")) {
                is JSONArray -> (0 until value.length()).map { value.optString(it) }
                is String -> listOf(value)
                else -> emptyList()
            }
            if (languages.none { it in ids }) continue
            val entry = zip.getEntry(item.optString("path").removePrefix("./")) ?: continue
            try {
                val json = JSONObject(zip.getInputStream(entry).bufferedReader().use { it.readText() })
                for (name in json.keys()) {
                    val snippet = json.optJSONObject(name) ?: continue
                    val body = joinLines(snippet.opt("body")) ?: continue
                    val description = snippet.optString("description", name)
                    for (prefix in prefixesOf(snippet.opt("prefix"))) {
                        if (seen.add(prefix + "\u0000" + body)) out.add(SnippetEntry(prefix, body, description))
                    }
                }
            } catch (e: Exception) {
                // a file that does not parse: the others are still good
            }
        }
        out
    }

    private fun prefixesOf(value: Any?): List<String> = when (value) {
        is JSONArray -> (0 until value.length()).map { value.optString(it) }
        is String -> listOf(value)
        else -> emptyList()
    }.filter { it.isNotEmpty() }

    private fun joinLines(value: Any?): String? = when (value) {
        is JSONArray -> (0 until value.length()).joinToString("\n") { value.optString(it) }
        is String -> value
        else -> null
    }

    // endregion

    // region download

    /**
     * Downloads the three archives into a new folder and makes it the current one. Each file is
     * checked against the SHA-256 that GitHub lists for the release asset, when it lists one.
     */
    suspend fun install(onProgress: (done: Long, total: Long) -> Unit): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            check(isSupportedDevice) { "This device is not arm64." }
            val meta = fetchMeta()
            val stamp = System.currentTimeMillis().toString()
            val target = File(root, stamp)
            if (!target.mkdirs()) throw IOException("Cannot create the folder for the parsers.")
            try {
                val assets = listOf(
                    ParserSource.LANGUAGES_ASSET to LANGUAGES_ZIP,
                    ParserSource.QUERIES_ASSET to QUERIES_ZIP,
                    ParserSource.CONFIGS_ASSET to CONFIGS_ZIP
                )
                val total = assets.sumOf { meta?.get(it.first)?.size ?: 0L }
                var done = 0L
                for ((asset, local) in assets) {
                    download(ParserSource.BASE + asset, File(target, local), meta?.get(asset)?.digest) { n ->
                        done += n
                        onProgress(done, total)
                    }
                }
                ZipFile(File(target, LANGUAGES_ZIP)).use {
                    if (it.getEntry("tree_sitter_rust.so") == null) throw IOException("The parsers archive looks wrong.")
                }
                // the snippets are a small extra: an install does not fail without them
                runCatching {
                    download(ParserSource.BASE + ParserSource.SNIPPETS_ASSET, File(target, SNIPPETS_ZIP), meta?.get(ParserSource.SNIPPETS_ASSET)?.digest) { }
                }.onFailure { File(target, SNIPPETS_ZIP).delete() }
                prefs.edit()
                    .putString(KEY_CURRENT, stamp)
                    .putLong(KEY_INSTALLED_AT, System.currentTimeMillis())
                    .putString(KEY_UPDATED_AT, meta?.get(ParserSource.LANGUAGES_ASSET)?.updatedAt)
                    .apply()
                synchronized(lock) {
                    queryCache.clear()
                    snippetCache.clear()
                    fileTypes = null
                }
                root.listFiles()?.filter { it.name != stamp }?.forEach { it.deleteRecursively() }
                Unit
            } catch (e: Throwable) {
                target.deleteRecursively()
                throw e
            }
        }
    }

    /** Asks GitHub whether the parsers were replaced since they were downloaded. */
    suspend fun checkForUpdate(): UpdateState = withContext(Dispatchers.IO) {
        lastUpdateCheck = System.currentTimeMillis()
        val remote = fetchMeta()?.get(ParserSource.LANGUAGES_ASSET)?.updatedAt ?: return@withContext UpdateState.UNKNOWN
        val local = prefs.getString(KEY_UPDATED_AT, null) ?: return@withContext UpdateState.UNKNOWN
        if (remote == local) UpdateState.UP_TO_DATE else UpdateState.AVAILABLE
    }

    fun remove() {
        synchronized(lock) {
            queryCache.clear()
            fileTypes = null
        }
        prefs.edit().remove(KEY_CURRENT).remove(KEY_INSTALLED_AT).remove(KEY_UPDATED_AT).apply()
        root.deleteRecursively()
    }

    private fun fetchMeta(): Map<String, AssetMeta>? {
        return try {
            val connection = URL(ParserSource.API).openConnection() as HttpURLConnection
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", USER_AGENT)
            try {
                if (connection.responseCode != 200) return null
                val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                val assets = json.getJSONArray("assets")
                buildMap {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        put(
                            asset.getString("name"),
                            AssetMeta(
                                asset.optLong("size"),
                                asset.optString("updated_at"),
                                asset.optString("digest").ifEmpty { null }
                            )
                        )
                    }
                }
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun download(url: String, dest: File, expectedDigest: String?, onBytes: (Int) -> Unit) {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", USER_AGENT)
        try {
            if (connection.responseCode != 200) {
                throw IOException("HTTP ${connection.responseCode} for ${url.substringAfterLast('/')}")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            val part = File(dest.parentFile, dest.name + ".part")
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        onBytes(n)
                    }
                }
            }
            if (expectedDigest != null) {
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (!expectedDigest.removePrefix("sha256:").equals(actual, ignoreCase = true)) {
                    part.delete()
                    throw IOException("Checksum mismatch for ${dest.name}: the file changed while downloading, try again.")
                }
            }
            if (!part.renameTo(dest)) throw IOException("Cannot save ${dest.name}.")
        } finally {
            connection.disconnect()
        }
    }

    // endregion

    // region using the parsers

    /** The tree-sitter language of a file name (from the table of file types), or null. */
    fun languageForFile(fileName: String): String? {
        val dir = currentDir ?: return null
        val types: FileTypes? = synchronized(lock) {
            if (fileTypesStamp != dir.name || fileTypes == null) {
                fileTypes = loadFileTypes(dir)
                fileTypesStamp = dir.name
            }
            fileTypes
        }
        if (types == null) return null
        val exactMatch = types.exact[fileName]
        if (exactMatch != null) return exactMatch
        val lower = fileName.lowercase()
        return types.suffixes.firstOrNull { lower.endsWith(it.first) }?.second
    }

    /** The grammar library of [language], taken out of the archive on first use; null if there is none. */
    fun libraryFor(language: String): File? {
        if (!NAME.matches(language)) return null
        val dir = currentDir ?: return null
        return synchronized(lock) { extractLibrary(dir, language) }
    }

    private fun extractLibrary(dir: File, language: String): File? {
        val out = File(dir, "libs/tree_sitter_$language.so")
        if (out.isFile) return out
        return try {
            ZipFile(File(dir, LANGUAGES_ZIP)).use { zip ->
                val entry = zip.getEntry("tree_sitter_$language.so")
                if (entry == null || entry.size <= 0 || entry.size > MAX_LIBRARY_BYTES) {
                    null
                } else {
                    out.parentFile?.mkdirs()
                    val part = File(out.parentFile, out.name + ".part")
                    zip.getInputStream(entry).use { input -> part.outputStream().use { input.copyTo(it) } }
                    if (part.renameTo(out)) {
                        out.setReadOnly()
                        out
                    } else {
                        null
                    }
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    /** The highlights query of [language], with the queries it inherits (`; inherits: ecma,jsx`) in front. */
    fun queryFor(language: String): String? {
        val dir = currentDir ?: return null
        return synchronized(lock) {
            if (queryCacheStamp != dir.name) {
                queryCache.clear()
                queryCacheStamp = dir.name
            }
            if (queryCache.containsKey(language)) {
                queryCache[language]
            } else {
                val result = try {
                    ZipFile(File(dir, QUERIES_ZIP)).use { resolveQuery(it, language, HashSet()) }
                } catch (e: Exception) {
                    null
                }
                queryCache[language] = result
                result
            }
        }
    }

    private fun resolveQuery(zip: ZipFile, language: String, seen: MutableSet<String>): String? {
        if (!NAME.matches(language) || !seen.add(language)) return null
        val entry = zip.getEntry("$language/highlights.scm") ?: return null
        val text = zip.getInputStream(entry).bufferedReader().use { it.readText() }
        val head = text.lineSequence().take(5).joinToString("\n")
        val parents = INHERITS.find(head)?.groupValues?.get(1)
            ?.split(',')
            ?.map { it.trim().trim('(', ')', '?') }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        val inherited = parents.mapNotNull { resolveQuery(zip, it, seen) }.joinToString("\n")
        return if (inherited.isEmpty()) text else inherited + "\n" + text
    }

    private fun loadFileTypes(dir: File): FileTypes? {
        val archive = File(dir, CONFIGS_ZIP)
        if (!archive.isFile) return null
        return try {
            ZipFile(archive).use { zip ->
                val entry = zip.getEntry("config/filetypes.json") ?: return null
                val json = JSONObject(zip.getInputStream(entry).bufferedReader().use { it.readText() })
                val exact = HashMap<String, String>()
                val suffixes = ArrayList<Pair<String, String>>()
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val language = key.removePrefix("tree_sitter_")
                    val names = json.getJSONArray(key)
                    for (i in 0 until names.length()) {
                        val name = names.getString(i)
                        if (name.startsWith(".")) suffixes.add(name.lowercase() to language) else exact[name] = language
                    }
                }
                // the longest suffix first (".component.html" before ".html"); on a tie the usual language
                suffixes.sortWith(
                    compareByDescending<Pair<String, String>> { it.first.length }
                        .thenBy { PREFERRED.indexOf(it.second).let { index -> if (index < 0) PREFERRED.size else index } }
                )
                FileTypes(exact, suffixes)
            }
        } catch (e: Exception) {
            null
        }
    }

    // endregion

    companion object {
        private const val LANGUAGES_ZIP = "languages.zip"
        private const val QUERIES_ZIP = "queries.zip"
        private const val CONFIGS_ZIP = "configs.zip"
        private const val SNIPPETS_ZIP = "snippets.zip"
        private const val KEY_CURRENT = "current"
        private const val KEY_INSTALLED_AT = "installedAt"
        private const val KEY_UPDATED_AT = "updatedAt"
        private const val KEY_DISMISSED = "dismissed"
        private const val KEY_LAST_CHECK = "lastCheck"
        private const val USER_AGENT = "LinuxOnAndroid-editor"
        private const val MAX_LIBRARY_BYTES = 40L * 1024 * 1024

        private val NAME = Regex("[A-Za-z0-9_]+")
        private val INHERITS = Regex("^;+\\s*inherits:\\s*(.+)$", RegexOption.MULTILINE)
        private val PREFERRED = listOf("c", "cpp", "javascript", "typescript", "python", "rust", "html", "json", "xml", "bash")

        @Volatile
        private var instance: ParserStore? = null

        fun get(context: Context): ParserStore =
            instance ?: synchronized(this) {
                instance ?: ParserStore(context).also { instance = it }
            }
    }
}

/** A snippet of friendly-snippets: typed as [prefix], inserted as [body] (VS Code syntax). */
class SnippetEntry(val prefix: String, val body: String, val description: String)

/** The language ids of friendly-snippets (VS Code's) for a file name. */
internal object SnippetLanguages {
    fun idsFor(fileName: String): List<String> = when (fileName.substringAfterLast('.', "").lowercase()) {
        "rs" -> listOf("rust")
        "py", "pyw" -> listOf("python")
        "c", "h" -> listOf("c")
        "cpp", "cc", "cxx", "hpp", "hh", "hxx" -> listOf("cpp")
        "js", "mjs", "cjs" -> listOf("javascript")
        "jsx" -> listOf("javascriptreact", "javascript")
        "ts" -> listOf("typescript")
        "tsx" -> listOf("typescriptreact", "typescript")
        "java" -> listOf("java")
        "kt", "kts" -> listOf("kotlin")
        "go" -> listOf("go")
        "lua" -> listOf("lua")
        "php" -> listOf("php")
        "rb" -> listOf("ruby")
        "sh", "bash", "zsh" -> listOf("shellscript")
        "html", "htm" -> listOf("html")
        "css" -> listOf("css")
        "scss" -> listOf("scss")
        "md" -> listOf("markdown")
        "json" -> listOf("json")
        "yml", "yaml" -> listOf("yaml")
        "sql" -> listOf("sql")
        else -> emptyList()
    }
}
