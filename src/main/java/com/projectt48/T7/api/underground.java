package com.projectt48.T7.api;

import com.projectt48.T7.internal.net.ContentsWatch;
import org.jspecify.annotations.Nullable;

/**
 * The side this account is on (HiF 2.0.0-beta-150, UNDERGROUND.md §6.3): the contents of everyone, or the Underground when
 * it is in the last tier, the 13th circle, on a HiF that turned the system of the banished on. HiF says it at every answer
 * and when it closes the stream of an account that changed sides.
 *
 * <p>Nothing of one side exists on the other: when {@link Listener#moved} comes, the host forgets the groups, the messages
 * and the keys it holds, and reads everything again. The session stays valid.
 */
public final class underground {

    /** Told when the account changed sides since this client first read something. */
    @FunctionalInterface
    public interface Listener {

        /**
         * On the thread of the call or of the stream that learned it, once per change.
         *
         * @param inside true when the account just entered the Underground, false when it came out
         */
        void moved(boolean inside);
    }

    private final ContentsWatch watch;

    underground(ContentsWatch watch) {
        this.watch = watch;
    }

    /** Is the account in the Underground, as HiF last said it? False before the first answer, and from an older HiF. */
    public boolean inside() {
        return watch.inside();
    }

    /** Plugs the listener; {@code null} unplugs. */
    public void listener(@Nullable Listener listener) {
        watch.listener(listener == null ? null : listener::moved);
    }
}
