package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelExtraGroupUser;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRemovedUserForGroupWs;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.temple.TempleRules;
import org.jspecify.annotations.Nullable;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** What the events of the stream mean for the groups and profiles (defects D4, D10, D11, D12 and G7). */
public class TempleRulesTest {

    private static modelGroup group(String id, @Nullable String creator, @Nullable String me,
                                    enumRefActionGroupSuivi status) {
        final modelGroup group = new modelGroup();
        group.setIdGroup(id);
        group.setIdUser(creator);
        group.setDate(42L);
        final modelExtraGroupUser info = new modelExtraGroupUser();
        if (me != null) info.setUserAndStatus(me, status);
        group.setInfoUser(info);
        return group;
    }

    private static modelUserWs user(@Nullable String id, @Nullable String photo) {
        final modelUserWs user = new modelUserWs();
        user.setIdUser(id);
        user.setPhotoUser(photo);
        return user;
    }

    @Test
    public void aGroupTheAccountFollowsIsFollowedAndOnlyThatOne() {
        assertTrue(TempleRules.followed(group("g-1", "c", "me", enumRefActionGroupSuivi.suivi), "me"));
        assertFalse(TempleRules.followed(group("g-1", "c", "me", enumRefActionGroupSuivi.request), "me"));
        assertFalse(TempleRules.followed(group("g-1", "c", "other", enumRefActionGroupSuivi.suivi), "me"));
        assertFalse(TempleRules.followed(group("g-1", "c", null, enumRefActionGroupSuivi.suivi), "me"));
        final modelGroup withoutInfo = new modelGroup();
        withoutInfo.setIdGroup("g-2");
        assertFalse(TempleRules.followed(withoutInfo, "me"));
        assertFalse(TempleRules.followed(null, "me"));
    }

    @Test
    public void theAccountsOwnDepartureIsIgnoredOthersAreNot() {
        final modelRemovedUserForGroupWs mine = new modelRemovedUserForGroupWs();
        mine.setIdUser("me");
        final modelRemovedUserForGroupWs theirs = new modelRemovedUserForGroupWs();
        theirs.setIdUser("ben");
        assertTrue(TempleRules.ownDeparture(mine, "me"));
        assertFalse(TempleRules.ownDeparture(theirs, "me"));
        assertFalse(TempleRules.ownDeparture(null, "me"));
    }

    @Test
    public void aGroupCreatedOnAnotherDeviceOfTheAccountIsMine() {
        assertTrue(TempleRules.createdByMe(group("g-1", "me", null, enumRefActionGroupSuivi.suivi), "me"));
        assertFalse(TempleRules.createdByMe(group("g-1", "cleo", null, enumRefActionGroupSuivi.suivi), "me"));
        assertFalse(TempleRules.createdByMe(null, "me"));
    }

    @Test
    public void theRowOfTheAccountsOwnRequestWaitsInDemandes() {
        final modelRequestGroup request = TempleRules.ownRequest("g-1", "me", 7L);
        assertEquals("g-1", request.getIdGroup());
        assertEquals("me", request.getIdUserRequest());
        assertEquals(enumRefActionGroupSuivi.request, request.getRefActionGroupSuivi());
        assertEquals(7L, request.getDateRequest());
    }

    @Test
    public void theGroupTheAccountCreatedIsFollowedFromItsDate() {
        final modelRequestGroup followed =
                TempleRules.followedRow(group("g-1", "me", null, enumRefActionGroupSuivi.suivi), "me");
        assertEquals("g-1", followed.getIdGroup());
        assertEquals("me", followed.getIdUserRequest());
        assertEquals(enumRefActionGroupSuivi.suivi, followed.getRefActionGroupSuivi());
        assertEquals(42L, followed.getDateRequest());
    }

    @Test
    public void onlyProfilesWithAnIdAreKept() {
        final List<modelUserWs> kept = TempleRules.usable(Arrays.asList(user("a", null), null, user(null, "p")));
        assertEquals(1, kept.size());
        assertEquals("a", kept.get(0).getIdUser());
        assertTrue(TempleRules.usable(null).isEmpty());
    }

    @Test
    public void aPhotoIsFetchedWhenNewChangedOrMissing() {
        final Map<String, modelUserWs> known = new HashMap<>();
        known.put("same", user("same", "p1"));
        known.put("changed", user("changed", "old"));
        known.put("noAvatar", user("noAvatar", "p3"));
        final Set<String> avatars = Set.of("same", "changed");
        final List<modelUserWs> received = List.of(user("same", "p1"), user("changed", "new"), user("noAvatar", "p3"),
                user("unknown", "p4"), user("noPhoto", null), user("emptyPhoto", ""));
        final List<modelUserWs> toFetch = TempleRules.photosToFetch(received, known::get, avatars::contains);
        assertEquals(List.of("changed", "noAvatar", "unknown"), toFetch.stream().map(modelUserWs::getIdUser).toList());
    }

    @Test
    public void onlyTheMurmurFramesCarryNoGroup() {
        assertTrue(TempleRules.murmurFrame(enumWs.presCallMessageWs));
        assertTrue(TempleRules.murmurFrame(enumWs.removePresCallMessageWs));
        assertFalse(TempleRules.murmurFrame(enumWs.notificationMessageWs));
        assertFalse(TempleRules.murmurFrame(null));
    }
}
