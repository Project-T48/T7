package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumGroupContent;
import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.enums.enumRefReturnInsertUpdateGroupSuivi;
import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T6.model.modelRequestGroupUserWs;
import com.projectt48.T7.records.result;
import com.projectt48.T7.temple.GroupActions;
import com.projectt48.T7.temple.GroupActions.Creation;
import com.projectt48.T7.temple.GroupActions.Effect;
import org.jspecify.annotations.Nullable;
import org.junit.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The actions on the groups (HiF T8-VERS-T7.md, phase 6): HiF's answer read, what an accepted action entails (defects
 * D3, D10, D11, D17 and G7), the creation in three steps (T8's fonctionActionGroupSuivi, fonctionCreateGroup and
 * InstanceGroupCreation before phase 6).
 */
public class GroupActionsTest {

    /** HiF as the scenario sets it, recording what it was asked. */
    static final class Hif implements GroupOperations.Calls {
        final List<String> asked = new ArrayList<>();
        result<String> membership = result.success("ok");
        result<Boolean> nameTaken = result.success(false);
        result<String> create = result.success("ok");

        @Override
        public result<String> membership(String idGroup, String target, String actor, enumRefActionGroupSuivi action,
                                         long date) {
            asked.add("membership " + idGroup + " " + target + " " + actor + " " + action + " " + date);
            return membership;
        }

        @Override
        public result<Boolean> nameTaken(String name) {
            asked.add("nameTaken " + name);
            return nameTaken;
        }

        @Override
        public result<String> create(String idGroup, String idUser, String name, String description,
                                     enumTypeGroup type, String background, String tags, long date,
                                     Set<enumGroupContent> forbidden, boolean shareCity) {
            asked.add("create " + idGroup + " " + idUser + " " + name + " " + type + " " + background + " " + tags
                    + " " + shareCity);
            return create;
        }
    }

    private static modelGroup group(String id, @Nullable enumTypeGroup type, String creator) {
        final modelGroup group = new modelGroup();
        group.setIdGroup(id);
        group.setTypeGroup(type);
        group.setIdUser(creator);
        group.setName("nom " + id);
        group.setDate(42L);
        return group;
    }

    @Test
    public void hifsAnswerIsReadAndAnythingElseIsTheDefaultRefusal() {
        assertEquals(enumRefReturnInsertUpdateGroupSuivi.ok, GroupActions.outcome("ok"));
        assertEquals(enumRefReturnInsertUpdateGroupSuivi.lawnLevel, GroupActions.outcome("lawnLevel"));
        assertEquals(enumRefReturnInsertUpdateGroupSuivi.neverLand, GroupActions.outcome("whatever"));
        assertEquals(enumRefReturnInsertUpdateGroupSuivi.neverLand, GroupActions.outcome(null));

        final Hif hif = new Hif();
        assertEquals(enumRefReturnInsertUpdateGroupSuivi.ok,
                GroupOperations.membership(hif, "g1", "ben", "cleo", enumRefActionGroupSuivi.suivi, 7L));
        assertEquals(List.of("membership g1 ben cleo suivi 7"), hif.asked);
        hif.membership = result.failure("unreachable");
        assertEquals("a failure is refused", enumRefReturnInsertUpdateGroupSuivi.neverLand,
                GroupOperations.membership(hif, "g1", "ben", "cleo", enumRefActionGroupSuivi.suivi, 7L));
    }

    @Test
    public void followingAnOpenGroupIsAnnouncedAndKept() {
        assertEquals(EnumSet.of(Effect.ANNOUNCE_JOIN), GroupActions.effects(group("g1", enumTypeGroup.Public, "cleo"),
                enumRefActionGroupSuivi.suivi, "ben", "ben", true));
        assertEquals(EnumSet.of(Effect.ANNOUNCE_JOIN), GroupActions.effects(group("g1", enumTypeGroup.Protected, "cleo"),
                enumRefActionGroupSuivi.suivi, "ben", "ben", true));
    }

    @Test
    public void theAccountsOwnRequestToAPrivateGroupIsToldAndWaitsInDemandes() {
        assertEquals(EnumSet.of(Effect.ANNOUNCE_PRIVATE_ACTION, Effect.OWN_REQUEST_WAITS),
                GroupActions.effects(group("g1", enumTypeGroup.Private, "cleo"), enumRefActionGroupSuivi.request,
                        "ben", "ben", true));
    }

    @Test
    public void theCreatorsAnswerToARequestIsTold() {
        // defect D3: an acceptance, a ban or a removal of another account
        for (enumRefActionGroupSuivi action : List.of(enumRefActionGroupSuivi.suivi, enumRefActionGroupSuivi.banned,
                enumRefActionGroupSuivi.delete)) {
            assertEquals(EnumSet.of(Effect.ANNOUNCE_PRIVATE_ACTION),
                    GroupActions.effects(group("g1", enumTypeGroup.Private, "cleo"), action, "cleo", "ben", true));
        }
    }

    @Test
    public void theCreatorFollowingTheirOwnPrivateGroupConnectsIt() {
        // defect D11: nothing connected the group just created
        assertEquals(EnumSet.of(Effect.CONNECT_OWN_PRIVATE_GROUP),
                GroupActions.effects(group("g1", enumTypeGroup.Private, "cleo"), enumRefActionGroupSuivi.suivi,
                        "cleo", "cleo", true));
    }

