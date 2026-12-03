package io.github.jiye9178.meridianguide;

import io.github.silkscroll.ui.PageSpec.Gauge;
import io.github.silkscroll.ui.PageSpec.Image;
import io.github.silkscroll.ui.PageSpec.Row;
import io.github.silkscroll.ui.PageSpec.Section;
import io.github.silkscroll.ui.PageSpec.Segment;
import io.github.silkscroll.ui.PageSpec.Slot;
import io.github.silkscroll.ui.PageSpec.Slots;
import io.github.silkscroll.ui.PageSpec.Text;
import io.github.silkscroll.ui.PageSpec.Tone;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import static io.github.jiye9178.meridianguide.GuideBook.text;
import static io.github.jiye9178.meridianguide.GuideRules.recommend;

/** 导书正文只负责解释现有玩法，实时数据统一由客户端快照提供。 */
final class GuidePages {
    // 统一交付裁切尺寸，生成素材由独立流程验收；图未到时 UI 仅显示有意义的图注。
    private static final int ART_WIDTH = 512;
    private static final int ART_HEIGHT = 320;

    @FunctionalInterface
    interface ItemLookup {
        ItemStack get(String id);
    }

    private record ItemHint(String id, String fallbackId, String tooltipKey) {}

    private static final List<ItemHint> SCROLL_HINTS = List.of(
            new ItemHint("meridian_progression:fragment_scroll", "minecraft:book", "slot.scrolls.notes"),
            new ItemHint("meridian_progression:gathering_scroll", "minecraft:paper", "slot.scrolls.gather"),
            new ItemHint("meridian_progression:inner_vision_scroll", "minecraft:ender_eye", "slot.scrolls.inspect"));
    private static final List<ItemHint> TREATMENT_HINTS = List.of(
            new ItemHint("minecraft:potion", null, "slot.treatments.potion"),
            new ItemHint("minecraft:golden_apple", null, "slot.treatments.absorption"),
            new ItemHint("minecraft:totem_of_undying", null, "slot.treatments.totem"),
            new ItemHint("minecraft:milk_bucket", null, "slot.treatments.milk"));
    private static final List<ItemHint> ARMOR_HINTS = List.of(
            new ItemHint("minecraft:iron_helmet", null, "slot.armor.head"),
            new ItemHint("minecraft:iron_chestplate", null, "slot.armor.chest"),
            new ItemHint("minecraft:iron_leggings", null, "slot.armor.legs"),
            new ItemHint("minecraft:iron_boots", null, "slot.armor.feet"));
    private static final List<ItemHint> BREW_HINTS = List.of(
            new ItemHint("minecraft:cauldron", null, "slot.brew.cauldron"),
            new ItemHint("minecraft:campfire", null, "slot.brew.fire"),
            new ItemHint("minecraft:glowstone_dust", null, "slot.brew.glowstone"),
            new ItemHint("minecraft:stick", null, "slot.brew.stick"));
    private static final List<ItemHint> STORY_HINTS = List.of(
            new ItemHint("minecraft:bell", null, "slot.story.bell"));

    private GuidePages() {}

    static List<Section> sections(GuideBook.Page page, GuideBook.View view) {
        return sections(page, view, id -> null);
    }

    static List<Section> sections(GuideBook.Page page, GuideBook.View view, ItemLookup lookup) {
        return switch (page) {
            case TODAY -> today(view);
            case CULTIVATION -> cultivation(view, lookup);
            case HEALTH -> health(view, lookup);
            case MECHANICS -> mechanics(view, lookup);
            case WORLD -> world(view, lookup);
        };
    }

    private static List<Section> today(GuideBook.View view) {
        var sections = new ArrayList<Section>();
        if (view.urgent()) {
            sections.add(section("urgent", row("urgent", "today.urgent")));
        }
        Text next = switch (recommend(view.progress())) {
            case WAITING -> row("step", "today.waiting");
            case FIND_NOTES -> row("step", "today.notes");
            case UNLOCK_BREATHING -> row("step", "today.breathing");
            case OPEN_MERIDIANS -> row("step", "today.meridians");
        };
        var nextRows = new ArrayList<Row>();
        nextRows.add(next);
        if (view.progress().breathing() && !view.progress().cultivation()) {
            nextRows.add(row("early", "today.early_breath"));
        }
        nextRows.add(progressGauge(view.progress()));
        sections.add(new Section("next", text("section.next"), nextRows));
        sections.add(section("guide", row("how", "today.how"), art("opening")));
        return List.copyOf(sections);
    }

