package com.judamar.aqhelper.common.search;

import static org.junit.jupiter.api.Assertions.*;

import com.judamar.aqhelper.common.search.ItemPicker.Entry;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ItemPickerTest {
    private final ItemPicker picker = new ItemPicker(List.of(
            new Entry("minecraft:oak_fence", "Valla de roble"),
            new Entry("minecraft:white_concrete", "Hormigón blanco"),
            new Entry("minecraft:sugar_cane", "Caña de azúcar")), List.of());

    private void assertVisible(String query, String id) {
        picker.filter(query);
        assertEquals(List.of(id), picker.visible(), query);
    }

    @Test
    void matchesTheNameOrTheIdWithoutCaseOrAccents() {
        assertVisible("fence", "minecraft:oak_fence");
        assertVisible("hormigon", "minecraft:white_concrete");
        assertVisible("HORMIGÓN", "minecraft:white_concrete");
        assertVisible("cana", "minecraft:sugar_cane");
        assertVisible("white concrete", "minecraft:white_concrete"); // '_' counts as a space
        picker.filter("");
        assertEquals(3, picker.visible().size());
    }

    @Test
    void enterWithoutChosenTakesTheFirst() {
        picker.filter("fence");
        assertEquals(List.of("minecraft:oak_fence"), picker.toSearch());
    }

    @Test
    void chosenItemsSurviveTheFilter() {
        picker.toggle("minecraft:sugar_cane");
        picker.filter("fence");
        assertEquals(List.of("minecraft:sugar_cane"), picker.toSearch());
        picker.toggle("minecraft:sugar_cane");
        assertTrue(picker.chosen().isEmpty());
    }

    @Test
    void nothingToSearchIsEmpty() {
        picker.filter("zzz");
        assertTrue(picker.toSearch().isEmpty());
    }

    @Test
    void noMoreThan512() {
        List<Entry> all = IntStream.range(0, 600).mapToObj(i -> new Entry("mod:item" + i, "Item " + i)).toList();
        ItemPicker big = new ItemPicker(all, List.of());
        all.forEach(e -> big.toggle(e.id()));
        assertEquals(512, big.chosen().size());
    }
}
