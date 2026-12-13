package com.example.googol;

import java.io.Serial;
import java.io.Serializable;

public record WorkLease(String url, String token, long expiresAtMillis) implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
}
