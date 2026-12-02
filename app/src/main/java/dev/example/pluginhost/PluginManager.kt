package dev.example.pluginhost

import android.content.Context
import android.net.Uri
import dalvik.system.PathClassLoader
import dev.example.pluginapi.Plugin
import dev.example.pluginapi.PluginExtension
import dev.example.pluginapi.PluginHost
import dev.example.pluginapi.PluginVersion
import dev.example.pluginapi.TextTransformer
import dev.example.pluginapi.UiStyle
import dev.example.pluginapi.UiStyleTransformer
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipFile

/** Small, trusted-code plugin loader. ZIPs stay in app-private storage. */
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

    data class InstallResult(val info: Info, val replacedVersion: String? = null)

    class DowngradeNeedsConfirmation(val id: String, val installed: String, val candidate: String) :
        IllegalArgumentException("Downgrade $id from $installed to $candidate requires confirmation")

    private class ScopedHost(
        private val id: String,
        private val logger: (String) -> Unit,
        val transformers: MutableList<TextTransformer> = mutableListOf(),
        val styleTransformers: MutableList<UiStyleTransformer> = mutableListOf(),
    ) : PluginHost {
        private var active = true

        override fun log(message: String) = logger("[$id] $message")

        override fun registerTextTransformer(transformer: TextTransformer) {
            check(active) { "Plugin $id has already been stopped" }
            transformers.add(transformer)
        }

        override fun registerUiStyleTransformer(transformer: UiStyleTransformer) {
            check(active) { "Plugin $id has already been stopped" }
            styleTransformers.add(transformer)
        }

        fun deactivate() {
            active = false
            transformers.clear()
            styleTransformers.clear()
        }
    }

    private data class Running(val plugin: Plugin, val host: ScopedHost)

    private val directory = File(context.filesDir, "plugins").apply {
        check(exists() || mkdirs()) { "Could not create plugins directory" }
    }
    private val preferences = context.getSharedPreferences("plugin_state", Context.MODE_PRIVATE)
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

    /** Remembers enabled IDs, not class loader instances, across app launches. */
    private fun rememberEnabled(id: String, enabled: Boolean) {
        val ids = preferences.getStringSet("enabled", emptySet()).orEmpty().toMutableSet()
        if (enabled) ids.add(id) else ids.remove(id)
        preferences.edit().putStringSet("enabled", ids).apply()
    }

    fun restoreEnabled() {
        val ids = preferences.getStringSet("enabled", emptySet()).orEmpty().toSet()
        for (id in ids.sorted()) {
            runCatching { startActive(id) }
                .onFailure { log("Could not restore plugin $id: ${it.message}") }
        }
    }

    /**
     * Install or replace a plugin by ID. Newer versions replace automatically.
     * Equal versions are rejected; an older version requires explicit approval.
     * If an active plugin fails to start after replacement, restore the previous ZIP.
     */
    fun install(source: Uri, allowDowngrade: Boolean = false): InstallResult {
        val temporary = File.createTempFile("incoming-", ".tmp", directory)
        try {
            // Android 14+ dynamic code loading: mark read-only before writing bytes.
            FileOutputStream(temporary).use { output ->
                check(temporary.setReadOnly()) { "Could not make plugin file read-only" }
                val input = context.contentResolver.openInputStream(source)
                    ?: error("Could not open selected file")
                input.use { stream ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= 20L * 1024 * 1024) { "Plugin ZIP exceeds 20 MiB" }
                        output.write(buffer, 0, count)
                    }
                }
            }

            val incoming = readInfo(temporary)
            val target = File(directory, "${incoming.id}.zip")
            val previous = if (target.exists()) readInfo(target) else null

            if (previous != null) {
                val comparison = PluginVersion.compare(incoming.version, previous.version)
                require(comparison != 0) {
                    "${incoming.name} ${incoming.version} is already installed"
                }
                if (comparison < 0 && !allowDowngrade) {
                    throw DowngradeNeedsConfirmation(incoming.id, previous.version, incoming.version)
                }
            }

            val wasRunning = isEnabled(incoming.id)
            // A running plugin must be stopped before its code is replaced.
            if (wasRunning) stopActive(incoming.id)

            // A backup in the SAME directory makes reverting a failed update possible.
            val backup = File.createTempFile("backup-${incoming.id}-", ".tmp", directory)
            check(backup.delete()) { "Could not prepare backup path" }
            var backedUp = false
            var installedNew = false
            try {
                if (previous != null) {
                    check(target.renameTo(backup)) { "Could not back up previous plugin" }
                    backedUp = true
                }
                check(temporary.renameTo(target)) { "Could not install plugin ZIP" }
                installedNew = true
                if (wasRunning) startActive(incoming.id)
                if (backedUp && !backup.delete()) log("Could not delete old plugin backup")
            } catch (error: Throwable) {
                if (installedNew && target.exists() && !target.delete()) {
                    log("Could not delete failed update for ${incoming.id}")
                }
                if (backedUp) {
                    if (backup.renameTo(target)) {
                        log("Restored ${previous?.name} ${previous?.version} after failed update")
                    } else {
                        log("ERROR: Could not restore backup at ${backup.absolutePath}")
                    }
                }
                if (wasRunning && target.exists() && !isEnabled(incoming.id)) {
                    runCatching { startActive(incoming.id) }
                        .onFailure { log("Could not restart previous ${incoming.id}: ${it.message}") }
                }
                throw error
            }

            if (previous == null) log("Installed ${incoming.name} ${incoming.version}")
            else log("Replaced ${incoming.name} ${previous.version} with ${incoming.version}")
            return InstallResult(incoming, previous?.version)
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    fun enable(id: String) {
        startActive(id)
        rememberEnabled(id, true)
    }

    private fun startActive(id: String) {
        if (isEnabled(id)) return
        val file = File(directory, "$id.zip")
        val info = readInfo(file)
        require(info.id == id) { "Plugin ID/file name mismatch" }

        // The parent class loader owns the shared Plugin API.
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
            host.deactivate()
            runCatching { instance.stop() }
            runCatching { instance.unload() }
            throw error
        }
    }

    fun disable(id: String) {
        try {
            stopActive(id)
        } finally {
            rememberEnabled(id, false)
        }
    }

    private fun stopActive(id: String) {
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

    /** Independent callback sets: text plugins and UI plugins can coexist. */
    fun processText(original: String): String {
        var result = original
        for ((id, state) in running.toMap()) {
            for (transformer in state.host.transformers.toList()) {
                result = try { transformer.transform(result) }
                catch (error: Throwable) {
                    log("Text callback failed in $id: ${error.message}")
                    result
                }
            }
        }
        return result
    }

    fun processStyle(original: UiStyle): UiStyle {
        var result = original
        for ((id, state) in running.toMap()) {
            for (transformer in state.host.styleTransformers.toList()) {
                result = try { requireNotNull(transformer.transform(result)) }
                catch (error: Throwable) {
                    log("Style callback failed in $id: ${error.message}")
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
        val version = json.getString("version")
        PluginVersion.validate(version)
        Info(id, json.getString("name"), version, json.getString("author"), className)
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
