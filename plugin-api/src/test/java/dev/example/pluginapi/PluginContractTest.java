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
            @Override public void registerUiStyleTransformer(UiStyleTransformer transformer) {}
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
    @Test
    public void textAndStyleExtensionsAreIndependent() {
        final List<TextTransformer> text = new ArrayList<>();
        final List<UiStyleTransformer> styles = new ArrayList<>();
        PluginHost host = new PluginHost() {
            @Override public void log(String message) {}
            @Override public void registerTextTransformer(TextTransformer cb) { text.add(cb); }
            @Override public void registerUiStyleTransformer(UiStyleTransformer cb) { styles.add(cb); }
        };
        host.registerTextTransformer(value -> value + "!");
        host.registerUiStyleTransformer(previous -> new UiStyle(
                0xff121212, 0xffeeeeee, 0xff333333, 0xffffffff, "monospace"));
        assertEquals("Hello!", text.get(0).transform("Hello"));
        UiStyle styled = styles.get(0).transform(new UiStyle(
                0xffffffff, 0xff222222, 0xffcccccc, 0xff222222, "sans-serif"));
        assertEquals("monospace", styled.fontFamily);
        assertEquals(0xff121212, styled.backgroundColor);
    }

}
