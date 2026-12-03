package io.github.jiye9178.meridianguide;

import dev.kizuna.inventoryui.client.InventoryUiClient;
import dev.kizuna.meridian.progression.client.ClientProgression;
import io.github.silkscroll.ui.PageSpec;
import io.github.silkscroll.ui.PageSpec.Action;
import io.github.silkscroll.ui.PageSpec.Modal;
import io.github.silkscroll.ui.PageSpec.Role;
import io.github.silkscroll.ui.PageSpec.Snapshot;
import io.github.silkscroll.ui.PageSpec.Status;
import io.github.silkscroll.ui.PageSpec.StatusKind;
import io.github.silkscroll.ui.ScrollUi;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import static io.github.jiye9178.meridianguide.GuideSnapshot.text;
import static io.github.jiye9178.meridianguide.NativeGuide.*;

/** One connection owns the screen; only the game thread touches Minecraft. */
final class GuideBook {
    private static final System.Logger LOG = System.getLogger(GuideClient.ID);

    private enum Route {
        BREATHE("breathe", "meridian_ui:cultivation"),
        MERIDIANS("meridians", "meridian_ui:meridians"),
        INSPECT("inspect", "meridian_ui:body");

        final String id;
        final String feature;
        Route(String id, String feature) { this.id = id; this.feature = feature; }

        boolean permits(Progress live) {
            return live.ready() && switch (this) {
                case BREATHE -> live.breathing();
                case MERIDIANS -> live.cultivation();
                case INSPECT -> live.inspection();
            };
        }
    }

    private final Minecraft client;
    private final ClientPacketListener connection;
    private final Content content;
    private final Consumer<Fault> faultHandler;
    private final Screen screen;
    private Input state;
    private Snapshot snapshot;
    private boolean loreOpen;

    GuideBook(Minecraft client, Content content, Consumer<Fault> faultHandler) {
        this.client = client;
        this.connection = client.getConnection();
        this.content = content;
        this.faultHandler = faultHandler;
        update(sample("today"));
        screen = ScrollUi.screen(new PageSpec(text("title"), () -> snapshot, null, () -> true));
    }

    ClientPacketListener connection() { return connection; }
    Screen screen() { return screen; }

    void close() {
        if (client.gui.screen() == screen) client.gui.setScreen(null);
    }

    void refresh() { update(sample(state.page())); }

    private Input sample(String page) {
        var effects = new ArrayList<Effect>(8);
        if (content.healing() && client.player != null) {
            for (var active : client.player.getActiveEffects()) {
                active.getEffect().unwrapKey()
                        .filter(key -> key.identifier().getNamespace().equals("meridian_vanilla_healing"))
                        .ifPresent(key -> effects.add(new Effect(key.identifier().toString(), active.getAmplifier())));
            }
        }
        return new Input(page, progression(), content, effects);
    }

    private void update(Input next) {
        if (next.equals(state)) return;
        var model = NativeGuide.render(next);
        Snapshot fresh;
        try {
            fresh = GuideSnapshot.decode(model, this::select, this::action, GuideBook::itemStack);
        } catch (RuntimeException invalid) {
            throw NativeGuide.renderFault(invalid);
        }
        if (state != null && next.page().equals(state.page()) && next.progress().equals(state.progress())
                && snapshot.status() != null && snapshot.status().kind() == StatusKind.ERROR) {
            fresh = withStatus(fresh, snapshot.status());
        }
        state = next;
        snapshot = applyLore(fresh);
    }

    private void select(String page) {
        if (client.getConnection() != connection || client.gui.screen() != screen) return;
        if (loreOpen) {
            loreOpen = false;
            if (snapshot != null && state != null && page.equals(state.page())) {
                snapshot = applyLore(snapshot);
                return;
            }
        }
        try {
            update(sample(page));
        } catch (Fault fault) {
            faultHandler.accept(fault);
        }
    }

    private void setLore(boolean open) {
        if (client.getConnection() != connection || client.gui.screen() != screen || loreOpen == open) return;
        loreOpen = open;
        if (snapshot != null) snapshot = applyLore(snapshot);
    }

    private Snapshot applyLore(Snapshot base) {
        var actions = new ArrayList<>(base.actions());
        if ("today".equals(base.activeTab()) && actions.size() < 3
                && actions.stream().noneMatch(entry -> "ask_pendant".equals(entry.id()))) {
            actions.add(new Action("ask_pendant", text("action.ask_pendant"), Role.QUIET, true, () -> setLore(true)));
        }
        Modal modal = loreOpen && "today".equals(base.activeTab())
                ? new Modal("pendant_lore", text("modal.pendant.title"), text("modal.pendant.body"),
                        List.of(new Action("close_pendant", text("action.close_pendant"), Role.PRIMARY, true,
                                () -> setLore(false))),
                        () -> setLore(false))
                : null;
        return new Snapshot(base.tabs(), base.activeTab(), base.subtitle(), base.sections(),
                List.copyOf(actions), base.status(), base.pending(), modal);
    }

    private Runnable action(String id) {
        // Only compiled-in routes can open other windows; Rust never passes an arbitrary feature ID.
        return switch (id) {
            case "see_health" -> () -> select("health");
            case "see_cultivation" -> () -> select("cultivation");
            case "breathe" -> () -> open(Route.BREATHE);
            case "meridians" -> () -> open(Route.MERIDIANS);
            case "inspect" -> () -> open(Route.INSPECT);
            default -> throw new IllegalArgumentException("Unknown guide action " + id);
        };
    }

    private void open(Route route) {
        try {
            if (client.getConnection() == connection && client.gui.screen() == screen && route.permits(progression())) {
                var runtime = InventoryUiClient.runtime();
                if (runtime.catalog().features().containsKey(route.feature) && runtime.workspace().canOpen(route.feature)) {
                    runtime.open(route.feature, null);
                    runtime.openWorkspace();
                    return;
                }
            }
        } catch (IllegalArgumentException | IllegalStateException unavailable) {
            LOG.log(System.Logger.Level.DEBUG, "Guide route unavailable: " + route.id, unavailable);
        }
        snapshot = withStatus(snapshot, new Status(text("blocked." + route.id), StatusKind.ERROR));
    }

    private Progress progression() {
        if (client.player == null || client.level == null || client.getConnection() != connection
                || !ClientProgression.synchronizedWithServer()) return Progress.OFFLINE;
        return new Progress(true, ClientProgression.canCultivate(), ClientProgression.canGather(),
                ClientProgression.canInspect(), ClientProgression.canUseMiddleJiao());
    }

    private static Snapshot withStatus(Snapshot old, Status status) {
        return new Snapshot(old.tabs(), old.activeTab(), old.subtitle(), old.sections(), old.actions(), status, false, old.modal());
    }

    private static ItemStack itemStack(String id) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).map(ItemStack::new).orElse(null);
    }
}
