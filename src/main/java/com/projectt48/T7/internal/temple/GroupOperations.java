package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumGroupContent;
import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.enums.enumRefReturnInsertUpdateGroupSuivi;
import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.records.result;
import com.projectt48.T7.temple.GroupActions;
import com.projectt48.T7.temple.GroupActions.Creation;
import org.jspecify.annotations.Nullable;

import java.util.Set;

/** The calls behind {@link GroupActions}. */
public final class GroupOperations {

    /** The calls to HiF the operations make: a client's {@code groups()}, a fake in the tests. */
    interface Calls {
        result<String> membership(String idGroup, String target, String actor, enumRefActionGroupSuivi action, long date);

        result<Boolean> nameTaken(String name);

        result<String> create(String idGroup, String idUser, String name, String description, enumTypeGroup type,
                              String background, String tags, long date, Set<enumGroupContent> forbidden,
                              boolean shareCity);

        static Calls of(clientT7 client) {
            return new Calls() {
                @Override
                public result<String> membership(String idGroup, String target, String actor,
                                                 enumRefActionGroupSuivi action, long date) {
                    return client.groups().membershipAction(idGroup, target, actor, action, date);
                }

                @Override
                public result<Boolean> nameTaken(String name) {
                    return client.groups().nameTaken(name);
                }

                @Override
                public result<String> create(String idGroup, String idUser, String name, String description,
                                             enumTypeGroup type, String background, String tags, long date,
                                             Set<enumGroupContent> forbidden, boolean shareCity) {
                    return client.groups().create(idGroup, idUser, name, description, type, background, tags, date,
                            forbidden, shareCity);
                }
            };
        }
    }

    private GroupOperations() {
    }

    public static enumRefReturnInsertUpdateGroupSuivi membership(clientT7 client, String idGroup, String target,
                                                                 String actor, enumRefActionGroupSuivi action,
                                                                 long date) {
        return membership(Calls.of(client), idGroup, target, actor, action, date);
    }

    public static enumRefReturnInsertUpdateGroupSuivi membership(clientT7 client, String idGroup, String target,
                                                                 String actor, enumRefActionGroupSuivi action,
                                                                 long date, @Nullable String reason) {
        final result<String> answer = client.groups().membershipAction(idGroup, target, actor, action, date, reason);
        if (!answer.successful()) return enumRefReturnInsertUpdateGroupSuivi.neverLand;
        return GroupDecisions.outcome(answer.value());
    }

    static enumRefReturnInsertUpdateGroupSuivi membership(Calls calls, String idGroup, String target, String actor,
                                                          enumRefActionGroupSuivi action, long date) {
        final result<String> answer = calls.membership(idGroup, target, actor, action, date);
        if (!answer.successful()) return enumRefReturnInsertUpdateGroupSuivi.neverLand;
        return GroupDecisions.outcome(answer.value());
    }

    public static @Nullable String nameRefusal(clientT7 client, String name) {
        return nameRefusal(Calls.of(client), name);
    }

    static @Nullable String nameRefusal(Calls calls, String name) {
        final result<Boolean> taken = calls.nameTaken(name);
        if (!taken.successful()) return taken.reason();
        return Boolean.TRUE.equals(taken.value()) ? GroupActions.NAME_TAKEN : null;
    }

    public static Creation record(clientT7 client, modelGroup group, String idUser, boolean shareCity,
                                  boolean creatorFollows) {
        return record(Calls.of(client), group, idUser, shareCity, creatorFollows);
    }

    static Creation record(Calls calls, modelGroup group, String idUser, boolean shareCity, boolean creatorFollows) {
        final String background = GroupDecisions.background(group.getBackground());
        final String tags = group.getTags() == null ? "" : String.join(",", group.getTags());
        // the creator is the account THERE: the Sanctuary's id means nothing on a Shrine
        group.setIdUser(idUser);
        final result<String> created = calls.create(group.getIdGroup(), idUser, group.getName(), group.getDescriptif(),
                group.getTypeGroup(), background, tags, group.getDate(), group.getForbiddenContent(), shareCity);
        if (!created.successful()) {
            // the name (or the id) was taken between the check and the creation: HiF says it
            final @Nullable String reason = created.reason();
            return new Creation(reason == null ? "error" : reason, background);
        }
        if (creatorFollows) {
            // without it the group is not in the creator's lists there; a refusal leaves the group standing
            calls.membership(group.getIdGroup(), idUser, idUser, enumRefActionGroupSuivi.suivi, group.getDate());
        }
        return new Creation(null, background);
    }

    public static Creation create(clientT7 client, modelGroup group, String idUser, boolean shareCity,
                                  boolean creatorFollows) {
        return create(Calls.of(client), group, idUser, shareCity, creatorFollows);
    }

    static Creation create(Calls calls, modelGroup group, String idUser, boolean shareCity, boolean creatorFollows) {
        final @Nullable String refused = nameRefusal(calls, group.getName());
        if (refused != null) return new Creation(refused, GroupDecisions.background(group.getBackground()));
        return record(calls, group, idUser, shareCity, creatorFollows);
    }
}
