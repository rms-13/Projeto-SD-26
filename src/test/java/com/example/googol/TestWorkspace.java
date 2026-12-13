package com.example.googol;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

final class TestWorkspace {
    private static final Path TEMP_ROOT=Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize();
    private TestWorkspace() {}
    static Path create() throws IOException { return Files.createTempDirectory(TEMP_ROOT,"googol-test-"); }
    static void delete(Path root) throws IOException {
        if(root==null)return;
        Path absolute=root.toAbsolutePath().normalize();
        if(!absolute.getParent().equals(TEMP_ROOT)||!absolute.getFileName().toString().startsWith("googol-test-"))return;
        try(var paths=Files.walk(absolute)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
    }
}
