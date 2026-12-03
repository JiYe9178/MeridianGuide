import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** Standalone Java source launcher: checks the DLL about to enter the mod JAR. */
class VerifyNativeDll {
    // Windows system DLLs / core API contracts Rust std and the JNI core may use.
    private static final Set<String> WINDOWS = Set.of("advapi32.dll", "bcrypt.dll", "bcryptprimitives.dll",
            "dbghelp.dll", "kernel32.dll", "kernelbase.dll", "ntdll.dll", "psapi.dll", "user32.dll",
            "userenv.dll", "ws2_32.dll");

    public static void main(String[] args) throws IOException {
        var target = args[1];
        boolean gnu = switch (target) {
            case "x86_64-pc-windows-gnu" -> true;
            case "x86_64-pc-windows-msvc" -> false;
            default -> throw new IllegalArgumentException("Unsupported native target: " + target);
        };
        var imports = new PeFile(Files.readAllBytes(Path.of(args[0]))).imports();
        for (String name : imports) {
            // GNU links the legacy msvcrt that ships with Windows. The MSVC release uses
            // a static CRT: msvcrt/ucrtbase, api-ms-win-crt-* and VC redistributables are not allowed.
            if (!WINDOWS.contains(name) && !name.startsWith("api-ms-win-core-")
                    && !(gnu && name.equals("msvcrt.dll"))) {
                throw new IllegalArgumentException(target + " JNI DLL imports an unexpected dependency: " + name);
            }
        }
        System.out.println(target + " JNI DLL imports: " + imports);
    }

    private record PeFile(ByteBuffer data) {
        PeFile(byte[] bytes) { this(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)); }

        Set<String> imports() {
            require(word(0) == 0x5a4d, "missing DOS signature");
            long pe = dword(0x3c);
            require(dword(pe) == 0x4550 && word(pe + 4) == 0x8664, "expected AMD64 PE");
            int sections = word(pe + 6), optionalSize = word(pe + 20);
            require((word(pe + 22) & 0x2000) != 0, "expected a DLL");
            long optional = pe + 24;
            require(optionalSize >= 112 && word(optional) == 0x20b, "expected PE32+");
            require(optional + optionalSize + sections * 40L <= data.capacity(), "invalid section table");
            var imports = new TreeSet<String>();
            readDirectory(optional, optionalSize, sections, 1, 20, 12, imports);   // normal imports
            readDirectory(optional, optionalSize, sections, 13, 32, 4, imports);  // delay imports
            return imports;
        }

        private void readDirectory(long optional, int optionalSize, int sections, int index,
                                   int descriptorSize, int nameOffset, Set<String> imports) {
            if (dword(optional + 108) <= index) return;
            int directory = 112 + index * 8;
            require(directory + 8 <= optionalSize, "invalid data directory");
            long rva = dword(optional + directory), size = dword(optional + directory + 4);
            if (rva == 0 && size == 0) return;
            require(rva != 0 && size >= descriptorSize, "invalid import directory");
            long table = fileOffset(rva, size, optional, optionalSize, sections);
            for (long row = table; row + descriptorSize <= table + size; row += descriptorSize) {
                boolean end = true;
                for (int field = 0; field < descriptorSize; field += 4) end &= dword(row + field) == 0;
                if (end) return;
                require(index != 13 || dword(row) == 1, "unsupported delay import attributes");
                long name = dword(row + nameOffset);
                require(name != 0, "missing import name");
                StringBuilder value = new StringBuilder();
                for (int i = 0; i <= 255; i++) {
                    int ch = data.get(Math.toIntExact(fileOffset(name + i, 1, optional, optionalSize, sections))) & 255;
                    if (ch == 0) break;
                    require(ch >= 33 && ch <= 126 && i < 255, "invalid import name");
                    value.append((char) ch);
                }
                String dll = value.toString().toLowerCase(Locale.ROOT);
                require(dll.matches("[a-z0-9_.-]+\\.dll"), "invalid DLL name: " + dll);
                imports.add(dll);
            }
            throw new IllegalArgumentException("Malformed PE: unterminated import directory");
        }

        private long fileOffset(long rva, long size, long optional, int optionalSize, int sections) {
            if (rva + size <= dword(optional + 60)) {
                require(rva + size <= data.capacity(), "invalid header RVA");
                return rva;
            }
            long table = optional + optionalSize;
            for (int i = 0; i < sections; i++) {
                long entry = table + i * 40L;
                long start = dword(entry + 12), rawSize = dword(entry + 16), raw = dword(entry + 20);
                if (rva >= start && rva - start + size <= rawSize) {
                    long at = raw + rva - start;
                    require(at + size <= data.capacity(), "invalid section RVA");
                    return at;
                }
            }
            throw new IllegalArgumentException("Malformed PE: RVA does not map to file data: " + rva);
        }

        private int word(long at) { return Short.toUnsignedInt(data.getShort(checkedIndex(at, 2))); }
        private long dword(long at) { return Integer.toUnsignedLong(data.getInt(checkedIndex(at, 4))); }

        private int checkedIndex(long offset, int length) {
            require(offset >= 0 && offset + length <= data.capacity(), "truncated header");
            return (int) offset;
        }

        private static void require(boolean value, String reason) {
            if (!value) throw new IllegalArgumentException("Malformed PE: " + reason);
        }
    }
}
