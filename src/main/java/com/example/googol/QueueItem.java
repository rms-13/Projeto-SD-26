package com.example.googol;

import java.io.Serial;
import java.io.Serializable;

public record QueueItem(String url, String state, String token, long leaseUntil, long retryAt,
                        int attempts, String lastError) implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
    public static QueueItem queued(String url) { return new QueueItem(url,"QUEUED","",0,0,0,""); }
}
