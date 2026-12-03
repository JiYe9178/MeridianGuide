package io.github.jiye9178.meridianguide;

import dev.kizuna.inventoryui.client.InventoryUiClient;
import dev.kizuna.meridian.progression.client.ClientProgression;
import io.github.silkscroll.ui.PageSpec;
import io.github.silkscroll.ui.PageSpec.Action;
import io.github.silkscroll.ui.PageSpec.Cloth;
import io.github.silkscroll.ui.PageSpec.Modal;
import io.github.silkscroll.ui.PageSpec.Role;
import io.github.silkscroll.ui.PageSpec.Snapshot;
import io.github.silkscroll.ui.PageSpec.Status;
import io.github.silkscroll.ui.PageSpec.StatusKind;
import io.github.silkscroll.ui.PageSpec.Tab;
import io.github.silkscroll.ui.ScrollUi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import static io.github.jiye9178.meridianguide.GuideRules.*;

/** 一本书绑定一次连接。客户端采样后只向界面库提供不可变的页面。 */
final class GuideBook {
    private static final System.Logger LOG = System.getLogger(GuideClient.ID);

    enum Page {
        TODAY("today", Cloth.INDIGO),
        CULTIVATION("cultivation", Cloth.JADE),
        HEALTH("health", Cloth.CINNABAR),
        MECHANICS("mechanics", Cloth.INDIGO),
        WORLD("world", Cloth.OCHRE);

        final String id;
        final Cloth cloth;

        Page(String id, Cloth cloth) {
            this.id = id;
            this.cloth = cloth;
        }
    }

    record OptionalContent(boolean healing, boolean burden, boolean brewing, boolean story) {}

    record View(Progress progress, List<Sign> signs, OptionalContent content) {
        View {
            signs = List.copyOf(signs);
        }

        boolean urgent() {
            return !signs.isEmpty() && signs.getFirst().urgent();
        }
    }

    private enum Route {
        BREATHE("breathe", "meridian_ui:cultivation"),
        MERIDIANS("meridians", "meridian_ui:meridians"),
        INSPECT("inspect", "meridian_ui:body");

        final String id;
        final String feature;

        Route(String id, String feature) {
            this.id = id;
            this.feature = feature;
        }

        boolean permits(Progress progression) {
            return progression.ready() && switch (this) {
                case BREATHE -> progression.breathing();
                case MERIDIANS -> progression.cultivation();
                case INSPECT -> progression.inspection();
            };
        }
    }

    private final Minecraft client;
    private final ClientPacketListener connection;
    private final OptionalContent content;
    private final List<Tab> tabs;
    private final Screen screen;
    private Page page = Page.TODAY;
    private View state;
    private Status receipt;
    private Snapshot snapshot;
    private boolean loreOpen;

    GuideBook(Minecraft client, OptionalContent content) {
        this.client = client;
        this.connection = client.getConnection();
        this.content = content;
        tabs = Arrays.stream(Page.values()).map(key ->
                new Tab(key.id, text("tab." + key.id), key.cloth, () -> select(key))).toList();
        refresh();
        screen = ScrollUi.screen(new PageSpec(text("title"), () -> snapshot, null, () -> true));
    }

    ClientPacketListener connection() {
        return connection;
    }

    Screen screen() {
        return screen;
    }

    void close() {
        if (client.gui.screen() == screen) {
            client.gui.setScreen(null);
        }
    }

    void refresh() {
        // 原版效果在客户端已经同步；只读命名 ID 和强度，不调用治疗附属的内部类。
        var progress = progression();
        var effects = new ArrayList<Effect>(8);
        if (content.healing() && client.player != null) {
            for (var active : client.player.getActiveEffects()) {
                active.getEffect().unwrapKey().ifPresent(key ->
                        effects.add(new Effect(key.identifier().toString(), active.getAmplifier())));
            }
        }
        var next = new View(progress, injuries(effects), content);
        if (!next.equals(state)) {
            if (state != null && !next.progress().equals(state.progress())) {
                receipt = null;
            }
            state = next;
            rebuild();
        }
    }

