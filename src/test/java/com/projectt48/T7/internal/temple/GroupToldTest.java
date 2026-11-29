package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelRequestGroupUserWs;

import com.projectt48.T7.temple.GroupActions;
import org.junit.Test;

import static com.projectt48.T7.temple.GroupActions.Told.ACCEPTED;
import static com.projectt48.T7.temple.GroupActions.Told.ANSWERED;
import static com.projectt48.T7.temple.GroupActions.Told.EXCLUDED;
import static com.projectt48.T7.temple.GroupActions.Told.IGNORE;
import static com.projectt48.T7.temple.GroupActions.Told.LEFT;
import static com.projectt48.T7.temple.GroupActions.Told.REQUEST_RECEIVED;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Defect D3 (HiF TEST-APPAREIL.md, 2026-11-23): what a private group action told by the stream means for the account
 * (T8's PrivateGroupActionsTest before phase 6).
 */
public class GroupToldTest {

    private static final String BEN = "hif1itcy7vw35nqsxsw7mt5iyo2xtfxa3iz4376kpycf3v262lqproca";
    private static final String CLEO = "hif13nda6qski55fnzxc42r2oa2gfsf2jzezovisbhcsc2365qxsvwtq";
    private static final String ANA = "hif1pp26z4prt6chosrmuegnpevh5zpojvig27efdcrsvwvotlse44dq";

    @Test
    public void theCreatorReceivesTheRequest() {
        assertEquals(REQUEST_RECEIVED, GroupActions.told(CLEO, action(BEN, BEN, enumRefActionGroupSuivi.request)));
    }

    @Test
    public void theRequesterIgnoresItsOwnRequest() {
        assertEquals(IGNORE, GroupActions.told(BEN, action(BEN, BEN, enumRefActionGroupSuivi.request)));
    }

    @Test
    public void theRequesterLearnsItIsAccepted() {
        assertEquals(ACCEPTED, GroupActions.told(BEN, action(CLEO, BEN, enumRefActionGroupSuivi.suivi)));
    }

    @Test
    public void theCreatorsAnswerReachesHerOtherDevice() {
        // Cleo accepts on the Pixel: the medium's row in « Demandes » takes the answer too
        assertEquals(ANSWERED, GroupActions.told(CLEO, action(CLEO, BEN, enumRefActionGroupSuivi.suivi)));
        assertEquals(ANSWERED, GroupActions.told(CLEO, action(CLEO, BEN, enumRefActionGroupSuivi.banned)));
        assertEquals(IGNORE, GroupActions.told(CLEO, action(CLEO, CLEO, enumRefActionGroupSuivi.suivi)));
    }

    /** Defect D17 (tests of 2026-11-25): HiF tells every device of the account that it left the group. */
    @Test
    public void theAccountThatLeftTakesTheGroupOutOnEveryDevice() {
        assertEquals(LEFT, GroupActions.told(BEN, action(BEN, BEN, enumRefActionGroupSuivi.delete)));
        // another account's departure, or its own request, is nothing to this one
        assertEquals(IGNORE, GroupActions.told(CLEO, action(BEN, BEN, enumRefActionGroupSuivi.delete)));
        assertEquals(IGNORE, GroupActions.told(BEN, action(BEN, BEN, enumRefActionGroupSuivi.request)));
        // the creator taking a member out stays an answer on its devices, an exclusion on the member's
        assertEquals(ANSWERED, GroupActions.told(CLEO, action(CLEO, BEN, enumRefActionGroupSuivi.delete)));
    }

    @Test
    public void aBanOrARemovalExcludesTheMemberAimedAt() {
        assertEquals(EXCLUDED, GroupActions.told(BEN, action(CLEO, BEN, enumRefActionGroupSuivi.banned)));
        assertEquals(EXCLUDED, GroupActions.told(BEN, action(CLEO, BEN, enumRefActionGroupSuivi.delete)));
    }

    @Test
    public void anActionOnSomeoneElseChangesNothing() {
        assertEquals(IGNORE, GroupActions.told(ANA, action(CLEO, BEN, enumRefActionGroupSuivi.banned)));
        // a staff member acting in Cleo's group: Cleo is told, nothing of hers changes here
        assertEquals(IGNORE, GroupActions.told(CLEO, action(ANA, BEN, enumRefActionGroupSuivi.banned)));
    }

    @Test
    public void aRequestForSomeoneElseIsNotARequest() {
        assertEquals(IGNORE, GroupActions.told(CLEO, action(ANA, BEN, enumRefActionGroupSuivi.request)));
    }

    @Test
    public void incompleteActionsAreIgnored() {
        assertEquals(IGNORE, GroupActions.told(null, action(BEN, BEN, enumRefActionGroupSuivi.request)));
        assertEquals(IGNORE, GroupActions.told(CLEO, null));
        assertEquals(IGNORE, GroupActions.told(CLEO, action(BEN, BEN, null)));
        final modelRequestGroupUserWs noGroup = action(BEN, BEN, enumRefActionGroupSuivi.request);
        noGroup.setIdGroup("");
        assertEquals(IGNORE, GroupActions.told(CLEO, noGroup));
        assertEquals(IGNORE, GroupActions.told(BEN, action(CLEO, BEN, enumRefActionGroupSuivi.lawnLevel)));
    }

    @Test
    public void theCreatorsAcceptanceAndBanAreTold() {
        // the test compared Ben with the creator: Cleo's acceptance of 16:09 never left (2026-11-23)
        assertTrue(GroupActions.announced(enumTypeGroup.Private, enumRefActionGroupSuivi.suivi, CLEO, BEN));
        assertTrue(GroupActions.announced(enumTypeGroup.Private, enumRefActionGroupSuivi.banned, CLEO, BEN));
        assertTrue(GroupActions.announced(enumTypeGroup.Private, enumRefActionGroupSuivi.delete, CLEO, BEN));
        assertTrue(GroupActions.announced(enumTypeGroup.Private, enumRefActionGroupSuivi.request, BEN, BEN));
    }

    @Test
    public void followingOnesOwnGroupOrAnotherTypeIsNotTold() {
        assertFalse(GroupActions.announced(enumTypeGroup.Private, enumRefActionGroupSuivi.suivi, CLEO, CLEO));
        assertFalse(GroupActions.announced(enumTypeGroup.Public, enumRefActionGroupSuivi.suivi, CLEO, BEN));
        assertFalse(GroupActions.announced(enumTypeGroup.Protected, enumRefActionGroupSuivi.request, BEN, BEN));
        assertFalse(GroupActions.announced(enumTypeGroup.Private, null, CLEO, BEN));
        assertFalse(GroupActions.announced(enumTypeGroup.Private, enumRefActionGroupSuivi.suivi, null, BEN));
        assertFalse(GroupActions.announced(enumTypeGroup.Private, enumRefActionGroupSuivi.lawnLevel, CLEO, BEN));
    }

    private static modelRequestGroupUserWs action(String actor, String target, enumRefActionGroupSuivi kind) {
        final modelRequestGroupUserWs action = new modelRequestGroupUserWs();
        action.setIdGroup("dzBtp-KODO-MCYM");
        action.setIdUserCreatorRequest(actor);
        action.setIdUserInsert(target);
        action.setRefActionGroupSuivi(kind);
        return action;
    }
}
