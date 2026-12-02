package dev.example.darkfont

import dev.example.pluginapi.Plugin
import dev.example.pluginapi.PluginExtension
import dev.example.pluginapi.PluginHost
import dev.example.pluginapi.UiStyle
import dev.example.pluginapi.UiStyleTransformer

/** Provides dark colours and a monospace font for the host's own UI. */
@PluginExtension
class DarkFontPlugin : Plugin() {
    override fun start(host: PluginHost) {
        host.registerUiStyleTransformer(UiStyleTransformer { _ ->
            UiStyle(
                0xFF121212.toInt(), // Background
                0xFFF2F2F2.toInt(), // Text
                0xFF333333.toInt(), // Buttons
                0xFFFFFFFF.toInt(), // Button labels
                "monospace"       // Built-in Android font; no font file required
            )
        })
        host.log("Dark colours and monospace font applied")
    }
}
