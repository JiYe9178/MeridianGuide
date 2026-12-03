package io.github.jiye9178.meridianguide;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/** The JVM boundary contains only immutable, Minecraft-independent data. */
final class NativeGuide {
    private static final int ABI_VERSION = 1;
    private static final String DLL = "meridian_guide_core.dll";
    private static final String RESOURCE = "/natives/windows-x86_64/" + DLL;
    private static final Gson JSON = new Gson();

    private NativeGuide() {}

    record Progress(boolean ready, boolean cultivation, boolean breathing, boolean inspection, boolean middleJiao) {
        static final Progress OFFLINE = new Progress(false, false, false, false, false);
    }
    record Content(boolean healing, boolean burden, boolean brewing, boolean story) {}
    record Effect(String id, int amplifier) {}
    record Input(String page, Progress progress, Content content, List<Effect> effects) {
        Input {
            effects = effects.stream().sorted(Comparator.comparing(Effect::id)
                    .thenComparingInt(Effect::amplifier)).toList();
        }
    }

    enum Failure {
        PLATFORM("platform"), UNAVAILABLE("unavailable"), ABI("abi"), RENDER("render");
        final String key;
        Failure(String id) { key = "native." + id; }
    }

    static final class Fault extends RuntimeException {
        final Failure failure;
        Fault(Failure failure, String message, Throwable cause) {
            super(message, cause);
            this.failure = failure;
        }
    }

    static void load(Path gameDir) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        if (!os.startsWith("windows") || !(arch.equals("amd64") || arch.equals("x86_64"))) {
            throw new Fault(Failure.PLATFORM, "Unsupported platform: " + os + " / " + arch, null);
        }
        try (var resource = NativeGuide.class.getResourceAsStream(RESOURCE)) {
            if (resource == null) throw new IOException("Missing bundled resource " + RESOURCE);
            var file = extract(gameDir, resource.readAllBytes());
            System.load(file.toAbsolutePath().toString());
            int actual;
            try {
                actual = nativeAbiVersion();
            } catch (UnsatisfiedLinkError missingEntry) {
                throw new Fault(Failure.ABI, "Native ABI entry point is missing", missingEntry);
            }
            if (actual != ABI_VERSION) {
                throw new Fault(Failure.ABI, "Expected native ABI " + ABI_VERSION + ", found " + actual, null);
            }
        } catch (IOException | LinkageError | SecurityException | IllegalCallerException failure) {
            throw new Fault(Failure.UNAVAILABLE, "Could not load the packaged Rust guide", failure);
        }
    }

    private static Path extract(Path gameDir, byte[] packed) throws IOException {
        String hash = sha256(packed);
        var folder = Files.createDirectories(gameDir.resolve(".fabric").resolve("meridian-guide").resolve(hash));
        var dll = folder.resolve(DLL);
        if (!Files.isRegularFile(dll) || !hash.equals(sha256(Files.readAllBytes(dll)))) {
            var staged = Files.createTempFile(folder, "guide-", ".tmp");
            try {
                Files.write(staged, packed);
                try {
                    Files.move(staged, dll, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException noAtomicMove) {
                    Files.move(staged, dll, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException moveFailed) {
                // Another client can finish extracting and lock the same DLL first on Windows.
                if (!Files.isRegularFile(dll) || !hash.equals(sha256(Files.readAllBytes(dll)))) throw moveFailed;
            } finally {
                Files.deleteIfExists(staged);
            }
        }
        return dll;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static JsonObject render(Input input) {
        try {
            String result = nativeRender(JSON.toJson(input));
            if (result == null) throw new IllegalStateException("Rust returned no snapshot");
            JsonObject page = JsonParser.parseString(result).getAsJsonObject();
            if (!input.page().equals(page.get("activeTab").getAsString())) {
                throw new IllegalStateException("Rust returned a different active tab");
            }
            return page;
        } catch (RuntimeException | LinkageError error) {
            throw renderFault(error);
        }
    }

    static Fault renderFault(Throwable error) {
        return new Fault(Failure.RENDER, "Rust guide did not supply a usable snapshot", error);
    }

    private static native int nativeAbiVersion();
    private static native String nativeRender(String input);
}
