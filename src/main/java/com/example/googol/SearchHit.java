package com.example.googol;

import java.io.Serial;
import java.io.Serializable;

public record SearchHit(String url, String title, String snippet, int incomingLinks) implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
}
