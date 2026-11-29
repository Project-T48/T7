package com.projectt48.T7.internal.identity;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.identity.ExodusFlow;
import com.projectt48.T7.identity.ExodusMove;
import com.projectt48.T7.internal.host.Stored;
import com.projectt48.T7.records.migrationExport;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

import static com.projectt48.T7.internal.identity.Answers.reason;
import static com.projectt48.T7.internal.identity.Answers.succeeded;

/** The {@link ExodusFlow}, its signed move kept in the host's store under {@link ExodusFlow#STORE_KEY}. */
public final class ExodusRun implements ExodusFlow {

    private final OldMaster oldMaster;
    private final Function<String, NewServer> servers;
    private final Stored<ExodusFile> stored;

    public ExodusRun(OldMaster oldMaster, Function<String, NewServer> servers, Store store, Journal journal) {
        this.oldMaster = oldMaster;
        this.servers = servers;
        this.stored = Stored.of(store, STORE_KEY, ExodusFile.class, journal);
    }

    @Override
    public @Nullable ExodusMove pending() {
        final @Nullable ExodusFile file = stored.load();
        return file == null ? null : file.move();
    }

    @Override
    public void run(String newServer, String password, String newPassword, Progress progress) {
        run(newServer, password, null, newPassword, progress);
    }

    @Override
    public void run(String newServer, String password, @Nullable String otp, String newPassword, Progress progress) {
        final @Nullable ExodusMove kept = pending();
        if (kept != null) {
            finish(kept, progress);
            return;
        }
        final NewServer target = servers.apply(newServer);

        progress.step(Step.IDENTITY);
        final result<List<String>> identityFile = oldMaster.leaveIdentity();
        if (!succeeded(identityFile)) {
            progress.failed(Step.IDENTITY, reason(identityFile));
            return;
        }
        progress.step(Step.TOKEN);
        final result<List<String>> token = target.arrive(identityFile.value());
        if (!succeeded(token)) {
            progress.failed(Step.TOKEN, reason(token));
            return;
        }
        progress.step(Step.EXPORT);
        final result<migrationExport> export = oldMaster.leave(token.value(), password, otp);
        if (!succeeded(export)) {
            progress.failed(Step.EXPORT, reason(export));
            return;
        }
        progress.step(Step.RECEIPT);
        final result<List<String>> receipt = target.receive(export.value().documents(), export.value().code(),
                newPassword);
        if (!succeeded(receipt)) {
            progress.failed(Step.RECEIPT, reason(receipt));
            return;
        }
        progress.step(Step.MOVE);
        result<List<String>> move = oldMaster.depart(receipt.value());
        if (!succeeded(move)) {
            // the move may well be signed and its answer lost: the old master erased the account, the receipt asks
            final result<List<String>> again = oldMaster.departed(receipt.value());
            if (succeeded(again)) {
                move = again;
            } else {
                progress.failed(Step.MOVE, reason(move));
                return;
            }
        }
        final ExodusMove signed = new ExodusMove(newServer, move.value());
        // the old master let go: the move is kept before the new server is asked to take it
        stored.save(new ExodusFile(signed));
        finish(signed, progress);
    }

    @Override
    public void finish(ExodusMove move, Progress progress) {
        progress.step(Step.COMPLETE);
        final result<String> taken = servers.apply(move.server()).complete(move.documents());
        if (!succeeded(taken)) {
            // kept: the next attempt (this screen, or the next start of the client) carries it again
            progress.failed(Step.COMPLETE, reason(taken));
            return;
        }
        stored.remove();
        progress.done(move.server());
    }
}
