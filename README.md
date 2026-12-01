# Example of an "Android runtime plugins"

This is a **standalone Android Studio project** that shows how an app you own can load compiled Kotlin/Java extensions **at runtime**.

## How the mechanism works

1. An Android DEX file is packaged inside a ZIP.
2. A manifest (`plugin.json`) identifies the plugin's entry-point class.
3. `dalvik.system.PathClassLoader` loads that class into the **already-running host app**.
4. A shared base class and an annotation describe what a plugin looks like.
5. The host creates the plugin instance and calls its lifecycle methods.

Unlike a hooking framework, the host exposes **extension points** in its own source code. There is no need to intercept existing methods.

## Project layout

| Module/file | Purpose |
| --- | --- |
| `plugin-api/` | **Pure Java** contract shared by host and plugin: `Plugin`, `PluginExtension`, `PluginHost`, `TextTransformer`. |
| `app/` | The normal Android application and its `PluginManager` loader, importer, and minimal UI. |
| `greeter-plugin/` | A small Kotlin plugin; its build creates the importable `Greeter.zip`. |
| `greeter-plugin/src/main/plugin.json` | Plugin ID, display metadata, API version and entry-point class name. |

The host is written in Kotlin. The plugin API is Java, so **both Java and Kotlin plugins** can use it without depending on Android classes.

## Build and try it

Requirements: **Android Studio**, **JDK 17**, **Android SDK Platform 36**, and the Android SDK Build Tools (via the SDK Manager). The Gradle wrapper specifies Gradle 8.13, and the project uses Android Gradle Plugin 8.13.2.

1. Open this project into Android Studio and let it sync.
2. Select the `app` run configuration and **Run** it on an emulator or device running **Android 8.0 (API 26) or newer**.
3. Build the sample plugin using the Android Studio Gradle task panel, or run:

   ```bash
   ./gradlew :greeter-plugin:makePluginZip
   ```

4. The resulting file is at `greeter-plugin/build/outputs/plugin/Greeter.zip`. Transfer it to a location the device's document picker can access (for example: **Downloads**).
5. In **Android Plugin Example**, tap **Import plugin ZIP** and select `Greeter.zip`. No separate APK installation is needed for the plugin.
6. Tap **Enable** next to Greeter, then tap **Send sample text event**. The host's `Hello from host` becomes `Hello from host 👋 from Greeter!`.
7. Tap **Disable** to remove the callback, then send the event again. The output returns to `Hello from host`.
8. Tap **Uninstall** to delete the ZIP.

To build the host APK from the terminal:

```bash
./gradlew :app:assembleDebug
```

> [!CAUTION]
> **Do not install** `greeter-plugin/build/outputs/apk/debug/*.apk` as the plugin.
>
> The plugin build is temporarily configured as an Android application **only to reuse the normal Android build pipeline**:
> - Kotlin/Java is compiled to JVM bytecode.
> - Android's D8 tooling converts that to Android DEX bytecode.
> - A build-only APK is a convenient container for `classes.dex`.
>
> The custom `makePluginZip` task copies `classes*.dex` out of the intermediate APK and adds `plugin.json`. **Only the resulting ZIP is imported into the host.** It isn't a second application, it doesn't need to be installed, and the intermediate APK's signature isn't used to verify the plugin.

## GitHub Actions / multi-architecture builds

The included `.github/workflows/build.yml` runs on pushes, pull requests, and manual **Run workflow** requests. It installs JDK 17 and Android SDK 36, runs the shared API unit tests, builds the host APKs, and produces the plugin ZIP.

GitHub provides two downloadable **workflow artifacts**:

| Artifact | Contents |
| --- | --- |
| `host-apks` | Universal host APK and optional APKs labeled `armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`. |
| `example-plugin` | A single `Greeter.zip` usable on different CPU architectures. |

The workflow enables ABI splits only for demonstration. Locally you can do the same with:

```bash
./gradlew :app:assembleDebug -PbuildAbiSplits=true
```

**Why one plugin ZIP?** `classes.dex` is Android runtime bytecode, not an ARM or x86 executable. This sample has **no JNI/native `.so` libraries**, so all architecture-specific host APKs contain effectively the same app code - the **universal APK is sufficient**. ABI-specific APKs become useful once you add native code. If you publish through Google Play, an Android App Bundle (AAB) is normally recommended over manually distributing multiple ABI APKs.

The uploaded APKs are **debug builds**, signed with the Android build tools' debug key for testing. They are **not production-signed releases**. To distribute the host, configure a release signing key securely, and never commit your private signing key or its passwords to the repository.

## 1. What is inside a plugin ZIP?

A plugin ZIP is a conventional ZIP archive:

```text
Greeter.zip
├── plugin.json
└── classes.dex       (possibly classes2.dex, etc. for larger plugins)
```

