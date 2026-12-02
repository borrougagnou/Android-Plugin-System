package dev.example.pluginapi;

import org.junit.Test;
import static org.junit.Assert.*;

public class PluginVersionTest {
    @Test public void comparesNumericPartsRatherThanText() {
        assertTrue(PluginVersion.compare("1.10.0", "1.9.9") > 0);
        assertTrue(PluginVersion.compare("2.0.0", "1.99.99") > 0);
        assertTrue(PluginVersion.compare("0.9.0", "1.0.0") < 0);
        assertEquals(0, PluginVersion.compare("1.2.3", "1.2.3"));
    }

    @Test public void handlesPrereleaseAndBuildMetadata() {
        assertTrue(PluginVersion.compare("1.0.0-rc.2", "1.0.0-rc.1") > 0);
        assertTrue(PluginVersion.compare("1.0.0", "1.0.0-rc.3") > 0);
        assertTrue(PluginVersion.compare("1.0.0-alpha", "1.0.0-alpha.1") < 0);
        assertTrue(PluginVersion.compare("1.0.0-alpha.2", "1.0.0-alpha.beta") < 0);
        assertEquals(0, PluginVersion.compare("1.0.0+build2", "1.0.0+build1"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsShortVersions() { PluginVersion.validate("1.2"); }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsLeadingZeros() { PluginVersion.validate("01.2.3"); }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsLeadingZeroInPrerelease() { PluginVersion.validate("1.2.3-rc.01"); }
}
