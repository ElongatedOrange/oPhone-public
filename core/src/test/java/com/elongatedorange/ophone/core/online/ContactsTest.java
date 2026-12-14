package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.elongatedorange.ophone.protocol.C2S;
import com.elongatedorange.ophone.protocol.Availability;
import com.elongatedorange.ophone.protocol.ContactState;
import com.elongatedorange.ophone.protocol.ErrorCode;
import com.elongatedorange.ophone.protocol.S2C;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContactsTest {
    private static final UUID F = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    private static final UUID I = UUID.fromString("00000000-0000-0000-0000-0000000000f2");
    private static final UUID O = UUID.fromString("00000000-0000-0000-0000-0000000000f3");
    private static final UUID X = UUID.fromString("00000000-0000-0000-0000-0000000000f4");
    private static final UUID BL = UUID.fromString("00000000-0000-0000-0000-0000000000f5");

    @TempDir Path dir;
    private OnlineHarness h;
    private Contacts contacts;

    @BeforeEach
    void setUp() {
        h = new OnlineHarness(dir);
        contacts = h.online.contacts();
        h.login();
    }

    private void snapshot() {
        S2C.Contact friend = new S2C.Contact(F, "Alex", ContactState.FRIEND);
        S2C.Contact incoming = new S2C.Contact(I, "Sam", ContactState.INCOMING);
        S2C.Contact outgoing = new S2C.Contact(O, "Kim", ContactState.OUTGOING);
        S2C.Contact typed = new S2C.Contact(null, "typed_name", ContactState.OUTGOING);
        S2C.Contact blankFriend = new S2C.Contact(X, "", ContactState.FRIEND);
        h.receive(new S2C.Contacts(List.of(friend, incoming, outgoing, typed, blankFriend)));
        h.receive(new S2C.Blocked(List.of(new S2C.Contact(BL, "Pat", ContactState.FRIEND))));
    }

    @Test
    void snapshotSplitsByState() {
        snapshot();
        assertEquals(List.of(new S2C.Contact(F, "Alex", ContactState.FRIEND),
                new S2C.Contact(X, "", ContactState.FRIEND)), contacts.friends());
        assertEquals(List.of(new S2C.Contact(I, "Sam", ContactState.INCOMING)), contacts.incoming());
        assertEquals(List.of(new S2C.Contact(O, "Kim", ContactState.OUTGOING),
                new S2C.Contact(null, "typed_name", ContactState.OUTGOING)), contacts.outgoing());
        assertEquals(List.of(new S2C.Contact(BL, "Pat", ContactState.FRIEND)), contacts.blocked());
        assertEquals(Optional.of("Alex"), contacts.nameOf(F));
        assertEquals(Optional.of("Pat"), contacts.nameOf(BL));
        assertEquals(Optional.empty(), contacts.nameOf(X), "a blanked name is unknown");
        assertEquals(Optional.empty(), contacts.nameOf(UUID.randomUUID()));

        h.receive(new S2C.Contacts(List.of()));
        assertTrue(contacts.friends().isEmpty());
        assertTrue(contacts.incoming().isEmpty());
    }

    @Test
    void requestSendsContactRequest() {
        contacts.request("Alex_1");
        C2S last = h.transport.lastSent();
        assertTrue(last instanceof C2S.ContactRequest r && r.name().equals("Alex_1") && r.id() > 0, last.toString());

        contacts.accept(I);
        assertTrue(h.transport.lastSent() instanceof C2S.ContactAccept a && a.uuid().equals(I));
        contacts.decline(I);
        assertTrue(h.transport.lastSent() instanceof C2S.ContactDecline d && d.uuid().equals(I));
        contacts.remove(F);
        assertTrue(h.transport.lastSent() instanceof C2S.ContactRemove r && r.uuid().equals(F));
        contacts.block(F);
        assertTrue(h.transport.lastSent() instanceof C2S.Block b && b.uuid().equals(F));
        contacts.unblock(F);
        assertTrue(h.transport.lastSent() instanceof C2S.Unblock u && u.uuid().equals(F));
    }

    @Test
    void errorFromServerIsExposedThenCleared() {
        contacts.request("Alex");
        int id = ((C2S.ContactRequest) h.transport.lastSent()).id();
        h.receive(new S2C.Error(id + 1000, ErrorCode.BAD_REQUEST));
        h.receive(new S2C.Error(0, ErrorCode.BAD_REQUEST));
        assertEquals(Optional.empty(), contacts.lastError());

        h.receive(new S2C.Error(id, ErrorCode.RATE_LIMITED));
        assertEquals(Optional.of(ErrorCode.RATE_LIMITED), contacts.lastError());

        contacts.accept(I);
        int next = ((C2S.ContactAccept) h.transport.lastSent()).id();
        assertEquals(Optional.of(ErrorCode.RATE_LIMITED), contacts.lastError());
        h.receive(new S2C.Ok(next));
        assertEquals(Optional.empty(), contacts.lastError());
    }

    @Test
    void snapshotIsKeptOfflineButClearedOnAccountChangeOrDeletion() {
        snapshot();
        h.transport.drop();
        assertEquals(OnlineStatus.CONNECTING, h.online.status());
        assertEquals(2, contacts.friends().size());

        h.tick(20);
        h.transport.open();
        h.receive(new S2C.Welcome(OnlineHarness.ME, "Me", "tok"));
        assertEquals(2, contacts.friends().size(), "same account: kept");

        h.transport.drop();
        h.tick(40);
        h.transport.open();
        h.receive(new S2C.Welcome(UUID.randomUUID(), "Other", "tok2"));
        assertTrue(contacts.friends().isEmpty(), "another account sees nothing of the first");
        assertTrue(contacts.blocked().isEmpty());

        snapshot();
        h.receive(new S2C.Closing(S2C.Closing.Reason.DELETED));
        assertTrue(contacts.friends().isEmpty());
        assertTrue(contacts.blocked().isEmpty());
    }

    private int lastRequestId() {
        return h.sent(C2S.ContactRequest.class).getLast().id();
    }

    @Test
    void requestOutcomeIsPendingUntilItsOwnAnswer() {
        assertEquals(Contacts.RequestOutcome.NONE, contacts.lastRequest());
        contacts.request("Alex_1");
        assertEquals(Contacts.RequestOutcome.PENDING, contacts.lastRequest());
        h.receive(new S2C.Ok(lastRequestId() + 100));
        assertEquals(Contacts.RequestOutcome.PENDING, contacts.lastRequest(), "another id is not its answer");
        h.receive(new S2C.Ok(lastRequestId()));
        assertEquals(Contacts.RequestOutcome.SENT, contacts.lastRequest());
        contacts.resetLastRequest();
        assertEquals(Contacts.RequestOutcome.NONE, contacts.lastRequest());
    }

    @Test
    void requestErrorsOtherThanOwnLimitsCountAsSent() {
        for (ErrorCode code : ErrorCode.values()) {
            contacts.request("Name_" + code.ordinal());
            h.receive(new S2C.Error(lastRequestId(), code));
            boolean own = code == ErrorCode.RATE_LIMITED || code == ErrorCode.LIMIT_REACHED;
            assertEquals(own ? Contacts.RequestOutcome.FAILED : Contacts.RequestOutcome.SENT, contacts.lastRequest(),
                    code.toString());
        }
    }

    @Test
    void otherActionsNeverChangeTheRequestOutcome() {
        contacts.accept(I);
        h.receive(new S2C.Error(h.sent(C2S.ContactAccept.class).getLast().id(), ErrorCode.RATE_LIMITED));
        assertEquals(Contacts.RequestOutcome.NONE, contacts.lastRequest());

        contacts.request("Alex_1");
        contacts.block(F);
        h.receive(new S2C.Error(h.sent(C2S.Block.class).getLast().id(), ErrorCode.LIMIT_REACHED));
        assertEquals(Contacts.RequestOutcome.PENDING, contacts.lastRequest());
        assertEquals(Optional.of(ErrorCode.LIMIT_REACHED), contacts.lastError(), "lastError is unchanged");
    }

    @Test
    void aPendingRequestLostWithTheConnectionFails() {
        contacts.request("Alex_1");
        h.transport.drop();
        assertEquals(Contacts.RequestOutcome.FAILED, contacts.lastRequest());

        contacts.request("Alex_2");
        assertEquals(Contacts.RequestOutcome.FAILED, contacts.lastRequest(), "a request that cannot be sent fails");
    }

    @Test
    void anAnsweredRequestStaysAnsweredWhenTheConnectionDrops() {
        contacts.request("Alex_1");
        h.receive(new S2C.Ok(lastRequestId()));
        h.transport.drop();
        assertEquals(Contacts.RequestOutcome.SENT, contacts.lastRequest());
    }

    @Test
    void friendsStatusesFollowTheServerAndAreForgottenOffline() {
        snapshot();
        assertEquals(Availability.OFFLINE, contacts.availability(F), "unknown until told");
        h.receive(new S2C.ContactStatus(F, Availability.ONLINE));
        assertEquals(Availability.ONLINE, contacts.availability(F));
        h.receive(new S2C.ContactStatus(F, Availability.IN_CALL));
        assertEquals(Availability.IN_CALL, contacts.availability(F));
        h.receive(new S2C.ContactStatus(I, Availability.ONLINE));
        assertEquals(Availability.OFFLINE, contacts.availability(I), "only friends have a status");
        assertEquals(Availability.OFFLINE, contacts.availability(null));
        h.transport.drop();
        assertEquals(Availability.OFFLINE, contacts.availability(F), "nothing is known offline");
    }
}