Its manifest is:

```json
{
  "id": "greeter",
  "name": "Greeter",
  "version": "1.0.0",
  "author": "Example",
  "entryClass": "dev.example.greeter.GreeterPlugin",
  "apiVersion": 1
}
```

The ZIP is **not** an installable Android APK, and it is **not** a Java `.class` JAR. Android's runtime executes DEX (`classes.dex`), not desktop JVM `.class` files. A ZIP can hold that DEX without being installed as an app.

## 2. What makes a class a plugin?

The shared contract defines:

```java
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface PluginExtension {}

public abstract class Plugin {
    public void load(PluginHost host) {}
    public abstract void start(PluginHost host);
    public void stop() {}
    public void unload() {}
}
```

The sample implementation uses **both**:

```kotlin
@PluginExtension
class GreeterPlugin : Plugin() {
    override fun start(host: PluginHost) {
        host.registerTextTransformer(
            TextTransformer { text -> "$text 👋 from Greeter!" }
        )
    }
}
```

Important distinction: **`@PluginExtension` is an annotation, not a base class**. The plugin **extends `Plugin`**, and the annotation is a separate marker that the loader validates.

The `entryClass` in `plugin.json` must name that concrete class, and it must have a public no-argument constructor in this demonstration.

## 3. What does the loader actually do?

The core lives in `app/src/main/java/dev/example/pluginhost/PluginManager.kt`.

**Install:**

1. Android's system document picker returns a `content://` URI. The host copies its bytes into the app's **private** `filesDir/plugins` directory.
2. Before writing any code bytes, it marks the new destination file **read-only** (required for dynamic code loading by apps targeting Android 14+).
3. It limits the incoming file to 20 MiB and checks for `classes.dex` and a small `plugin.json`. It validates the ID, entry class and API version.
4. The resulting ZIP is kept intact: no arbitrary archive paths are extracted to disk. The installed filename is `greeter.zip`.

**Enable:**

1. `PathClassLoader(zipPath, hostClassLoader)` creates a class loader that can find the plugin's DEX classes. The host is the **parent loader**.
2. It loads the manifest's `entryClass` and verifies the entry class actually came from the plugin loader, extends `Plugin`, and has `@PluginExtension`.
3. Reflection calls its no-argument constructor.
4. The host invokes `load(host)` and then `start(host)`.
5. The plugin registers a callback against the **host-defined API**.

**Use:** When the user presses a button, the host calls `manager.processText("Hello from host")`. It invokes the registered `TextTransformer` callbacks in enable order and displays the result.

**Disable:** The host calls `stop()`, removes every callback registered through that plugin's scoped host, and calls `unload()`. Uninstall also deletes the ZIP. Neither operation forcibly terminates plugin-created threads or guarantees immediate classloader/bytecode unloading; plugins must release their own resources.

For simplicity, enabling always constructs a new instance and calls all lifecycle methods anew. Enablement is **not persisted** across an app process restart; the plugin stays installed but must be enabled again.

## 4. Why `compileOnly` is important

Both projects depend on the exact same `plugin-api` module:

```kotlin
// app/build.gradle.kts
implementation(project(":plugin-api"))

// greeter-plugin/build.gradle.kts
compileOnly(project(":plugin-api"))
```

The host **ships** the API classes. The plugin can **compile against** those types but doesn't package duplicate copies. As a result, when its classloader delegates to the host's parent classloader, the runtime sees one shared `Plugin`, `PluginHost`, `PluginExtension` and `TextTransformer` identity. Otherwise a plugin could fail `isAssignableFrom` checks or hit class-cast errors even when the class names look identical.

The example uses a pure Java library for its shared API because Android Gradle Plugin doesn't allow an Android-library AAR as an ordinary `compileOnly` dependency. Real plugin APIs should stay deliberately small and stable.

## 5. Hooks vs extension points

With a closed-source application, method hooks can be used to intercept behavior the host never explicitly exposes.

**When you own the Android app's source, you normally do not need hooks** : the app can call well-defined extension points where customization is intended.

For example, the sample uses a `TextTransformer`. You could later add:

| Extension point | What the host would intentionally let plugins do |
| --- | --- |
| `registerMenuAction(...)` | Add an action to your application's menu. |
| `registerScreen(...)` | Add a screen through a navigation registry. |
| `registerMessageHandler(...)` | React to an event defined by your app. |
| `registerFileImporter(...)` | Handle a file format that the host exposes. |
| `registerSettingsPage(...)` | Let a plugin provide its own settings UI. |

These are **ideas for future API methods**, not implemented features in this sample. For UI plugins, design the API carefully to account for Android activity lifecycle, threading, permissions and resource cleanup. Themes can become a later extension API without changing the loader's basic mechanism.

