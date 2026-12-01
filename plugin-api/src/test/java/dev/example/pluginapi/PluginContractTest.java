package dev.example.pluginapi;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class PluginContractTest {
    @Test
    public void lifecycleAndCallback() {
        final List<TextTransformer> callbacks = new ArrayList<>();
        final PluginHost host = new PluginHost() {
            @Override public void log(String message) {}
            @Override public void registerTextTransformer(TextTransformer transformer) {
                callbacks.add(transformer);
            }
        };

        class Example extends Plugin {
            int calls = 0;
            @Override public void load(PluginHost h) { calls++; }
            @Override public void start(PluginHost h) {
                calls++;
                h.registerTextTransformer(text -> text + "!");
            }
            @Override public void stop() { calls++; }
            @Override public void unload() { calls++; }
        }

        Example plugin = new Example();
        plugin.load(host);
        plugin.start(host);
        assertEquals("Hello!", callbacks.get(0).transform("Hello"));
        plugin.stop();
        plugin.unload();
        assertEquals(4, plugin.calls);
    }
}
