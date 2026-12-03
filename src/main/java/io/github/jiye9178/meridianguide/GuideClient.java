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
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public final class GuideClient implements ClientModInitializer {
    static final String ID = "meridian_guide";
    private GuideBook book;
    private boolean shownHint;

    @Override
    public void onInitializeClient() {
        // 只在游戏内接受开卷按键，不抢占聊天、读卷或出身选择界面。
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ID, "guide"));
        var key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.meridian_guide.open",
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, category));
        var loader = FabricLoader.getInstance();
        var content = new GuideBook.OptionalContent(loader.isModLoaded("meridian_vanilla_healing"),
                loader.isModLoaded("meridian_burden"), loader.isModLoaded("meridian_brewing"),
                loader.isModLoaded("meridian_story"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick(client, key, content));
        ClientPlayConnectionEvents.DISCONNECT.register((connection, client) -> client.execute(() -> {
            // 防止晚到的旧连接回调清理下一次连接的界面。
            if (book != null && book.connection() == connection) {
                book.close();
                book = null;
            }
        }));
    }

    private void tick(Minecraft client, KeyMapping key, GuideBook.OptionalContent content) {
        if (book != null && (client.player == null || client.level == null
                || book.connection() != client.getConnection() || client.gui.screen() != book.screen())) {
            book.close();
            book = null;
        }
        if (book != null) {
            book.refresh();
        }
        while (key.consumeClick()) {
            if (client.player != null && client.level != null && client.getConnection() != null
                    && client.gui.screen() == null) {
                book = new GuideBook(client, content);
                client.gui.setScreen(book.screen());
                shownHint = true;
            }
        }
        if (!shownHint && client.player != null && client.level != null && client.gui.screen() == null
                && client.gui.overlay() == null && !client.gui.hud.isHidden()
                && ClientProgression.synchronizedWithServer()) {
            // 等到玩家能看到动作栏再消耗本次启动的唯一提示。
            client.gui.hud.setOverlayMessage(Component.translatable("meridian_guide.hint",
                    key.getTranslatedKeyMessage()), false);
            shownHint = true;
        }
    }
}