    private static Gauge progressGauge(GuideRules.Progress p) {
        if (!p.ready()) {
            return new Gauge("milestones", text("gauge.milestones"), text("gauge.milestones.waiting"),
                    List.of(new Segment(0, Tone.WATER)));
        }
        int unlocked = (p.breathing() ? 1 : 0) + (p.cultivation() ? 1 : 0)
                + (p.inspection() ? 1 : 0) + (p.middleJiao() ? 1 : 0);
        var segments = new ArrayList<Segment>(4);
        if (p.breathing()) segments.add(new Segment(0.25, Tone.WATER));
        if (p.cultivation()) segments.add(new Segment(0.25, Tone.JADE));
        if (p.inspection()) segments.add(new Segment(0.25, Tone.EARTH));
        if (p.middleJiao()) segments.add(new Segment(0.25, Tone.INK));
        if (segments.isEmpty()) segments.add(new Segment(0, Tone.WATER));
        return new Gauge("milestones", text("gauge.milestones"),
                text("gauge.milestones.value", unlocked, 4), segments);
    }

    private static Gauge branchGauge(GuideRules.Progress p) {
        if (!p.ready()) {
            return new Gauge("branches_meter", text("gauge.branches"), text("gauge.milestones.waiting"),
                    List.of(new Segment(0, Tone.EARTH)));
        }
        int unlocked = (p.inspection() ? 1 : 0) + (p.middleJiao() ? 1 : 0);
        var segments = new ArrayList<Segment>(2);
        if (p.inspection()) segments.add(new Segment(0.5, Tone.EARTH));
        if (p.middleJiao()) segments.add(new Segment(0.5, Tone.INK));
        if (segments.isEmpty()) segments.add(new Segment(0, Tone.EARTH));
        return new Gauge("branches_meter", text("gauge.branches"),
                text("gauge.milestones.value", unlocked, 2), segments);
    }

    private static List<Section> cultivation(GuideBook.View view, ItemLookup lookup) {
        var p = view.progress();
        var branches = new ArrayList<Row>();
        branches.add(row("inspect", p.inspection() ? "branch.inspect.ready" : "branch.inspect.find"));
        branches.add(row("middle", p.middleJiao() ? "branch.middle.ready" : "branch.middle.find"));
        if (!p.ready()) {
            branches.add(row("permission", "branch.waiting"));
        } else if (!p.cultivation()) {
            branches.add(row("permission", "branch.need_notes"));
        }
        branches.add(branchGauge(p));
        var scrolls = new ArrayList<Row>(List.of(
                row("notes", "cultivation.notes"), row("gather", "cultivation.gather"), row("read", "cultivation.read")));
        addSlots(scrolls, "scroll_items", lookup, SCROLL_HINTS);
        return List.of(
                new Section("scrolls", text("section.scrolls"), scrolls),
                section("breathing", row("start", "cultivation.breathe"), row("modes", "cultivation.modes")),
                section("opening", row("window", "cultivation.open"), row("blocked", "cultivation.blocked")),
                new Section("branches", text("section.branches"), branches));
    }

