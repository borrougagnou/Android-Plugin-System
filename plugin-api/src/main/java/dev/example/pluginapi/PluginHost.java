package dev.example.pluginapi;

/** Features that the main application intentionally exposes to plugins. */
public interface PluginHost {
    void log(String message);

    /** Register a callback invoked when the host processes sample text. */
    void registerTextTransformer(TextTransformer transformer);

    /** Register a host UI style transformation (colours and font). */
    void registerUiStyleTransformer(UiStyleTransformer transformer);
}
