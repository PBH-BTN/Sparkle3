package com.ghostchu.btn.sparkle.service.account;

import org.junit.jupiter.api.Test;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.MapSession;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class SessionRevocationTest {
    @Test
    void unlinkRevocationPropagatesRepositoryFailure() {
        FindByIndexNameSessionRepository<MapSession> sessions = mock();
        var service = new UserAccountDeletionService(null, null, null, null, null, null, sessions, null);
        when(sessions.findByPrincipalName("42")).thenThrow(new IllegalStateException());
        assertThrows(IllegalStateException.class, () -> service.revokeSessionsStrict("42"));
    }

    @Test
    void unlinkRevocationPropagatesDeletionFailure() {
        FindByIndexNameSessionRepository<MapSession> sessions = mock();
        var service = new UserAccountDeletionService(null, null, null, null, null, null, sessions, null);
        when(sessions.findByPrincipalName("42")).thenReturn(java.util.Map.of("other", new MapSession()));
        doThrow(new IllegalStateException()).when(sessions).deleteById("other");
        assertThrows(IllegalStateException.class, () -> service.revokeSessionsStrict("42"));
    }
}
