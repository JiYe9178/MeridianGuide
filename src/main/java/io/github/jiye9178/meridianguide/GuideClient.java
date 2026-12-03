package io.github.jiye9178.meridianguide;

import com.mojang.blaze3d.platform.InputConstants;
import dev.kizuna.meridian.progression.client.ClientProgression;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public final class GuideClient implements ClientModInitializer {
    static final String ID = "meridian_guide";
    private static final System.Logger LOG = System.getLogger(ID);
    private GuideBook book;
    private boolean shownHint;
    private NativeGuide.Failure problem;

    @Override
    public void onInitializeClient() {
        // 只在游戏内接受开卷按键，不抢占聊天、读卷或出身选择界面。
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ID, "guide"));
        var key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.meridian_guide.open",
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, category));
        var loader = FabricLoader.getInstance();
        var content = new NativeGuide.Content(loader.isModLoaded("meridian_vanilla_healing"),
                loader.isModLoaded("meridian_burden"), loader.isModLoaded("meridian_brewing"),
                loader.isModLoaded("meridian_story"));
        try {
            NativeGuide.load(loader.getGameDir());
        } catch (NativeGuide.Fault fault) {
            disable(fault);
        }
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick(client, key, content));
        ClientPlayConnectionEvents.DISCONNECT.register((connection, client) -> client.execute(() -> {
            // 防止晚到的旧连接回调清理下一次连接的界面。
            if (book != null && book.connection() == connection) {
                book.close();
                book = null;
            }
        }));
    }

    private void tick(Minecraft client, KeyMapping key, NativeGuide.Content content) {
        if (book != null && (client.player == null || client.level == null
                || book.connection() != client.getConnection() || client.gui.screen() != book.screen())) {
            book.close();
            book = null;
        }
        if (book != null && client.gui.overlay() == null) {
            try {
                book.refresh();
            } catch (NativeGuide.Fault fault) {
                disable(fault);
                showProblem(client);
            }
        }
        while (key.consumeClick()) {
            if (client.player != null && client.level != null && client.getConnection() != null
                    && client.gui.screen() == null && client.gui.overlay() == null) {
                if (problem == null) {
                    try {
                        book = new GuideBook(client, content, fault -> {
                            disable(fault);
                            showProblem(client);
                        });
                        client.gui.setScreen(book.screen());
                        shownHint = true;
                    } catch (NativeGuide.Fault fault) {
                        disable(fault);
                    }
                }
                if (problem != null) showProblem(client);
            }
        }
        if (problem == null && !shownHint && client.player != null && client.level != null && client.gui.screen() == null
                && client.gui.overlay() == null && !client.gui.hud.isHidden()
                && ClientProgression.synchronizedWithServer()) {
            // 等到玩家能看到动作栏再消耗本次启动的唯一提示。
            client.gui.hud.setOverlayMessage(Component.translatable("meridian_guide.hint",
                    key.getTranslatedKeyMessage()), false);
            shownHint = true;
        }
    }

    private void disable(NativeGuide.Fault fault) {
        if (problem == null) LOG.log(System.Logger.Level.WARNING, fault.getMessage(), fault);
        problem = fault.failure;
        if (book != null) {
            book.close();
            book = null;
        }
    }

    private void showProblem(Minecraft client) {
        client.gui.setScreen(new AlertScreen(() -> client.gui.setScreen(null),
                GuideSnapshot.text("title"), GuideSnapshot.text(problem.key)) {
            @Override
            public boolean isPauseScreen() {
                return false;
            }
        });
    }
}
