package dev.example.pluginapi;

/** A plugin can return modified appearance values for the host's own interface. */
@FunctionalInterface
public interface UiStyleTransformer {
    UiStyle transform(UiStyle style);
}
