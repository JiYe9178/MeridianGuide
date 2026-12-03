package io.github.jiye9178.meridianguide;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.network.chat.contents.TranslatableContents;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static io.github.jiye9178.meridianguide.NativeGuide.*;
import static org.junit.jupiter.api.Assertions.*;

class NativeGuideTest {
    private static final Content INSTALLED = new Content(true, true, true, true);
    private static final Progress FULL = new Progress(true, true, true, true, true);

    @BeforeAll
    static void loadPackagedLibrary() { NativeGuide.load(Path.of("build", "jni-test")); }

    @Test
    void nativeLabelsAndNumericArgumentsMaterializeAsGameComponents() {
        var combined = List.of(new Effect("minecraft:blindness", 1),
                new Effect("meridian_vanilla_healing:leg_injury", 1));
        var page = GuideSnapshot.decode(render(new Input("health", FULL, INSTALLED, combined)),
                ignored -> {}, id -> () -> {}, ignored -> null);
        assertEquals("health", page.activeTab());
        assertEquals(List.of("leg_injury", "signs_meter", "inspect"),
                page.sections().getFirst().rows().stream().map(io.github.silkscroll.ui.PageSpec.Row::id).toList());
        var injury = (io.github.silkscroll.ui.PageSpec.Text) page.sections().getFirst().rows().getFirst();
        var text = assertInstanceOf(TranslatableContents.class, injury.text().getContents());
        assertEquals("meridian_guide.health.sign", text.getKey());
        assertEquals(2, text.getArgs()[1]);
        assertEquals("inspect", page.actions().getFirst().id());
    }

    @Test
    void snapshotButtonsAndTabsBindOnlyTheirDeclaredIds() {
        var chosen = new ArrayList<String>();
        var origin = new Progress(true, false, true, false, false);
        var page = GuideSnapshot.decode(render(new Input("today", origin, INSTALLED, List.of())),
                chosen::add, id -> () -> chosen.add(id), ignored -> null);
        page.tabs().get(1).onSelect().run();
        page.actions().get(1).invoke().run();
        assertEquals(List.of("cultivation", "breathe"), chosen);
    }

    @Test
    void allRustPageVariantsReferenceTranslatedLabelsAndTooltips() throws Exception {
        JsonObject cn = lang("zh_cn"), en = lang("en_us");
        assertEquals(cn.keySet(), en.keySet());
        var effects = List.of("crippled_hand", "leg_injury", "hip_injury", "arm_injury",
                "abdomen_injury", "short_breath", "neck_injury", "dizziness").stream()
                .map(id -> new Effect("meridian_vanilla_healing:" + id, 1)).toList();
        var states = List.of(Progress.OFFLINE, new Progress(true, false, false, false, false),
                new Progress(true, false, true, false, false), new Progress(true, true, false, false, false), FULL);
        for (String page : List.of("today", "cultivation", "health", "mechanics", "world")) {
            for (var state : states) {
                for (var signs : List.of(List.<Effect>of(), effects)) {
                    for (var content : List.of(INSTALLED, new Content(false, false, false, false))) {
                        var snapshot = render(new Input(page, state, content, signs));
                        assertLabels(snapshot, cn);
                        assertLabels(snapshot, en);
                    }
                }
            }
        }
        for (String extra : List.of("native.platform", "native.unavailable", "native.abi", "native.render",
                "title", "hint", "action.ask_pendant", "action.close_pendant",
                "modal.pendant.title", "modal.pendant.body")) {
            String key = "meridian_guide." + extra;
            assertTrue(cn.has(key) && !cn.get(key).getAsString().isBlank(), key);
            assertTrue(en.has(key) && !en.get(key).getAsString().isBlank(), key);
        }
    }

    private static void assertLabels(JsonElement data, JsonObject lang) {
        if (data.isJsonArray()) data.getAsJsonArray().forEach(value -> assertLabels(value, lang));
        if (!data.isJsonObject()) return;
        var object = data.getAsJsonObject();
        for (String key : List.of("key", "tooltip")) {
            if (!object.has(key)) continue;
            String id = "meridian_guide." + object.get(key).getAsString();
            assertTrue(lang.has(id), id);
            assertFalse(lang.get(id).getAsString().isBlank(), id);
        }
        object.entrySet().forEach(member -> assertLabels(member.getValue(), lang));
    }

    private static JsonObject lang(String locale) throws Exception {
        var stream = NativeGuideTest.class.getResourceAsStream("/assets/meridian_guide/lang/" + locale + ".json");
        assertNotNull(stream);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
