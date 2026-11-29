package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelExtraGroupUser;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T7.temple.ShrineLists;
import com.projectt48.T7.temple.ShrineRules;
import org.jspecify.annotations.Nullable;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The favourites and what a Shrine gives the group tabs (T8's FavouritesTest and FavouriteGroupsTest before phase 4). */
public class ShrineRulesTest {

    private static modelGroup group(@Nullable String idGroup, @Nullable enumTypeGroup type, String idUser,
                                    @Nullable enumRefActionGroupSuivi status) {
        final modelGroup group = new modelGroup();
        group.setIdGroup(idGroup);
        group.setTypeGroup(type);
        if (status != null) {
            final modelExtraGroupUser info = new modelExtraGroupUser();
            info.setUserAndStatus(idUser, status);
            group.setInfoUser(info);
        }
        return group;
    }

    private static modelRequestGroup tie(@Nullable String idGroup, String idUser, enumRefActionGroupSuivi status) {
        final modelRequestGroup tie = new modelRequestGroup();
        tie.setIdGroup(idGroup);
        tie.setIdUserRequest(idUser);
        tie.setRefActionGroupSuivi(status);
        return tie;
    }

    private static List<String> ids(List<modelGroup> groups) {
        return groups.stream().map(modelGroup::getIdGroup).toList();
    }

    @Test
    public void noFavouriteWhileTheCircleGivesNone() {
        assertFalse(ShrineRules.canAdd(List.of(), 0));
        assertEquals(List.of(), ShrineRules.toggle(List.of(), "https://b.exemple.org", 0));
        assertEquals(List.of(), ShrineRules.live(List.of("https://b.exemple.org"), List.of("https://b.exemple.org"), 0));
    }

    @Test
    public void favouritesUpToWhatTheCircleGivesAndDroppingIsAlwaysPossible() {
        List<String> chosen = ShrineRules.toggle(List.of(), "https://B.exemple.org/", 2);
        assertEquals(List.of("https://b.exemple.org"), chosen);
        chosen = ShrineRules.toggle(chosen, "https://c.exemple.org", 2);
        assertEquals("full: unchanged", chosen, ShrineRules.toggle(chosen, "https://d.exemple.org", 2));
        assertEquals(List.of("https://c.exemple.org"), ShrineRules.toggle(chosen, "https://b.exemple.org:443", 0));
        assertTrue(ShrineRules.chosen(chosen, "https://C.exemple.org/"));
        assertFalse(ShrineRules.chosen(null, "https://c.exemple.org"));
    }

    @Test
    public void theLiveOnesAreTheFirstStillVisitedWithinWhatTheCircleGives() {
        final List<String> favourites = List.of("https://b.exemple.org", "https://gone.exemple.org",
                "https://c.exemple.org", "https://d.exemple.org");
        final List<String> visited = List.of("https://d.exemple.org/", "https://c.exemple.org", "https://B.exemple.org");
        assertEquals(List.of("https://b.exemple.org", "https://c.exemple.org"), ShrineRules.live(favourites, visited, 2));
        assertEquals(List.of(), ShrineRules.live(null, visited, 2));
    }

    @Test
    public void followedAndMostFollowedAreSortedAsTheSanctuarys() {
        final List<modelGroup> followed = Arrays.asList(
                group("f1", enumTypeGroup.Public, "u-b", enumRefActionGroupSuivi.suivi),
                group("f2", enumTypeGroup.Private, "u-b", enumRefActionGroupSuivi.request),
                group("f3", enumTypeGroup.Protected, "u-b", null),
                null);
        final List<modelGroup> most = Arrays.asList(
                group("p1", enumTypeGroup.Public, "u-b", null),
                group("p2", null, "u-b", null),
                group("r1", enumTypeGroup.Protected, "u-b", null),
                group("s1", enumTypeGroup.Private, "u-b", null),
                group(null, enumTypeGroup.Public, "u-b", null));

        final ShrineLists lists = ShrineRules.split("https://B.exemple.org:443/", "u-b", followed, null, most);

        assertEquals("https://b.exemple.org", lists.server());
        assertEquals("a request is not a group followed", List.of("f1", "f3"), ids(lists.followed()));
        assertEquals(List.of("p1", "p2"), ids(lists.publics()));
        assertEquals(List.of("r1"), ids(lists.protecteds()));
        assertEquals(List.of("s1"), ids(lists.privates()));
    }

    @Test
    public void aFollowedGroupLeavesItsTypeTab() {
        // G7 (tests of 2026-11-24): a followed group shows in « Suivi » only; a request keeps the group in its tab
        final List<modelGroup> followed = Arrays.asList(
                group("p1", enumTypeGroup.Public, "u-b", enumRefActionGroupSuivi.suivi),
                group("s1", enumTypeGroup.Private, "u-b", enumRefActionGroupSuivi.request));
        final List<modelGroup> most = Arrays.asList(
                group("p1", enumTypeGroup.Public, "u-b", null),
                group("p2", enumTypeGroup.Public, "u-b", null),
                group("s1", enumTypeGroup.Private, "u-b", null));

        final ShrineLists lists = ShrineRules.split("https://b.exemple.org", "u-b", followed, null, most);

        assertEquals(List.of("p1"), ids(lists.followed()));
        assertEquals(List.of("p2"), ids(lists.publics()));
        assertEquals(List.of("s1"), ids(lists.privates()));
    }

    @Test
    public void nothingReadGivesEmptyLists() {
        final ShrineLists lists = ShrineRules.split("https://b.exemple.org", "u-b", null, null, null);
        assertEquals(0, lists.followed().size() + lists.publics().size() + lists.protecteds().size()
                + lists.privates().size() + lists.requests().size() + lists.tied().size());
    }

    @Test
    public void theRequestsWaitingForAnAnswerGoToDemandes() {
        // the account (u-b) created s1 there; another account asked to enter it, a third one was already accepted
        final List<modelGroup> followed = Arrays.asList(
                group("s1", enumTypeGroup.Private, "u-b", enumRefActionGroupSuivi.suivi),
                group("x1", enumTypeGroup.Private, "u-b", enumRefActionGroupSuivi.request));
        final List<modelRequestGroup> ties = Arrays.asList(
                tie("s1", "u-b", enumRefActionGroupSuivi.suivi),
                tie("s1", "u-c", enumRefActionGroupSuivi.request),
                tie("s1", "u-d", enumRefActionGroupSuivi.suivi),
                tie("x1", "u-b", enumRefActionGroupSuivi.request),
                tie(null, "u-e", enumRefActionGroupSuivi.request),
                null);

        final ShrineLists lists = ShrineRules.split("https://b.exemple.org", "u-b", followed, ties, null);

        assertEquals("every request waiting, as the Sanctuary's « Demandes »", List.of("s1\nu-c", "x1\nu-b"),
                lists.requests().stream().map(r -> r.getIdGroup() + "\n" + r.getIdUserRequest()).toList());
        assertEquals("the groups they name", List.of("s1", "x1"), ids(lists.tied()));
        assertEquals("a request is not a group followed", List.of("s1"), ids(lists.followed()));
    }

    @Test
    public void onlyTheAccountsOwnTiesAreKept() {
        final List<modelRequestGroup> ties = Arrays.asList(
                tie("s1", "u-b", enumRefActionGroupSuivi.suivi),
                tie("s1", "u-c", enumRefActionGroupSuivi.request),
                tie("x1", "u-b", enumRefActionGroupSuivi.request),
                tie(null, "u-b", enumRefActionGroupSuivi.banned),
                null);
        assertEquals(Map.of("s1", enumRefActionGroupSuivi.suivi, "x1", enumRefActionGroupSuivi.request),
                ShrineRules.ownTies("u-b", ties));
        assertTrue(ShrineRules.ownTies("u-b", null).isEmpty());
    }
}