    @Test
    public void aGroupTheAccountLeftGoes() {
        // G7 and D17
        assertEquals(EnumSet.of(Effect.LEFT), GroupActions.effects(group("g1", enumTypeGroup.Public, "cleo"),
                enumRefActionGroupSuivi.delete, "ben", "ben", true));
        assertTrue(GroupActions.effects(group(null, enumTypeGroup.Public, "cleo"), enumRefActionGroupSuivi.delete,
                "ben", "ben", true).isEmpty());
    }

    @Test
    public void aShrinesGroupOnlyChangesItsOwnTieAndWhatTheAccountJoined() {
        assertEquals(EnumSet.of(Effect.SHRINE_TIE, Effect.SHRINE_JOINED),
                GroupActions.effects(group("g1", enumTypeGroup.Public, "cleo"), enumRefActionGroupSuivi.suivi,
                        "ben", "ben", false));
        assertEquals(EnumSet.of(Effect.SHRINE_TIE), GroupActions.effects(group("g1", enumTypeGroup.Private, "cleo"),
                enumRefActionGroupSuivi.request, "ben", "ben", false));
        assertTrue("an answer to someone else's request: nothing of the Sanctuary's",
                GroupActions.effects(group("g1", enumTypeGroup.Private, "cleo"), enumRefActionGroupSuivi.suivi,
                        "cleo", "ben", false).isEmpty());
    }

    @Test
    public void theAnnouncementsCarryWhatHifAndTheOthersRead() {
        final modelGroup group = group("g1", enumTypeGroup.Public, "cleo");
        group.setBackground("/bg.jpg");
        group.getInfoUser().setNbUser(3);
        final modelGroup announced = GroupActions.joinAnnouncement(group, 99L);
        assertEquals("g1", announced.getIdGroup());
        assertEquals("cleo", announced.getIdUser());
        assertEquals(4, announced.getInfoUser().getNbUser());
        assertEquals("/bg.jpg", announced.getBackground());
        assertEquals(Long.valueOf(99L), announced.getDate());

        final modelRequestGroup row = GroupActions.joinRow(group, 99L);
        assertEquals("g1", row.getIdGroup());
        assertEquals(enumRefActionGroupSuivi.suivi, row.getRefActionGroupSuivi());
        assertEquals(99L, row.getDateRequest());

        final modelRequestGroupUserWs told = GroupActions.privateAction("g1", "cleo", "ben",
                enumRefActionGroupSuivi.banned, "kp");
        assertEquals("cleo", told.getIdUserCreatorRequest());
        assertEquals("ben", told.getIdUserInsert());
        assertEquals("kp", told.getKeyRequestGroupUserWs());
    }

    @Test
    public void aGroupIsCreatedWhenItsNameIsFreeWithTheDefaultBackground() {
        final Hif hif = new Hif();
        final modelGroup group = group("g1", enumTypeGroup.Private, "main-id");
        group.setTags(new ArrayList<>(List.of("a", "b")));
        final Creation created = GroupOperations.create(hif, group, "shrine-id", true, true);
        assertTrue(created.created());
        assertNull(created.refusal());
        assertEquals(GroupActions.DEFAULT_BACKGROUND, created.background());
        assertEquals("the creator is the account there", "shrine-id", group.getIdUser());
        assertEquals(List.of("nameTaken nom g1",
                "create g1 shrine-id nom g1 Private " + GroupActions.DEFAULT_BACKGROUND + " a,b true",
                "membership g1 shrine-id shrine-id suivi 42"), hif.asked);
        assertEquals("the background of the group is not touched", "", group.getBackground());
    }

    @Test
    public void theSanctuaryLetsTheCreatorFollowThroughTheAction() {
        final Hif hif = new Hif();
        final modelGroup group = group("g1", enumTypeGroup.Public, "cleo");
        group.setBackground("/picked.jpg");
        final Creation created = GroupOperations.create(hif, group, "cleo", false, false);
        assertTrue(created.created());
        assertEquals("/picked.jpg", created.background());
        assertEquals("the creator follows through the action, with its effects", 2, hif.asked.size());
    }

    @Test
    public void aTakenNameOrAFailureRefusesTheCreation() {
        final Hif hif = new Hif();
        hif.nameTaken = result.success(true);
        assertEquals(GroupActions.NAME_TAKEN, GroupOperations.create(hif, group("g1", null, "c"), "c", false, false)
                .refusal());
        assertEquals("nothing recorded", 1, hif.asked.size());

        hif.nameTaken = result.failure("unreachable");
        assertEquals("unreachable", GroupOperations.nameRefusal(hif, "nom"));

        hif.nameTaken = result.success(false);
        hif.create = result.failure(GroupActions.NAME_TAKEN);
        hif.asked.clear();
        final Creation late = GroupOperations.create(hif, group("g1", null, "c"), "c", false, true);
        assertEquals("taken between the check and the creation", GroupActions.NAME_TAKEN, late.refusal());
        assertFalse("nothing followed", hif.asked.stream().anyMatch(call -> call.startsWith("membership")));
    }
}
