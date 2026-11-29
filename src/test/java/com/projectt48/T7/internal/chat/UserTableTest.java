package com.projectt48.T7.internal.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;


import com.projectt48.T6.model.modelUserWs;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import com.projectt48.T7.chat.UserDirectory;

/**
 * L'annuaire des profils : la lecture qui ne demande rien, la demande qui ne se répète pas, l'attente
 * qui n'a lieu que sur un fil qui le peut. Le réseau, le fil d'affichage et l'horloge sont ceux du test.
 *
 * <p>T8 {@code session.StreamUserDirectoryTest} before phase 2 of HiF T8-VERS-T7.md.
 */
public class UserTableTest {

    /**
     * Un demandeur qui garde ce qu'on lui envoie.
     */
    private static final class FakeRequester implements UserDirectory.Requester {
        volatile boolean ready = true;
        final List<List<String>> sent = Collections.synchronizedList(new ArrayList<>());

        @Override
        public boolean canRequest() {
            return ready;
        }

        @Override
        public void send(List<String> idUsers) {
            sent.add(new ArrayList<>(idUsers));
        }
    }

    private static final long WAIT_MS = 400L;
    private static final long REPEAT_MS = 5000L;

    private final FakeRequester requester = new FakeRequester();
    private boolean uiThread = false;
    private long now = 100_000L;

    private UserTable directory() {
        return new UserTable(requester, () -> uiThread, () -> now, WAIT_MS, REPEAT_MS);
    }

    private static modelUserWs user(String id) {
        final modelUserWs user = new modelUserWs();
        user.setIdUser(id);
        return user;
    }

    @Test
    public void peekNeDemandeRien() {
        final UserTable directory = directory();
        assertNull(directory.peek("alice"));
        assertNull(directory.peek(null));
        assertTrue(requester.sent.isEmpty());
    }

    @Test
    public void putRangeLeProfilPourPeek() {
        final UserTable directory = directory();
        final modelUserWs alice = user("alice");
        directory.put("alice", alice);
        assertSame(alice, directory.peek("alice"));
    }

    @Test
    public void putIgnoreUnIdentifiantOuUnProfilNul() {
        final UserTable directory = directory();
        directory.put(null, user("alice"));
        directory.put("bob", null);
        assertNull(directory.peek("bob"));
        assertTrue(requester.sent.isEmpty());
    }

    @Test
    public void putAllRangeChaqueProfilSousSonIdentifiantEtIgnoreLesAutres() {
        final UserTable directory = directory();
        final modelUserWs alice = user("alice");
        directory.putAll(Arrays.asList(alice, null, new modelUserWs(), user("bob")));
        assertSame(alice, directory.peek("alice"));
        assertNotNull(directory.peek("bob"));
    }

    @Test
    public void unProfilConnuNeDemandeRien() {
        final UserTable directory = directory();
        directory.put("alice", user("alice"));
        assertNotNull(directory.await("alice"));
        assertTrue(requester.sent.isEmpty());
    }

    @Test
    public void unProfilManquantEstDemandeUneFois() {
        uiThread = true;
        final UserTable directory = directory();
        assertNull(directory.await("alice"));
        assertEquals(1, requester.sent.size());
        assertEquals(Collections.singletonList("alice"), requester.sent.get(0));
    }

    @Test
    public void sansFluxOuvertRienNePartEtOnNeCompteAucuneDemande() {
        uiThread = true;
        requester.ready = false;
        final UserTable directory = directory();
        assertNull(directory.await("alice"));
        assertTrue(requester.sent.isEmpty());

        // le flux s'ouvre : la demande n'avait pas été notée, elle part aussitôt
        requester.ready = true;
        directory.await("alice");
        assertEquals(1, requester.sent.size());
    }

    @Test
    public void uneDemandeNeSeRepeteQuApresLeDelai() {
        uiThread = true;
        final UserTable directory = directory();
        directory.await("alice");
        now += REPEAT_MS - 1;
        directory.await("alice");
        assertEquals(1, requester.sent.size());

        now += 1;
        directory.await("alice");
        assertEquals(2, requester.sent.size());
    }

    @Test
    public void requestNeDemandeQueLesProfilsManquantsSansDoublon() {
        uiThread = true;
        final UserTable directory = directory();
        directory.put("alice", user("alice"));
        directory.request(Arrays.asList("alice", "bob", null, "bob", "carol"));
        assertEquals(1, requester.sent.size());
        assertEquals(Arrays.asList("bob", "carol"), requester.sent.get(0));
    }

    @Test
    public void requestSansRienDeManquantRendLaMain() {
        final UserTable directory = directory();
        directory.request(Collections.emptyList());
        directory.put("alice", user("alice"));
        directory.request(Collections.singletonList("alice"));
        assertTrue(requester.sent.isEmpty());
    }

    @Test
    public void surLeFilDAffichageOnN_attendJamais() {
        uiThread = true;
        final UserTable directory = directory();
        final long start = System.nanoTime();
        assertNull(directory.await("alice"));
        assertTrue("l'appel a attendu", (System.nanoTime() - start) / 1_000_000L < WAIT_MS / 2);
    }

    @Test
    public void surLeFilDuFluxOnN_attendJamais() throws InterruptedException {
        final UserTable directory = directory();
        final AtomicReference<Long> waited = new AtomicReference<>();
        final Thread socket = new Thread(() -> {
            directory.setOnSocketThread(true);
            final long start = System.nanoTime();
            directory.await("alice");
            waited.set((System.nanoTime() - start) / 1_000_000L);
        });
        socket.start();
        socket.join(2000);
        assertNotNull(waited.get());
        assertTrue("le fil du flux a attendu", waited.get() < WAIT_MS / 2);
    }

    @Test
    public void unFilDeTravailAttendLaReponseQuiArrive() throws InterruptedException {
        final UserTable directory = directory();
        final AtomicReference<modelUserWs> found = new AtomicReference<>();
        final CountDownLatch asked = new CountDownLatch(1);
        final Thread worker = new Thread(() -> {
            asked.countDown();
            found.set(directory.await("alice"));
        });
        worker.start();
        assertTrue(asked.await(2, TimeUnit.SECONDS));
        // laisse l'appelant s'endormir avant de livrer le profil
        Thread.sleep(50);
        directory.put("alice", user("alice"));
        worker.join(2000);

        assertNotNull(found.get());
        assertEquals("alice", found.get().getIdUser());
    }

    @Test
    public void unProfilQuiN_arrivePasRendNullApresLeDelai() throws InterruptedException {
        final UserTable directory = directory();
        final AtomicReference<Long> waited = new AtomicReference<>();
        final AtomicReference<modelUserWs> found = new AtomicReference<>(user("sentinelle"));
        final Thread worker = new Thread(() -> {
            final long start = System.nanoTime();
            found.set(directory.await("alice"));
            waited.set((System.nanoTime() - start) / 1_000_000L);
        });
        worker.start();
        worker.join(5000);

        assertNull(found.get());
        assertNotNull(waited.get());
        assertTrue("n'a pas attendu le délai", waited.get() >= WAIT_MS - 50);
    }

    @Test
    public void clearOublieLesProfilsEtLesDemandes() {
        uiThread = true;
        final UserTable directory = directory();
        directory.put("alice", user("alice"));
        directory.await("bob");
        assertEquals(1, requester.sent.size());

        directory.clear();
        assertNull(directory.peek("alice"));

        // la demande de bob n'est plus notée : elle repart sans attendre le délai
        directory.await("bob");
        assertEquals(2, requester.sent.size());
    }
}
