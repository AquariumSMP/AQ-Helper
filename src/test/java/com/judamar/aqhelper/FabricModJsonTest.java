package com.judamar.aqhelper;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class FabricModJsonTest {
    /** Dependency jars on the test classpath ship their own fabric.mod.json; pick ours by id. */
    private static JsonObject load() throws Exception {
        var urls = FabricModJsonTest.class.getClassLoader().getResources("fabric.mod.json");
        while (urls.hasMoreElements()) {
            try (Reader r = new InputStreamReader(urls.nextElement().openStream(), StandardCharsets.UTF_8)) {
                JsonObject json = JsonParser.parseReader(r).getAsJsonObject();
                if ("aqhelper".equals(json.get("id").getAsString())) return json;
            }
        }
        return fail("no fabric.mod.json with id 'aqhelper' on the classpath");
    }

    @Test
    void declares_loose_dependencies_optional_litematica_and_an_icon() throws Exception {
        JsonObject json = load();
        JsonObject depends = json.getAsJsonObject("depends");

        assertEquals(">=0.14.21", depends.get("fabricloader").getAsString());
        assertEquals("1.20.1", depends.get("minecraft").getAsString());
        assertEquals("*", depends.get("fabric-api").getAsString());
        assertFalse(depends.has("litematica") || depends.has("malilib"));
        assertTrue(json.getAsJsonObject("suggests").has("litematica"));
        assertNotNull(getClass().getResource("/" + json.get("icon").getAsString()));
    }
}
