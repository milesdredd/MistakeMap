package com.mistakemap.attempt;

import com.mistakemap.catalog.MisconceptionCatalog;

public record MisconceptionView(
        String key,
        String label,
        String description
) {

    public static MisconceptionView from(MisconceptionCatalog misconception) {
        return new MisconceptionView(
                misconception.getKey(),
                misconception.getLabel(),
                misconception.getDescription()
        );
    }
}
