package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.interfaces.streamListener;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/** The {@link TempleWire} of a client: its {@code stream()} and its {@code maintenance()}, read at each use. */
final class ClientWire implements TempleWire {

    private final Supplier<clientT7> client;

    ClientWire(Supplier<clientT7> client) {
        this.client = client;
    }

    @Override
    public void connect(String idUser, String device, String version, streamListener listener) {
        client.get().stream().connect(idUser, device, version, listener);
    }

    @Override
    public void close() {
        client.get().stream().close();
    }

    @Override
    public boolean send(enumWs flag, @Nullable Object model, @Nullable String actionKey) {
        return client.get().stream().send(flag, model, actionKey);
    }

    @Override
    public boolean isOpen() {
        try {
            return client.get().stream().isOpen();
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public void alertSubscription(enumAlertType type, boolean receive, modelKeyPrivateUser keys) {
        client.get().stream().alertSubscription(type, receive, keys);
    }

    @Override
    public long retryAfterMs() {
        try {
            return client.get().maintenance().retryAfterSeconds() * 1000L;
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