## 6. Write your own plugin

1. Copy the `greeter-plugin` module to a different module name.
2. Change its `namespace`, `applicationId`, plugin class package, and `src/main/plugin.json` (`id` and `entryClass` must match your new plugin).
3. Extend `Plugin`, add `@PluginExtension`, and implement `start`.
4. Depend on `:plugin-api` using **`compileOnly`**.
5. Rename the ZIP task output, then build the ZIP, ensuring the ZIP root contains your `plugin.json` and `classes.dex`.
6. Import and enable it using the host UI.

The API is currently version **1**, and the importer rejects other `apiVersion` values. If you expand the API, decide whether to preserve binary compatibility or increment the version and reject older plugins explicitly.

An extension can only access capabilities you intentionally expose through `PluginHost` **as an API contract** - although technically it can also reach many Android/Java classes, because it runs inside the app process.

## 7. Security, Android versions, and distribution

**This is for plugins you write or trust.** Loading a DEX ZIP means executing third-party code inside your app process (it isn't sandboxing). A malicious plugin could read data available to your app, use its permissions, make network requests if permitted, or crash the process. The ZIP format and classloader provide no trust boundary. The simple importer checks the manifest and size; it does **not** authenticate the author, verify a signature, inspect bytecode, isolate permissions, enforce resource limits, or secure updates.

If you eventually distribute user-created plugins, you should design signature verification, trusted distribution/update channels, compatibility rules, and user-facing warnings. For untrusted extensions, an **out-of-process component with a restricted IPC API** is safer than loading its DEX into your main process (but that's a different architecture).

- Minimum supported app SDK in this demo: **26**.
- Host `targetSdk`: **34**, to demonstrate Android 14's read-only DCL requirement. This is **not** a recommendation for a newly published app (choose the appropriate target for your actual distribution channel).
- On Android 17 (API 37), the "DEX-loading approach" is still supported. If an app **targets API 37 or higher** and uses `System.load()` for additional dynamically loaded **native libraries**, Android 17 extends read-only DCL requirements to those libraries too. This example doesn't load native libraries. **Signing the host APK doesn't bypass DCL checks**, nor does it authenticate the imported ZIP. Test on an Android 17 device or emulator before claiming compatibility.
- The imported ZIP is selected through Android's **Storage Access Framework** and copied into internal app storage. It never needs broad external storage permissions or `REQUEST_INSTALL_PACKAGES`.
- Plugins are loaded *inside an already installed host app* and are **not separately sideloaded APKs**. However, that distinction does **not** guarantee immunity to future Android policy changes, store review, or anti-malware rules about dynamically loaded code. Verify the current rules before distribution.

**About Android's 2027 developer verification:** Google's November 2026 announcement says verification protections for **app installations** will start expanding globally in **January 2027** on certified Android devices. Your **host APK** is still an app and will need to follow the applicable installation/distribution requirements. An imported `Greeter.zip` isn't a separate Android package installation; this is a technical distinction, **not an exemption from code-loading or store rules**. See the official status and rollout at [Android developer verification](https://developer.android.com/developer-verification) and [Google's November 2026 update](https://developer.android.com/blog/posts/android-developer-verification-2027).

### Related Android documentation

- [`PathClassLoader`](https://developer.android.com/reference/dalvik/system/PathClassLoader) - Android's loader for DEX-bearing ZIP/JAR/APK paths.
- [Android 14 behavior changes: safer dynamic code loading](https://developer.android.com/about/versions/14/behavior-changes-14) - the file must be read-only **before bytes are written** for targets 34+.
- [Android security tips: dynamic code loading](https://developer.android.com/privacy-and-security/security-tips) - cautions about loading code from untrusted sources and external storage.
- [Android Gradle Plugin 8.13 release notes](https://developer.android.com/build/releases/agp-8-13-0-release-notes) - build-tool requirements.
- [Android 17 behavior changes](https://developer.android.com/about/versions/17/behavior-changes-17) - safer dynamic loading rules now include native libraries for target 37+.
- [Build multiple APKs](https://developer.android.com/build/configure-apk-splits) - the optional Gradle ABI-split demonstration.

## 8. Deliberate limitations of this learning project

- No method hooking or executable injection into other apps.
- No theme loader, resource/asset loading, custom per-plugin UI, or preferences.
- No dependency resolution across plugin ZIPs; keep plugin code self-contained aside from APIs/library types that the host already supplies.
- No verified signatures, plugin repository, update system, or safe isolation.
- No persistent enable/disable preference, user permission model, or crash quarantine.
- No attempt to unload Java classes on demand; callbacks are removed and references are released for garbage collection, but class unloading is runtime-dependent.

Those omissions make the mechanics easier to follow before integrating the
approach with your own Android project.
