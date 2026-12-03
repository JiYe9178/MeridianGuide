package io.github.jiye9178.meridianguide.smoke;

import com.mojang.blaze3d.platform.InputConstants;
import dev.kizuna.inventoryui.client.InventoryUiClient;
import dev.kizuna.meridian.progression.client.ClientProgression;
import io.github.silkscroll.ui.PageSpec;
import io.github.silkscroll.ui.PageSpec.Snapshot;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.lwjgl.glfw.GLFW;

/** Only installed in the isolated smoke client; uses normal game input and the live server projection. */
public final class GuideSmoke implements ClientModInitializer {
    private final boolean multiplayer = Boolean.getBoolean("meridian.guide.smoke.multiplayer");
    private final boolean english = Boolean.getBoolean("meridian.guide.smoke.english");
    private final String nativeFailure = System.getProperty("meridian.guide.smoke.nativeFailure", "none");
    private int ticks, step, since, hintPhase;
    private boolean created, capturedToday, testedMeridians;
    private Screen guide;
    private Screen failureNotice;
    private Overlay testOverlay;
    private PageSpec spec;
    private String world;
    private PageSpec.Action staleInspect;
    private CompletableFuture<Void> capture;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft client) {
        if (step == 23) return;
        require(++ticks < 4_000, "timed out at step " + step
                + " screen=" + client.gui.screen() + " sync=" + ClientProgression.synchronizedWithServer());
        if (!multiplayer && !created && client.gui.overlay() == null) {
            if (client.gui.screen() instanceof AccessibilityOnboardingScreen) client.gui.setScreen(new TitleScreen());
            if (client.gui.screen() instanceof TitleScreen) {
                created = true;
                if (!client.gui.hud.isHidden()) client.gui.hud.toggle();
                world = "guide-smoke-" + System.currentTimeMillis();
                var difficulty = new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false);
                var settings = new LevelSettings(world, GameType.CREATIVE, difficulty, true, WorldDataConfiguration.DEFAULT);
                client.createWorldOpenFlows().createFreshLevel(world, settings, new WorldOptions(5L, false, false),
                        registry -> registry.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value()
                                .createWorldDimensions(), new TitleScreen());
            }
        }
        if (step == 17 || step == 20) {
            if (client.level != null || client.gui.overlay() != null
                    || !(client.gui.screen() instanceof TitleScreen title)) return;
            require(!ClientProgression.synchronizedWithServer(), "disconnect clears the old projection");
            advance();
            if (multiplayer) {
                String address = "127.0.0.1:25577";
                ConnectScreen.startConnecting(title, client, ServerAddress.parseString(address),
                        new ServerData("Meridian smoke", address, ServerData.Type.LAN), false, null);
            } else {
                client.createWorldOpenFlows().openWorld(world, () -> client.gui.setScreen(title));
            }
            return;
        }
        if (client.player == null || !ClientProgression.synchronizedWithServer()) return;
        if (capture != null) {
            if (!capture.isDone()) return;
            capture.join();
            capture = null;
        }
        Screen screen = client.gui.screen();
        if (!nativeFailure.equals("none")) {
            verifyNativeFailure(client, screen);
            return;
        }
        switch (step) {
            case 0 -> {
                var id = Identifier.fromNamespaceAndPath("meridian_guide", english ? "lang/en_us.json" : "lang/zh_cn.json");
                require(client.getResourceManager().getResource(id).isPresent(), "Fabric discovers guide resources");
                if (screen != null && screen.getClass().getSimpleName().equals("OriginScreen")) {
                    press(screen, GLFW.GLFW_KEY_J);
                    require(client.gui.screen() == screen, "J must not replace the origin selection");
                    // The independent progression journey tests scroll unlocks without choosing an origin.
                    client.gui.setScreen(null);
                    return;
                }
                if (hintPhase == 1) require(screen == null && client.gui.overlay() == testOverlay,
                        "queued J must not open the guide underneath the active overlay");
                if (screen != null) return;
                if (!multiplayer && !verifyFirstHint(client)) return;
                client.options.guiScale().set(2);
                size(client, 640, 400);
                openGuide();
                advance();
            }
            case 1 -> {
                grab(client);
                require(snapshot().activeTab().equals("today"), "book opens on Today");
                require(hasRow("next", "step") && action("see_cultivation") != null, "new world's notes recommendation");
                if (guide.width != 640 || guide.height != 400 || ticks - since < 14) return;
                if (!capturedToday) {
                    capturedToday = true;
                    screenshot(client, "today-640x400");
                    return;
                }
                var ask = action("ask_pendant");
                require(ask != null, "today offers ask_pendant");
                ask.invoke().run();
                require(snapshot().modal() != null && snapshot().modal().id().equals("pendant_lore"),
                        "ask_pendant opens pendant lore modal");
                snapshot().modal().actions().getFirst().invoke().run();
                require(snapshot().modal() == null, "close_pendant dismisses pendant lore modal");
                // The wide layout starts focus traversal at the first bookmark.
                for (int i = 0; i < 2; ++i) press(guide, GLFW.GLFW_KEY_TAB);
                press(guide, GLFW.GLFW_KEY_ENTER);
                require(snapshot().activeTab().equals("cultivation"), "keyboard selects Cultivation");
                size(client, 460, 320);
                advance();
            }
            case 2 -> {
                if (guide.width != 460 || guide.height != 320 || ticks - since < 14) return;
                require(hasRow("scrolls", "scroll_items"), "Rust item IDs resolve to displayed game items");
                screenshot(client, "cultivation-460x320");
                advance();
            }
            case 3 -> {
                select("mechanics");
                require(hasRow("flow", "art_qi_journey"), "mechanics chapter contains its illustration");
                select("world");
                var loader = FabricLoader.getInstance();
                require(hasRow("brew", "manual") == loader.isModLoaded("meridian_brewing"),
                        "brewing chapter follows installed addons");
                require(hasRow("story", "bell") == loader.isModLoaded("meridian_story"),
                        "story chapter follows installed addons");
                select("health");
                size(client, 320, 240);
                command(client, "effect give @s minecraft:blindness 40");
                command(client, "effect give @s minecraft:nausea 40");
                advance();
            }
            case 4 -> {
                if (!effect(client, "minecraft:blindness") || !effect(client, "minecraft:nausea")
                        || guide.width != 320 || guide.height != 240 || ticks - since < 14) return;
                require(hasRow("current", "none"), "ordinary blindness and nausea are not Meridian injuries");
                press(guide, GLFW.GLFW_KEY_PAGE_DOWN);
                advance();
            }
            case 5 -> {
                if (ticks - since == 2) {
                    screenshot(client, "health-scrolled-320x240");
                    return;
                }
                if (ticks - since < 3) return;
                command(client, "effect clear @s");
                command(client, "effect give @s meridian_vanilla_healing:leg_injury 30 1");
                command(client, "effect give @s meridian_vanilla_healing:arm_injury 30");
                select("today");
                advance();
            }
            case 6 -> {
                if (!effect(client, "meridian_vanilla_healing:leg_injury")
                        || !effect(client, "meridian_vanilla_healing:arm_injury")) return;
                require(hasRow("urgent", "urgent") && hasRow("next", "step"), "urgent advice keeps cultivation advice");
                require(client.player.getHealth() == client.player.getMaxHealth(), "injury indicators also show at full hearts");
                action("see_health").invoke().run();
                require(hasRow("current", "leg_injury") && hasRow("current", "arm_injury"), "two synchronized injury rows");
                advance();
            }
            case 7 -> {
                command(client, "effect clear @s meridian_vanilla_healing:leg_injury");
                command(client, "effect clear @s meridian_vanilla_healing:arm_injury");
                advance();
            }
            case 8 -> {
                if (!hasRow("current", "none")) return;
                press(guide, GLFW.GLFW_KEY_ESCAPE);
                require(client.gui.screen() == null, "Esc closes the guide");
                give(client, "gathering_scroll");
                advance();
            }
            case 9 -> {
                if (!useScroll(client, "gathering_scroll")) return;
                advance();
            }
            case 10 -> {
                if (client.gui.screen() == null) return;
                require(!ClientProgression.canGather(), "gathering scroll alone doesn't unlock breathing");
                client.gui.setScreen(null);
                give(client, "fragment_scroll");
                advance();
            }
            case 11 -> {
                if (!useScroll(client, "fragment_scroll")) return;
                advance();
            }
            case 12 -> {
                if (!ClientProgression.canGather() || !ClientProgression.canCultivate() || ticks - since < 15) return;
                client.gui.setScreen(null);
                openGuide();
                advance();
            }
            case 13 -> {
                grab(client);
                require(action("meridians") != null && action("breathe") != null, "both native cultivation links unlocked");
                action("breathe").invoke().run();
                checkWindow(client, "meridian_ui:cultivation");
                client.gui.setScreen(null);
                give(client, "inner_vision_scroll");
                advance();
            }
            case 14 -> {
                if (!useScroll(client, "inner_vision_scroll")) return;
                advance();
            }
            case 15 -> {
                if (!ClientProgression.canInspect() || ticks - since < 15) return;
                client.gui.setScreen(null);
                openGuide();
                advance();
            }
            case 16 -> {
                grab(client);
                select("health");
                action("inspect").invoke().run();
                checkWindow(client, "meridian_ui:body");
                client.disconnect(new TitleScreen(), false);
                advance();
            }
            case 18 -> {
                require(ClientProgression.canInspect() && ClientProgression.canCultivate() && ClientProgression.canGather(),
                        "reopened save retained all three scroll permissions");
                if (screen != null) client.gui.setScreen(null);
                openGuide();
                advance();
            }
            case 19 -> {
                grab(client);
                if (!testedMeridians) {
                    action("meridians").invoke().run();
                    checkWindow(client, "meridian_ui:meridians");
                    client.gui.setScreen(null);
                    openGuide();
                    testedMeridians = true;
                    return;
                }
                select("health");
                if (staleInspect == null) {
                    staleInspect = action("inspect");
                    require(staleInspect != null, "body link available before reset");
                    command(client, "meridian progression reset");
                    return;
                }
                if (ClientProgression.canInspect() || ClientProgression.canCultivate()) return;
                require(action("inspect") == null, "reset removes stale link");
                staleInspect.invoke().run();
                require(snapshot().status().kind() == PageSpec.StatusKind.ERROR && client.gui.screen() == guide,
                        "click-time permission check keeps the player in the guide");
                client.disconnect(new TitleScreen(), false);
                advance();
            }
            case 21 -> {
                require(!ClientProgression.canInspect() && !ClientProgression.canCultivate() && !ClientProgression.canGather(),
                        "reset persists after reconnect");
                if (!FabricLoader.getInstance().isModLoaded("meridian_humanoid_host")) {
                    done(client);
                    return;
                }
                if (screen != null) client.gui.setScreen(null);
                command(client, "meridian debug origin set @s meridian_humanoid:reborn");
                advance();
            }
            case 22 -> {
                if (!ClientProgression.canGather()) return;
                require(!ClientProgression.canCultivate(), "origin doesn't fake a notes unlock");
                if (screen == null) {
                    openGuide();
                    return;
                }
                grab(client);
                require(hasRow("next", "early") && action("breathe") != null && action("see_cultivation") != null,
                        "origin offers direct breathing without the Gathering Scroll");
                action("breathe").invoke().run();
                checkWindow(client, "meridian_ui:cultivation");
                done(client);
            }
            default -> throw new IllegalStateException();
        }
    }

    private boolean verifyFirstHint(Minecraft client) {
        var hud = client.gui.hud;
        switch (hintPhase) {
            case 0 -> {
                if (client.gui.overlay() != null) return false;
                require(hud.isHidden(), "first-sync HUD starts hidden");
                require(!guideHintActive(client), "first hint is not consumed while HUD is hidden");
                hud.toggle();
                testOverlay = new Overlay() {
                    @Override public void extractRenderState(GuiGraphicsExtractor g, int x, int y, float partialTick) {}
                };
                client.gui.setOverlay(testOverlay);
                openGuide();
            }
            case 1 -> {
                require(!guideHintActive(client), "first hint is not consumed while an overlay is open");
                client.gui.setOverlay(null);
            }
            case 2 -> {
                require(guideHintActive(client), "first hint is posted when the HUD becomes visible");
                hud.setOverlayMessage(Component.empty(), false);
            }
            case 3 -> {
                require(!guideHintActive(client), "guide does not post a second hint");
                return true;
            }
            default -> throw new IllegalStateException();
        }
        hintPhase++;
        return false;
    }

    private static boolean guideHintActive(Minecraft client) {
        return overlayHasKey(client, "meridian_guide.hint");
    }

    private void verifyNativeFailure(Minecraft client, Screen screen) {
        if (screen != null && screen.getClass().getSimpleName().equals("OriginScreen")) {
            client.gui.setScreen(null);
            return;
        }
        if (client.gui.overlay() != null) return;
        require(client.gui.hud.isHidden(), "fault notice is exercised with the F1 HUD hidden");
        String reason = switch (nativeFailure) {
            case "render", "abi" -> nativeFailure;
            default -> "unavailable";
        };
        switch (step) {
            case 0 -> {
                require(screen == null, "native failures do not prevent entering the world");
                client.options.guiScale().set(2);
                size(client, 320, 240);
                advance();
            }
            case 1 -> {
                if (client.getWindow().getGuiScaledWidth() != 320
                        || client.getWindow().getGuiScaledHeight() != 240) return;
                require(screen == null, "native faults do not open a notice before the player presses J");
                require(!guideHintActive(client), "the ordinary reminder cannot expire behind the hidden HUD");
                openGuide();
                advance();
            }
            case 2 -> {
                if (nativeFailure.equals("render")) {
                    grab(client);
                    select("health");
                }
                failureNotice = client.gui.screen();
                verifyFailureNotice(client, reason, failureNotice);
                advance();
            }
            case 3 -> {
                if (ticks - since < 70) return; // The old action bar disappears after 60 ticks.
                require(screen == failureNotice, "notice persists until dismissed");
                verifyFailureNotice(client, reason, screen);
                press(screen, GLFW.GLFW_KEY_ESCAPE);
                require(client.gui.screen() == null && client.player != null, "Escape returns to the world");
                openGuide();
                advance();
            }
            case 4 -> {
                verifyFailureNotice(client, reason, screen);
                var back = screen.children().stream().filter(Button.class::isInstance).findFirst().orElseThrow();
                screen.setFocused(back);
                press(screen, GLFW.GLFW_KEY_ENTER);
                require(client.gui.screen() == null && client.player != null, "Back returns to the world");
                System.out.println("MERIDIAN GUIDE NATIVE FAILURE SMOKE PASSED: " + nativeFailure);
                step = 23;
                client.stop();
            }
            default -> throw new IllegalStateException();
        }
    }

    private void verifyFailureNotice(Minecraft client, String reason, Screen screen) {
        require(screen != null && screen != guide, "native fault opens a visible notice instead of the failed guide");
        require(screen.width == 320 && screen.height == 240, "fault notice uses the compact 320x240 viewport");
        require(!screen.isPauseScreen(), "fault notice does not pause the world");
        String key = "meridian_guide.native." + reason;
        Component message = Component.translatable(key);
        require(!message.getString().equals(key), "failure message is translated");
        String expected = message.getString().replaceAll("\\s+", "");
        var states = new GuiRenderState();
        var extractor = new GuiGraphicsExtractor(client, states, 0, 0);
        screen.extractRenderState(extractor, 0, 0, 0);
        var body = new ArrayList<String>();
        states.forEachText(state -> {
            String line = extractedText(state).replaceAll("\\s+", "");
            if (line.isEmpty() || !expected.contains(line)) return;
            var rect = state.bounds();
            require(rect != null && rect.left() >= 0 && rect.right() <= screen.width
                    && rect.top() >= 0 && rect.bottom() <= screen.height, "diagnostic line fits on screen: " + line);
            body.add(line);
        });
        // The title can also occur verbatim in the diagnostic (e.g. in Chinese).
        require(String.join("", body).contains(expected), "draws the full localized diagnostic: " + key);
        if (english) {
            require(client.font.width(message) > screen.width && body.size() > 1,
                    "long English diagnostic is actually wrapped");
        }
    }

    private static String extractedText(GuiTextRenderState state) {
        try {
            var field = GuiTextRenderState.class.getDeclaredField("text");
            field.setAccessible(true);
            var text = (FormattedCharSequence) field.get(state);
            var result = new StringBuilder();
            text.accept((index, style, codePoint) -> {
                result.appendCodePoint(codePoint);
                return true;
            });
            return result.toString();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean overlayHasKey(Minecraft client, String key) {
        try {
            var hud = client.gui.hud;
            var message = hud.getClass().getDeclaredField("overlayMessageString");
            var duration = hud.getClass().getDeclaredField("overlayMessageTime");
            message.setAccessible(true);
            duration.setAccessible(true);
            return duration.getInt(hud) > 0 && message.get(hud) instanceof Component component
                    && component.getContents() instanceof TranslatableContents translated
                    && translated.getKey().equals(key);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void checkWindow(Minecraft client, String feature) {
        require(client.gui.screen() != null && client.gui.screen() != guide, feature + " opens the native workspace");
        var runtime = InventoryUiClient.runtime();
        var key = runtime.catalog().features().get(feature).windowType();
        require(runtime.workspace().windowBar().stream().anyMatch(w -> w.key().windowType().equals(key)),
                feature + " has an actual native window");
    }

    private void done(Minecraft client) {
        System.out.println("MERIDIAN GUIDE SMOKE PASSED: " + (multiplayer ? "dedicated" : "integrated")
                + " / locale, input, health effects, scrolls, native windows, reloads and live reset"
                + (step == 22 ? ", early origin breathing" : ""));
        step = 23;
        client.stop();
    }

    private void advance() { step++; since = ticks; }
    private void openGuide() { KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_J)); }
    private void grab(Minecraft client) {
        guide = client.gui.screen();
        String title = english ? "Elder in the Pendant" : "玉佩老爷爷";
        require(guide != null && guide.getTitle().getString().equals(title), "J opens localized guide: " + guide);
        try {
            var field = guide.getClass().getDeclaredField("page");
            field.setAccessible(true);
            spec = (PageSpec) field.get(guide);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
    private Snapshot snapshot() { return spec.snapshot().get(); }
    private void select(String id) {
        snapshot().tabs().stream().filter(tab -> tab.id().equals(id)).findFirst().orElseThrow().onSelect().run();
    }
    private PageSpec.Action action(String id) {
        return snapshot().actions().stream().filter(a -> a.id().equals(id)).findFirst().orElse(null);
    }
    private boolean hasRow(String section, String row) {
        return snapshot().sections().stream().filter(s -> s.id().equals(section))
                .flatMap(s -> s.rows().stream()).anyMatch(r -> r.id().equals(row));
    }
    private static void size(Minecraft client, int w, int h) {
        client.getWindow().setWindowed(w * 2, h * 2);
        client.resizeGui();
    }
    private static void press(Screen screen, int code) {
        var event = new KeyEvent(code, 0, 0);
        screen.keyPressed(event);
        screen.keyReleased(event);
    }
    private static boolean effect(Minecraft client, String id) {
        return client.player.getActiveEffects().stream().anyMatch(e -> e.getEffect().unwrapKey()
                .map(key -> key.identifier().toString().equals(id)).orElse(false));
    }
    private static void command(Minecraft client, String command) { client.getConnection().sendCommand(command); }
    private static void give(Minecraft client, String id) {
        command(client, "item replace entity @s weapon.mainhand with meridian_progression:" + id);
    }
    private static boolean useScroll(Minecraft client, String id) {
        if (!Identifier.fromNamespaceAndPath("meridian_progression", id)
                .equals(BuiltInRegistries.ITEM.getKey(client.player.getMainHandItem().getItem()))) return false;
        client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
        return true;
    }
    private void screenshot(Minecraft client, String name) {
        var result = new CompletableFuture<Void>();
        capture = result;
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                var path = client.gameDirectory.toPath().resolve("acceptance").resolve(name + ".png");
                Files.createDirectories(path.getParent());
                image.writeToFile(path);
                result.complete(null);
            } catch (IOException | RuntimeException e) {
                result.completeExceptionally(e);
            }
        });
    }
    private static void require(boolean ok, String context) {
        if (!ok) throw new IllegalStateException("Meridian Guide smoke: " + context);
    }
}
