package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T7.interfaces.streamListener;
import org.jspecify.annotations.Nullable;

/** The stream of the Temple as {@link TempleCore} uses it: the real one over a client, a fake in the tests. */
interface TempleWire {

    void connect(String idUser, String device, String version, streamListener listener);

    void close();

    /** @return false when the stream is not open */
    boolean send(enumWs flag, @Nullable Object model, @Nullable String actionKey);

    /** Whether the transport is open (a stream that only received an unreadable message still is). */
    boolean isOpen();

    void alertSubscription(enumAlertType type, boolean receive, modelKeyPrivateUser keys);

    /** When the Temple under maintenance said to call again, in milliseconds; 0 when it did not say. */
    long retryAfterMs();
}
