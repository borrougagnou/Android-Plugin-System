package dev.example.pluginhost

import android.content.Context
import android.net.Uri
import dalvik.system.PathClassLoader
import dev.example.pluginapi.Plugin
import dev.example.pluginapi.PluginExtension
import dev.example.pluginapi.PluginHost
import dev.example.pluginapi.TextTransformer
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipFile

/** An intentionally small, trusted-code plugin loader. It never extracts plugin ZIPs. */
class PluginManager(
    private val context: Context,
    private val log: (String) -> Unit,
) {
    data class Info(
        val id: String,
        val name: String,
        val version: String,
        val author: String,
        val entryClass: String,
    )

    private class ScopedHost(
        private val id: String,
        private val logger: (String) -> Unit,
        val transformers: MutableList<TextTransformer> = mutableListOf(),
    ) : PluginHost {
        private var active = true

        override fun log(message: String) = logger("[$id] $message")

        override fun registerTextTransformer(transformer: TextTransformer) {
            check(active) { "Plugin $id has already been stopped" }
            transformers.add(transformer)
        }

        fun deactivate() {
            active = false
            transformers.clear()
        }
    }

    private data class Running(val plugin: Plugin, val host: ScopedHost)

    private val directory = File(context.filesDir, "plugins").apply {
        check(exists() || mkdirs()) { "Could not create plugins directory" }
    }
    private val running = linkedMapOf<String, Running>()

    fun installed(): List<Info> = directory.listFiles { file -> file.extension == "zip" }
        .orEmpty()
        .sortedBy { it.name }
        .mapNotNull { file ->
            runCatching { readInfo(file) }
                .onFailure { log("Could not read ${file.name}: ${it.message}") }
                .getOrNull()
        }

    fun isEnabled(id: String) = running.containsKey(id)

    /** Copies a user-selected ZIP into private storage, with no executable extraction. */
    fun install(source: Uri): Info {
        val temporary = File.createTempFile("incoming-", ".tmp", directory)
        try {
            // Android 14+ requires dynamic-code files to be read-only BEFORE writing them.
            FileOutputStream(temporary).use { output ->
                check(temporary.setReadOnly()) { "Could not make plugin file read-only" }
                val input = context.contentResolver.openInputStream(source)
                    ?: error("Could not open selected file")
                input.use { stream ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        total += read
                        require(total <= 20L * 1024 * 1024) { "Plugin ZIP exceeds 20 MiB" }
                        output.write(buffer, 0, read)
                    }
                }
            }

            val info = readInfo(temporary)
            val target = File(directory, "${info.id}.zip")
            require(!target.exists()) { "${info.id} is already installed. Remove it first." }
            check(temporary.renameTo(target)) { "Failed to store plugin ZIP" }
            return info
        } finally {
            // Only our uniquely named staging file may be removed here.
            if (temporary.exists()) temporary.delete()
        }
    }

    fun enable(id: String) {
        if (isEnabled(id)) return

        val file = File(directory, "$id.zip")
        val info = readInfo(file)
        require(info.id == id) { "Plugin ID/file name mismatch" }

        // The parent is the host's classloader: it owns the shared Plugin API.
        val loader = PathClassLoader(file.absolutePath, context.classLoader)
        val clazz = loader.loadClass(info.entryClass)
        require(clazz.classLoader === loader) { "Entry class was not loaded from the plugin ZIP" }
        require(Plugin::class.java.isAssignableFrom(clazz)) { "Entry class must extend Plugin" }
        require(clazz.isAnnotationPresent(PluginExtension::class.java)) {
            "Entry class must have @PluginExtension"
        }

        val instance = clazz.getDeclaredConstructor().newInstance() as Plugin
        val host = ScopedHost(id, log)
        try {
            instance.load(host)
            instance.start(host)
            running[id] = Running(instance, host)
            log("Enabled ${info.name}")
        } catch (error: Throwable) {
            // A failed start must not leave host-managed callbacks registered.
            host.deactivate()
            runCatching { instance.stop() }
            runCatching { instance.unload() }
            throw error
        }
    }

    fun disable(id: String) {
        val state = running.remove(id) ?: return
        try {
            state.plugin.stop()
        } finally {
            state.host.deactivate()
            try {
                state.plugin.unload()
            } finally {
                log("Disabled $id")
            }
        }
    }

    fun uninstall(id: String) {
        disable(id)
        val file = File(directory, "$id.zip")
        check(file.exists() && file.delete()) { "Could not remove $id.zip" }
        log("Uninstalled $id")
    }

    /** A simple extension point invoked explicitly by the host. */
    fun processText(original: String): String {
        var result = original
        for ((id, state) in running.toMap()) {
            for (transformer in state.host.transformers.toList()) {
                result = try {
                    transformer.transform(result)
                } catch (error: Throwable) {
                    log("Callback failed in $id: ${error.message}")
                    result
                }
            }
        }
        return result
    }

    private fun readInfo(file: File): Info = ZipFile(file).use { zip ->
        require(zip.getEntry("classes.dex") != null) { "Missing classes.dex" }
        val entry = zip.getEntry("plugin.json") ?: error("Missing plugin.json")
        val json = zip.getInputStream(entry).use { JSONObject(readSmallText(it, 8192)) }

        require(json.getInt("apiVersion") == 1) { "Unsupported plugin API version" }
        val id = json.getString("id")
        require(id.matches(Regex("[a-z][a-z0-9_-]{0,63}"))) { "Invalid plugin ID" }
        val className = json.getString("entryClass")
        require(className.matches(Regex("[A-Za-z_$][\\w$]*(\\.[A-Za-z_$][\\w$]*)+"))) {
            "Invalid entry class"
        }

        Info(id, json.getString("name"), json.getString("version"),
            json.getString("author"), className)
    }

    private fun readSmallText(input: InputStream, maxBytes: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= maxBytes) { "Plugin manifest is too large" }
            output.write(buffer, 0, count)
        }
        return output.toString(Charsets.UTF_8.name())
    }
}
