package io.github.jiye9178.meridianguide;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.silkscroll.ui.PageSpec.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Materializes Rust's data as native UI objects; never decides which rules or rows apply. */
final class GuideSnapshot {
    private GuideSnapshot() {}

    static Snapshot decode(JsonObject page, Consumer<String> select, Function<String, Runnable> action,
                           Function<String, ItemStack> lookup) {
        var tabs = list(page, "tabs", tab -> {
            String id = string(tab, "id");
            return new Tab(id, label(tab.getAsJsonObject("label")), Cloth.valueOf(string(tab, "cloth")),
                    () -> select.accept(id));
        });
        var sections = list(page, "sections", section -> new Section(string(section, "id"),
                label(section.getAsJsonObject("title")), rows(section, lookup)));
        var actions = list(page, "actions", entry -> {
            String id = string(entry, "id");
            return new Action(id, label(entry.getAsJsonObject("label")), Role.valueOf(string(entry, "role")),
                    true, action.apply(id));
        });
        JsonElement state = page.get("status");
        Status status = state.isJsonNull() ? null : new Status(label(state.getAsJsonObject().getAsJsonObject("text")),
                StatusKind.valueOf(string(state.getAsJsonObject(), "kind")));
        return new Snapshot(tabs, string(page, "activeTab"), label(page.getAsJsonObject("subtitle")),
                sections, actions, status, false, null);
    }

    private static List<Row> rows(JsonObject section, Function<String, ItemStack> lookup) {
        var rows = new ArrayList<Row>();
        for (JsonElement entry : section.getAsJsonArray("rows")) {
            JsonObject row = entry.getAsJsonObject();
            String id = string(row, "id");
            switch (string(row, "kind")) {
                case "text" -> rows.add(new Text(id, label(row.getAsJsonObject("text"))));
                case "image" -> rows.add(new Image(id, Identifier.parse(string(row, "texture")),
                        row.get("width").getAsInt(), row.get("height").getAsInt(), label(row.getAsJsonObject("caption"))));
                case "gauge" -> rows.add(new Gauge(id, label(row.getAsJsonObject("label")),
                        label(row.getAsJsonObject("value")), list(row, "segments", segment ->
                        new Segment(segment.get("fraction").getAsDouble(), Tone.valueOf(string(segment, "tone"))))));
                case "slots" -> {
                    var items = new ArrayList<Slot>();
                    for (JsonElement value : row.getAsJsonArray("items")) {
                        var item = value.getAsJsonObject();
                        var stack = lookup.apply(string(item, "item"));
                        if ((stack == null || stack.isEmpty()) && !item.get("fallback").isJsonNull()) {
                            stack = lookup.apply(string(item, "fallback"));
                        }
                        if (stack != null && !stack.isEmpty()) items.add(new Slot(stack, text(string(item, "tooltip"))));
                    }
                    if (!items.isEmpty()) rows.add(new Slots(id, items));
                }
                default -> throw new IllegalArgumentException("Unknown snapshot row kind: " + row.get("kind"));
            }
        }
        return rows;
    }

    private static Component label(JsonObject label) {
        var args = new ArrayList<Object>();
        if (label.has("args")) {
            for (var arg : label.getAsJsonArray("args")) {
                args.add(arg.isJsonObject() ? label(arg.getAsJsonObject()) : arg.getAsInt());
            }
        }
        return text(string(label, "key"), args.toArray());
    }

    static Component text(String key, Object... arguments) {
        return Component.translatable(GuideClient.ID + "." + key, arguments);
    }

    private static String string(JsonObject object, String name) { return object.get(name).getAsString(); }

    private static <T> List<T> list(JsonObject object, String name, Function<JsonObject, T> read) {
        var list = new ArrayList<T>();
        for (JsonElement value : object.getAsJsonArray(name)) list.add(read.apply(value.getAsJsonObject()));
        return list;
    }
}
