package dev.example.pluginhost

import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** Tiny demonstration UI: import, enable/disable, uninstall, fire an event. */
class MainActivity : ComponentActivity() {
    private lateinit var manager: PluginManager
    private lateinit var pluginList: LinearLayout
    private lateinit var logText: TextView

    private val chooseZip = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { manager.install(uri) }
                .onSuccess { log("Installed ${it.name} ${it.version}") }
                .onFailure { log("Installation failed: ${it.message}") }
            refreshPlugins()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.enableEdgeToEdge(window)
        manager = PluginManager(this, ::log)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp, 20.dp, 16.dp, 20.dp)
        }

        root.addView(TextView(this).apply {
            text = "Android Plugin Example"
            textSize = 23f
        })
        root.addView(Button(this).apply {
            text = "Import plugin ZIP"
            setOnClickListener { chooseZip.launch(arrayOf("*/*")) }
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
        refreshPlugins()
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
    }

    private fun log(message: String) {
        if (::logText.isInitialized) logText.append("$message\n")
    }

    private val Int.dp: Int get() = (this * resources.displayMetrics.density).toInt()
}
