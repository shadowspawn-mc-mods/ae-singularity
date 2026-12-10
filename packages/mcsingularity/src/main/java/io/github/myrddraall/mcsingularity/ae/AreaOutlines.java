package io.github.myrddraall.mcsingularity.ae;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Client side: the pads whose area outline is switched on. Holds no client classes, so servers can load it. */
public final class AreaOutlines {
    private static final Set<TeleporterPadPart> SHOWN = Collections.newSetFromMap(new WeakHashMap<>());

    private AreaOutlines() {
    }

    static void update(TeleporterPadPart part) {
        if (part.getClientOutline() != null) {
            SHOWN.add(part);
        } else {
            SHOWN.remove(part);
        }
    }

    public static Set<TeleporterPadPart> shown() {
        return SHOWN;
    }
}
