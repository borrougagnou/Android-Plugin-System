package dev.example.pluginapi;

/** Example extension point: an event/callback, not a runtime method patch. */
@FunctionalInterface
public interface TextTransformer {
    String transform(String text);
}
