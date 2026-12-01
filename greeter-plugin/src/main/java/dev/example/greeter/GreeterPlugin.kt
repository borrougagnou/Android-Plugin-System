package dev.example.greeter

import dev.example.pluginapi.Plugin
import dev.example.pluginapi.PluginExtension
import dev.example.pluginapi.PluginHost
import dev.example.pluginapi.TextTransformer

/** Compiled into classes.dex and loaded at runtime from Greeter.zip. */
@PluginExtension
class GreeterPlugin : Plugin() {
    override fun load(host: PluginHost) {
        host.log("Greeter loaded")
    }

    override fun start(host: PluginHost) {
        host.log("Greeter started")
        host.registerTextTransformer(TextTransformer { text -> "$text 👋 from Greeter!" })
    }

    override fun stop() {
        // The host removes registered callbacks for us when the plugin stops.
    }

    override fun unload() {
        // Release extra resources here if the plugin owns any.
    }
}
