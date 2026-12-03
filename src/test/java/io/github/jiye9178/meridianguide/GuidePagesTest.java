package io.github.jiye9178.meridianguide;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.silkscroll.ui.PageSpec;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import static io.github.jiye9178.meridianguide.GuideBook.Page.*;
import static io.github.jiye9178.meridianguide.GuideRules.*;
import static org.junit.jupiter.api.Assertions.*;

class GuidePagesTest {
    @Test
    void optionalSectionsOnlyShowWhenInstalledAndServerNoticeIsAlwaysAvailable() {
        for (boolean brewing : List.of(false, true)) {
            for (boolean story : List.of(false, true)) {
                var content = new GuideBook.OptionalContent(false, false, brewing, story);
                var ids = GuidePages.sections(WORLD, new GuideBook.View(Progress.OFFLINE, List.of(), content))
                        .stream().map(PageSpec.Section::id).toList();
                assertTrue(ids.contains("techniques"));
                assertTrue(ids.contains("availability"));
                assertEquals(brewing, ids.contains("brew"));
                assertEquals(story, ids.contains("story"));
            }
        }
    }

    @Test
    void allPossibleBodyRowsUseMatchingChineseAndEnglishKeys() throws Exception {
        JsonObject cn = lang("zh_cn"), us = lang("en_us");
        assertEquals(cn.keySet(), us.keySet());
        var signs = Arrays.stream(Injury.values()).map(injury -> new Sign(injury, 2)).toList();
        var states = List.of(Progress.OFFLINE, new Progress(true, false, false, false, false),
                new Progress(true, false, true, false, false), new Progress(true, true, false, false, false),
                new Progress(true, true, true, true, true));
        for (var statesEntry : states) {
            for (var active : List.of(List.<Sign>of(), signs)) {
                for (boolean installed : List.of(false, true)) {
                    var content = new GuideBook.OptionalContent(installed, installed, installed, installed);
                    var view = new GuideBook.View(statesEntry, active, content);
                    for (var tab : GuideBook.Page.values()) {
                        for (var section : GuidePages.sections(tab, view)) {
                            assertTranslated(cn, section.title());
                            for (var row : section.rows()) {
                                if (row instanceof PageSpec.Text t) assertTranslated(cn, t.text());
                                if (row instanceof PageSpec.Image i) assertTranslated(cn, i.caption());
                                if (row instanceof PageSpec.Gauge g) {
                                    assertTranslated(cn, g.label());
                                    assertTranslated(cn, g.value());
                                }
                                if (row instanceof PageSpec.Slots sl) {
                                    for (var item : sl.items()) {
                                        if (item.tooltip() != null) assertTranslated(cn, item.tooltip());
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        for (var tooltip : GuidePages.slotTooltips()) {
            assertTranslated(cn, tooltip);
        }
        for (String extra : List.of("title", "hint", "state.waiting", "action.see_health", "action.see_cultivation",
                "action.breathe", "action.meridians", "action.inspect", "action.ask_pendant", "action.close_pendant",
                "modal.pendant.title", "modal.pendant.body", "blocked.breathe", "blocked.meridians",
                "blocked.inspect", "tab.today", "tab.cultivation", "tab.health", "tab.mechanics", "tab.world",
                "subtitle.today", "subtitle.cultivation", "subtitle.health", "subtitle.mechanics", "subtitle.world")) {
            assertTranslated(cn, Component.translatable("meridian_guide." + extra));
            assertTranslated(us, Component.translatable("meridian_guide." + extra));
        }
    }

    private static void assertTranslated(JsonObject lang, Component text) {
        var contents = assertInstanceOf(TranslatableContents.class, text.getContents());
        assertTrue(lang.has(contents.getKey()), contents.getKey());
        assertFalse(lang.get(contents.getKey()).getAsString().isBlank(), contents.getKey());
        for (var arg : contents.getArgs()) {
            if (arg instanceof Component nested) assertTranslated(lang, nested);
        }
    }

    private static JsonObject lang(String locale) throws Exception {
        var stream = GuidePagesTest.class.getResourceAsStream("/assets/meridian_guide/lang/" + locale + ".json");
        assertNotNull(stream);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
