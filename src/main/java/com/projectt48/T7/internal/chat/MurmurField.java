package com.projectt48.T7.internal.chat;

import com.projectt48.T7.chat.Murmur;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/** The {@link Murmur} of one field. */
public final class MurmurField implements Murmur {

    private final Supplier<String> ids;
    private @Nullable String idMessage;
    /** True once the typing of the message to come was announced, until its end or its message. */
    private boolean announced = false;
    private long announcedAt = 0;

    public MurmurField(Supplier<String> ids) {
        this.ids = ids;
    }

    @Override
    public Signal next(int textLength, long now) {
        if (textLength > 0) {
            if (announced && now - announcedAt < REFRESH_MS) return Signal.NONE;
            announced = true;
            announcedAt = now;
            return Signal.TYPING;
        }
        return announced ? Signal.STOPPED : Signal.NONE;
    }

    @Override
    public boolean announced() {
        return announced;
    }

    @Override
    public String idMessage() {
        String id = idMessage;
        if (id == null) {
            id = ids.get();
            idMessage = id;
        }
        return id;
    }

    @Override
    public void reset() {
        idMessage = null;
        announced = false;
        announcedAt = 0;
    }
}
