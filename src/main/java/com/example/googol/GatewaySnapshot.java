package com.example.googol;

import java.io.Serial;
import java.io.Serializable;
import java.util.*;

public final class GatewaySnapshot implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
    long sequence;
    final TreeMap<Long, UpdateEnvelope> outbox = new TreeMap<>();
    final LinkedHashMap<String, QueueItem> queue = new LinkedHashMap<>();
    final HashMap<String, Long> queryCounts = new HashMap<>();
    final HashMap<String, Long> latencyNanos = new HashMap<>();
    final HashMap<String, Long> latencyCounts = new HashMap<>();
}
