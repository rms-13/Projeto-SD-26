package com.example.googol;

import java.io.Serial;
import java.io.Serializable;

public record UpdateEnvelope(long sequence, PageRecord page) implements Serializable {
    @Serial private static final long serialVersionUID = 1L;
}
