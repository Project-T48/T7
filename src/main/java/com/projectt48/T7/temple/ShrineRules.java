package com.projectt48.T7.temple;

import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T7.internal.temple.ShrineChoices;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * The rules of the Shrines, the favourite instances, decided without a device (HiF T8-VERS-T7.md, phase 4;
 * APRES-TESTS.md §20, owner, 2026-11-17): the secondary servers followed in real time, as many as the account's circle
 * gives (« connexions en temps réel », bought on the master); every other instance is read by HTTP only.
 *
 * <p>T8 {@code Favourites}, {@code FavouriteGroups.split} and {@code InstanceSessions.ties} before phase 4.
 */
public interface ShrineRules {

    /** May one more favourite be chosen, the circle giving {@code allowed}? */
    static boolean canAdd(List<String> favourites, int allowed) {
        return ShrineChoices.canAdd(favourites, allowed);
    }

    /**
     * Chooses or drops {@code server}: dropped when chosen (always possible), chosen when the circle allows one more,
     * otherwise unchanged.
     */
    static List<String> toggle(List<String> favourites, String server, int allowed) {
        return ShrineChoices.toggle(favourites, server, allowed);
    }

    /**
     * The favourites that get their stream: those still among the instances visited, the first {@code allowed} in the
     * order chosen (a circle that gives fewer than before leaves the last ones on HTTP).
     */
    static List<String> live(@Nullable List<String> favourites, Collection<String> instances, int allowed) {
        return ShrineChoices.live(favourites, instances, allowed);
    }

    /** Is {@code server} among the favourites? */
    static boolean chosen(@Nullable List<String> favourites, String server) {
        return ShrineChoices.chosen(favourites, server);
    }

    /**
     * The groups the account follows on that Shrine (its status « suivi », or none said), and the most followed ones by
     * type, as the Sanctuary's are sorted; a followed group shows in « Suivi » only (G7 of the tests of 2026-11-24).
     *
     * @param ties the ties {@code followedBy} gave there: its own and the requests to its groups
     */
    static ShrineLists split(String server, String idUser, @Nullable List<modelGroup> followed,
                             @Nullable List<modelRequestGroup> ties, @Nullable List<modelGroup> most) {
        return ShrineChoices.split(server, idUser, followed, ties, most);
    }

    /**
     * The account's own ties to groups there (followed, asked, refused, banned), by group, out of the ties
     * {@code followedBy} gave: the others' ties are requests to its groups.
     */
    static Map<String, enumRefActionGroupSuivi> ownTies(String idUser, @Nullable List<modelRequestGroup> ties) {
        return ShrineChoices.ownTies(idUser, ties);
    }
}
