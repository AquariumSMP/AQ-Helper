package com.judamar.aqhelper.common.model;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class LangKeysTest {
    private static JsonObject lang(String file) throws Exception {
        try (var in = LangKeysTest.class.getResourceAsStream("/assets/aqhelper/lang/" + file)) {
            assertNotNull(in, file + " missing");
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test
    void every_message_key_has_a_spanish_text() throws Exception {
        JsonObject es = lang("es_es.json");
        int checked = 0;
        for (Field f : Msg.class.getFields()) {
            if (!Modifier.isStatic(f.getModifiers()) || f.getType() != String.class) continue;
            String key = (String) f.get(null);
            assertTrue(key.startsWith("aqhelper."), key);
            assertTrue(es.has(key) && !es.get(key).getAsString().isBlank(), "no es_es text for " + key);
            checked++;
        }
        assertTrue(checked >= 3, "expected the Msg key set, found " + checked);
    }

    @Test
    void other_languages_fall_back_to_spanish() throws Exception {
        assertEquals(lang("es_es.json"), lang("en_us.json"));
    }
}
