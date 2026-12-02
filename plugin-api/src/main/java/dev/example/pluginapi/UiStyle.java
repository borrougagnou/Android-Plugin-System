package dev.example.pluginapi;

/** Appearance values interpreted by the host; no Android dependencies in the shared API. */
public final class UiStyle {
    public final int backgroundColor;
    public final int textColor;
    public final int buttonColor;
    public final int buttonTextColor;
    public final String fontFamily;

    public UiStyle(int backgroundColor, int textColor, int buttonColor,
                   int buttonTextColor, String fontFamily) {
        if (fontFamily == null || fontFamily.isEmpty()) {
            throw new IllegalArgumentException("Font family must not be empty");
        }
        this.backgroundColor = backgroundColor;
        this.textColor = textColor;
        this.buttonColor = buttonColor;
        this.buttonTextColor = buttonTextColor;
        this.fontFamily = fontFamily;
    }
}
