package com.omcryfio.notification;

import com.omcryfio.authentication.session.AuthenticatedSession;
import com.omcryfio.notification.dto.InboxResponse;
import com.omcryfio.notification.services.NotificationService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotificationControllerTest {

    private final NotificationService service = mock(NotificationService.class);
    private final NotificationController controller = new NotificationController(service);
    private final UUID accountId = UUID.randomUUID();
    private final AuthenticatedSession session = new AuthenticatedSession(accountId, UUID.randomUUID());

    @Test
    void listsTheSignedInAccountsInbox() {
        InboxResponse inbox = new InboxResponse(List.of(), 0, 20, false, 0);
        when(service.list(accountId, 0, 20)).thenReturn(inbox);

        var response = controller.list(session, 0, 20);

        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody().data()).isSameAs(inbox);
    }

    @Test
    void marksOneNotificationForTheSignedInAccount() {
        UUID notificationId = UUID.randomUUID();

        var response = controller.markAsRead(session, notificationId);

        verify(service).markAsRead(accountId, notificationId);
        assertThat(response.getBody().code()).isEqualTo("NOTIFICATION_READ");
    }

    @Test
    void markAllReadReportsTheCount() {
        when(service.markAllRead(accountId)).thenReturn(4);

        var response = controller.markAllAsRead(session);

        assertThat(response.getBody().data().updatedCount()).isEqualTo(4);
    }
}
