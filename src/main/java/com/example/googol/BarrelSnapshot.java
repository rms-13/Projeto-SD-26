package com.example.googol;

import java.io.Serial;
import java.io.Serializable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public record BarrelSnapshot(long sequence, Map<String, PageRecord> pages, Map<String, Set<String>> inverted) implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
    public BarrelSnapshot {
        pages = new HashMap<>(pages);
        if(inverted==null)inverted=buildInverted(pages); // Upgrade indexes written by the earlier forward-index version.
        else {Map<String,Set<String>> copy=new HashMap<>();inverted.forEach((term,urls)->copy.put(term,Set.copyOf(urls)));inverted=copy;}
    }
    public BarrelSnapshot(long sequence,Map<String,PageRecord> pages){this(sequence,pages,null);}
    private static Map<String,Set<String>> buildInverted(Map<String,PageRecord> pages){
        Map<String,Set<String>> index=new HashMap<>();
        pages.values().forEach(page->page.words().forEach(term->index.computeIfAbsent(term,k->new HashSet<>()).add(page.url())));
        Map<String,Set<String>> immutable=new HashMap<>();index.forEach((term,urls)->immutable.put(term,Set.copyOf(urls)));return immutable;
    }
    public static BarrelSnapshot empty() { return new BarrelSnapshot(0, Map.of(),Map.of()); }
}
