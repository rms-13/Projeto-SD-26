package com.example.googol;

import java.io.Serial;
import java.io.Serializable;
import java.util.Set;

public record PageRecord(String url, String title, String snippet, Set<String> words, Set<String> outgoing)
        implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
    public PageRecord {
        words = Set.copyOf(words);
        outgoing = Set.copyOf(outgoing);
    }
}
