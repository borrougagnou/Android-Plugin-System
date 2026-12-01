package dev.example.pluginapi;

/** Base class for every extension loaded by the host. */
public abstract class Plugin {
    /** Called once when this plugin instance is created. */
    public void load(PluginHost host) {}

    /** Called when this plugin is enabled. */
    public abstract void start(PluginHost host);

    /** Called when this plugin is disabled. */
    public void stop() {}

    /** Called before the host forgets this plugin instance. */
    public void unload() {}
}
