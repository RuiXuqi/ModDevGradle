package net.neoforged.moddevgradle.mcpforge.internal;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Set;

/**
 * Whether a class file mentions a member name via a {@code NameAndType} entry or a field/method declaration.
 * Only those two structures are checked to avoid matching {@code Utf8} string literals.
 */
final class ClassFileMemberNames {
    private ClassFileMemberNames() {}

    static boolean containsAny(byte[] classBytes, Set<String> memberNames) throws IOException {
        if (memberNames.isEmpty()) {
            return false;
        }
        try (var input = new DataInputStream(new ByteArrayInputStream(classBytes))) {
            if (input.readInt() != 0xCAFEBABE) {
                throw new IOException("Invalid class-file magic");
            }
            input.readUnsignedShort();
            input.readUnsignedShort();
            var constantPoolCount = input.readUnsignedShort();
            var utf8Constants = new String[constantPoolCount];
            var nameAndTypeNameIndices = new int[constantPoolCount];
            for (var index = 1; index < constantPoolCount; index++) {
                var tag = input.readUnsignedByte();
                switch (tag) {
                    case 1 -> utf8Constants[index] = input.readUTF();
                    case 3, 4 -> input.skipNBytes(4);
                    case 5, 6 -> {
                        input.skipNBytes(8);
                        index++;
                    }
                    case 7, 8, 16, 19, 20 -> input.skipNBytes(2);
                    case 9, 10, 11, 17, 18 -> input.skipNBytes(4);
                    case 12 -> {
                        nameAndTypeNameIndices[index] = input.readUnsignedShort();
                        input.skipNBytes(2);
                    }
                    case 15 -> input.skipNBytes(3);
                    default -> throw new IOException("Unsupported class-file constant-pool tag " + tag);
                }
            }

            for (var nameIndex : nameAndTypeNameIndices) {
                if (nameIndex != 0 && memberNames.contains(utf8Constants[nameIndex])) {
                    return true;
                }
            }

            input.skipNBytes(6); // access_flags, this_class, super_class
            input.skipNBytes(input.readUnsignedShort() * 2L);
            if (containsDeclaredMember(input, utf8Constants, memberNames)) {
                return true;
            }
            return containsDeclaredMember(input, utf8Constants, memberNames);
        }
    }

    private static boolean containsDeclaredMember(
            DataInputStream input,
            String[] utf8Constants,
            Set<String> memberNames) throws IOException {
        var memberCount = input.readUnsignedShort();
        for (var memberIndex = 0; memberIndex < memberCount; memberIndex++) {
            input.skipNBytes(2); // access_flags
            var nameIndex = input.readUnsignedShort();
            input.skipNBytes(2); // descriptor_index
            var attributeCount = input.readUnsignedShort();
            for (var attributeIndex = 0; attributeIndex < attributeCount; attributeIndex++) {
                input.skipNBytes(2); // attribute_name_index
                input.skipNBytes(Integer.toUnsignedLong(input.readInt()));
            }
            if (memberNames.contains(utf8Constants[nameIndex])) {
                return true;
            }
        }
        return false;
    }
}
