package dev.example.pluginhost

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import android.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import dev.example.pluginapi.UiStyle

/** Demo UI: import/update plugins; enable, disable, uninstall; apply host UI styles. */
class MainActivity : ComponentActivity() {
    private lateinit var manager: PluginManager
    private lateinit var root: LinearLayout
    private lateinit var pluginList: LinearLayout
    private lateinit var logText: TextView

    private val chooseZip = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importPlugin(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.enableEdgeToEdge(window)
        manager = PluginManager(this, ::log)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp, 20.dp, 16.dp, 20.dp)
        }
        root.addView(TextView(this).apply {
            text = "Android Plugin Example"
            textSize = 23f
        })
        root.addView(Button(this).apply {
            text = "Import plugin ZIP"
            setOnClickListener { chooseZip.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
        })
        root.addView(Button(this).apply {
            text = "Send sample text event"
            setOnClickListener { log("Result: ${manager.processText("Hello from host")}") }
        })
        root.addView(TextView(this).apply { text = "Installed plugins:" })

        pluginList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(pluginList)
        root.addView(TextView(this).apply { text = "Activity log:" })
        logText = TextView(this).apply { text = "Ready.\n" }
        root.addView(logText)

        val scrollView = ScrollView(this).apply {
            clipToPadding = false
            addView(root)
        }
        ViewCompat.setOnApplyWindowInsetsListener(scrollView) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(scrollView)
        manager.restoreEnabled()
        refreshPlugins()
    }

    private fun importPlugin(uri: Uri, allowDowngrade: Boolean = false) {
        try {
            val result = manager.install(uri, allowDowngrade)
            if (result.replacedVersion == null) log("Imported ${result.info.name} ${result.info.version}")
            else log("Updated ${result.info.name}: ${result.replacedVersion} → ${result.info.version}")
            refreshPlugins()
        } catch (downgrade: PluginManager.DowngradeNeedsConfirmation) {
            AlertDialog.Builder(this)
                .setTitle("Install older version?")
                .setMessage("${downgrade.id}: ${downgrade.installed} → ${downgrade.candidate}\n\n" +
                    "This downgrade might not be compatible with existing plugin data. Continue?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Downgrade") { _, _ -> importPlugin(uri, allowDowngrade = true) }
                .show()
        } catch (error: Throwable) {
            log("Installation failed: ${error.message}")
            refreshPlugins()
        }
    }

    private fun refreshPlugins() {
        pluginList.removeAllViews()
        val installed = manager.installed()
        if (installed.isEmpty()) {
            pluginList.addView(TextView(this).apply { text = "No plugins installed" })
        }
        installed.forEach { info ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            row.addView(TextView(this).apply {
                text = "${info.name} (${info.version}) — ${info.author}"
            })
            row.addView(Button(this).apply {
                text = if (manager.isEnabled(info.id)) "Disable" else "Enable"
                setOnClickListener {
                    runCatching {
                        if (manager.isEnabled(info.id)) manager.disable(info.id)
                        else manager.enable(info.id)
                    }.onFailure { log("Plugin error: ${it.message}") }
                    refreshPlugins()
                }
            })
            row.addView(Button(this).apply {
                text = "Uninstall"
                setOnClickListener {
                    runCatching { manager.uninstall(info.id) }
                        .onFailure { log("Uninstall failed: ${it.message}") }
                    refreshPlugins()
                }
            })
            pluginList.addView(row, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
        }
        applyUiStyle()
    }

    private fun applyUiStyle() {
        val style = manager.processStyle(UiStyle(
            Color.WHITE, Color.rgb(32, 33, 36),
            Color.rgb(230, 233, 239), Color.rgb(32, 33, 36), "sans-serif"
        ))
        root.setBackgroundColor(style.backgroundColor)
        window.decorView.setBackgroundColor(style.backgroundColor)
        val font = Typeface.create(style.fontFamily, Typeface.NORMAL)
        styleChildren(root, style, font)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val light = Color.luminance(style.backgroundColor) > 0.5
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = light
    }

    private fun styleChildren(view: View, style: UiStyle, font: Typeface) {
        when (view) {
            is Button -> {
                view.typeface = font
                view.setTextColor(style.buttonTextColor)
                view.backgroundTintList = ColorStateList.valueOf(style.buttonColor)
            }
            is TextView -> {
                view.typeface = font
                view.setTextColor(style.textColor)
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) styleChildren(view.getChildAt(i), style, font)
        }
    }

    private fun log(message: String) {
        if (::logText.isInitialized) logText.append("$message\n")
    }

    private val Int.dp: Int get() = (this * resources.displayMetrics.density).toInt()
}