    private static List<Section> health(GuideBook.View view, ItemLookup lookup) {
        var current = new ArrayList<Row>();
        int tracked = GuideRules.Injury.values().length;
        if (!view.content().healing()) {
            current.add(row("missing", "health.no_addon"));
        } else if (view.signs().isEmpty()) {
            current.add(row("none", "health.no_signs"));
            current.add(new Gauge("signs_meter", text("gauge.injuries"),
                    text("gauge.injuries.count", 0, tracked),
                    List.of(new Segment(0, Tone.JADE))));
        } else {
            for (var sign : view.signs()) {
                String id = sign.injury().path();
                current.add(new Text(id, text("health.sign", text("injury." + id),
                        sign.level(), text("injury." + id + ".hint"))));
            }
            double load = Math.min(1.0, view.signs().size() / (double) tracked);
            current.add(new Gauge("signs_meter", text("gauge.injuries"),
                    text("gauge.injuries.count", view.signs().size(), tracked),
                    List.of(new Segment(load, view.urgent() ? Tone.CINNABAR : Tone.EARTH))));
        }
        String inspect = view.progress().inspection() ? "health.inspect.ready" : "health.inspect.locked";
        current.add(row("inspect", inspect));
        var treatments = new ArrayList<Row>(List.of(
                row("ordinary", "health.ordinary"), row("natural", "health.natural"),
                row("absorption", "health.absorption"), row("totem", "health.totem"), row("milk", "health.milk")));
        addSlots(treatments, "treatment_items", lookup, TREATMENT_HINTS);
        return List.of(new Section("current", text("section.current"), current),
                section("health_accounts", row("red", "health.red"), row("layers", "health.layers"),
                        art("injury_regions")),
                new Section("treatments", text("section.treatments"), treatments));
    }

    private static List<Section> mechanics(GuideBook.View view, ItemLookup lookup) {
        String burden = view.content().burden() ? "mechanics.burden" : "mechanics.no_burden";
        var armorRows = new ArrayList<Row>(List.of(row("what", "mechanics.armor"), art("armor")));
        addSlots(armorRows, "armor_items", lookup, ARMOR_HINTS);
        return List.of(
                section("fatigue", row("what", "mechanics.fatigue"), row("weight", burden), art("burden")),
                section("capacity", row("what", "mechanics.capacity"), row("where", "mechanics.capacity.where")),
                section("flow", row("what", "mechanics.flow"), art("qi_journey")),
                new Section("armor", text("section.armor"), armorRows));
    }

    private static List<Section> world(GuideBook.View view, ItemLookup lookup) {
        var result = new ArrayList<Section>();
        result.add(section("techniques", row("learn", "world.techniques.learn"),
                row("use", "world.techniques.use"), row("recover", "world.techniques.recover")));
        if (view.content().brewing()) {
            var brewRows = new ArrayList<Row>(List.of(
                    row("manual", "world.brew.manual"), row("recipe", "world.brew.recipe"),
                    row("technique", "world.brew.technique"), row("fire", "world.brew.fire"),
                    row("salve", "world.brew.salve")));
            addSlots(brewRows, "brew_items", lookup, BREW_HINTS);
            result.add(new Section("brew", text("section.brew"), brewRows));
        }
        if (view.content().story()) {
            var storyRows = new ArrayList<Row>(List.of(row("bell", "world.story.bell"), art("village_bell")));
            addSlots(storyRows, "story_items", lookup, STORY_HINTS);
            result.add(new Section("story", text("section.story"), storyRows));
        }
        result.add(section("availability", row("server", "world.server")));
        return List.copyOf(result);
    }

    static List<Component> slotTooltips() {
        var result = new ArrayList<Component>();
        for (var group : List.of(SCROLL_HINTS, TREATMENT_HINTS, ARMOR_HINTS, BREW_HINTS, STORY_HINTS)) {
            for (var hint : group) result.add(text(hint.tooltipKey()));
        }
        return List.copyOf(result);
    }

    private static void addSlots(List<Row> rows, String id, ItemLookup lookup, List<ItemHint> hints) {
        var slots = new ArrayList<Slot>(hints.size());
        for (var hint : hints) {
            ItemStack stack = lookup.get(hint.id());
            if ((stack == null || stack.isEmpty()) && hint.fallbackId() != null) {
                stack = lookup.get(hint.fallbackId());
            }
            if (stack != null && !stack.isEmpty()) {
                slots.add(new Slot(stack, text(hint.tooltipKey())));
            }
        }
        if (!slots.isEmpty()) {
            rows.add(new Slots(id, slots));
        }
    }

    private static Section section(String id, Row... rows) {
        return new Section(id, text("section." + id), List.of(rows));
    }

    private static Text row(String id, String key) {
        return new Text(id, text(key));
    }

    private static Image art(String id) {
        var texture = Identifier.fromNamespaceAndPath(GuideClient.ID, "textures/gui/plates/" + id + ".png");
        return new Image("art_" + id, texture, ART_WIDTH, ART_HEIGHT, text("art." + id));
    }
}
