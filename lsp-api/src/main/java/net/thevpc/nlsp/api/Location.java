package net.thevpc.nlsp.api;

import java.util.Objects;

public record Location(String uri, Range range) {

    public Location {
        Objects.requireNonNull(uri, "uri");
        Objects.requireNonNull(range, "range");
    }
}