    private void select(Page key) {
        if (key != page || loreOpen) {
            page = key;
            loreOpen = false;
            receipt = null;
            rebuild();
        }
    }

    private void setLore(boolean open) {
        if (loreOpen != open) {
            loreOpen = open;
            rebuild();
        }
    }

    private void rebuild() {
        var waiting = state.progress().ready() ? null : new Status(text("state.waiting"), StatusKind.NOTE);
        var modal = !loreOpen ? null : new Modal("pendant_lore", text("modal.pendant.title"),
                text("modal.pendant.body"),
                List.of(action("close_pendant", Role.PRIMARY, () -> setLore(false))),
                () -> setLore(false));
        snapshot = new Snapshot(tabs, page.id, text("subtitle." + page.id),
                GuidePages.sections(page, state, GuideBook::itemStack),
                actions(), receipt == null ? waiting : receipt, false, modal);
    }

    private static ItemStack itemStack(String id) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).map(ItemStack::new).orElse(null);
    }

    private List<Action> actions() {
        var p = state.progress();
        return switch (page) {
            case TODAY -> todayActions(p);
            case CULTIVATION -> {
                if (p.breathing()) {
                    yield p.cultivation()
                            ? List.of(route(Route.BREATHE, Role.PRIMARY), route(Route.MERIDIANS, Role.SECONDARY))
                            : List.of(route(Route.BREATHE, Role.PRIMARY));
                }
                yield p.cultivation() ? List.of(route(Route.MERIDIANS, Role.PRIMARY)) : List.of();
            }
            case HEALTH, MECHANICS -> p.inspection() ? List.of(route(Route.INSPECT, Role.PRIMARY)) : List.of();
            case WORLD -> List.of();
        };
    }

    private List<Action> todayActions(Progress progress) {
        var result = new ArrayList<Action>(2);
        var role = state.urgent() ? Role.SECONDARY : Role.PRIMARY;
        if (state.urgent()) {
            result.add(action("see_health", Role.PRIMARY, () -> select(Page.HEALTH)));
        }
        switch (recommend(progress)) {
            case WAITING -> { }
            case FIND_NOTES, UNLOCK_BREATHING ->
                    result.add(action("see_cultivation", role, () -> select(Page.CULTIVATION)));
            case OPEN_MERIDIANS -> result.add(route(Route.MERIDIANS, role));
        }
        if (progress.breathing() && result.size() < 2) {
            result.add(route(Route.BREATHE, Role.SECONDARY));
        }
        if (result.size() < 3) {
            result.add(action("ask_pendant", Role.QUIET, () -> setLore(true)));
        }
        return List.copyOf(result);
    }

    private Action route(Route route, Role role) {
        return action(route.id, role, () -> open(route));
    }

    private static Action action(String id, Role role, Runnable run) {
        return new Action(id, text("action." + id), role, true, run);
    }

    private void open(Route route) {
        // 每次点击用实时权限和官方窗口目录复核；拒绝时保持导书，不直接调用玩法协议。
        try {
            if (client.getConnection() == connection && client.gui.screen() == screen
                    && route.permits(progression())) {
                var runtime = InventoryUiClient.runtime();
                if (runtime.catalog().features().containsKey(route.feature)
                        && runtime.workspace().canOpen(route.feature)) {
                    runtime.open(route.feature, null);
                    runtime.openWorkspace();
                    return;
                }
            }
        } catch (IllegalArgumentException | IllegalStateException unavailable) {
            LOG.log(System.Logger.Level.DEBUG, "Guide route unavailable: " + route.id, unavailable);
        }
        receipt = new Status(text("blocked." + route.id), StatusKind.ERROR);
        rebuild();
    }

    private Progress progression() {
        if (client.player == null || client.level == null || client.getConnection() != connection
                || !ClientProgression.synchronizedWithServer()) {
            return Progress.OFFLINE;
        }
        return new Progress(true, ClientProgression.canCultivate(), ClientProgression.canGather(),
                ClientProgression.canInspect(), ClientProgression.canUseMiddleJiao());
    }

    static Component text(String key, Object... parameters) {
        return Component.translatable(GuideClient.ID + "." + key, parameters);
    }
}
