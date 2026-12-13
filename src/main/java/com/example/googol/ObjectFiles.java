package com.example.googol;

import java.io.*;
import java.nio.file.*;
import java.util.UUID;

final class ObjectFiles {
    private ObjectFiles() {}
    static <T> T read(Path path, Class<T> type, T fallback) throws IOException {
        if (!Files.exists(path)) return fallback;
        try (ObjectInputStream in = new ObjectInputStream(Files.newInputStream(path))) {
            return type.cast(in.readObject());
        } catch (ClassNotFoundException e) { throw new IOException("Classe de dados persistidos desconhecida", e); }
    }
    static void writeAtomically(Path path, Serializable value) throws IOException {
        Path absolute = path.toAbsolutePath();
        Files.createDirectories(absolute.getParent());
        Path temporary = absolute.resolveSibling(absolute.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(temporary,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE))) { out.writeObject(value); out.flush(); }
            try { Files.move(temporary, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
    }
}
