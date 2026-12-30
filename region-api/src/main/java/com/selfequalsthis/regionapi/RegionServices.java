package com.selfequalsthis.regionapi;

import java.util.Objects;
import java.util.Optional;

public final class RegionServices {

    private static volatile RegionService active;

    private RegionServices() {
    }

    public static void set(final RegionService service) {
        active = Objects.requireNonNull(service, "service");
    }

    public static void clear(final RegionService service) {
        if (active == service) {
            active = null;
        }
    }

    public static Optional<RegionService> get() {
        return Optional.ofNullable(active);
    }
}
