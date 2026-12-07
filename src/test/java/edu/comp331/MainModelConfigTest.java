package edu.comp331;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MainModelConfigTest {

    @Test
    public void defaultsToCurrentModelWhenNoValueIsConfigured() {
        assertEquals("gemini-3.8-flash", Main.resolveModel(null, null));
    }

    @Test
    public void usesDotenvModelWhenEnvironmentValueIsMissingOrBlank() {
        assertEquals("gemini-2.5-flash", Main.resolveModel(null, "gemini-2.5-flash"));
        assertEquals("gemini-2.5-flash", Main.resolveModel(" ", "gemini-2.5-flash"));
    }

    @Test
    public void environmentModelOverridesDotenvAndWhitespaceIsTrimmed() {
        assertEquals(
                "gemini-2.5-pro",
                Main.resolveModel(" gemini-2.5-pro ", "gemini-2.5-flash"));
    }

    @Test
    public void blankConfiguredValuesUseDefault() {
        assertEquals("gemini-3.8-flash", Main.resolveModel("", "  "));
    }
}
