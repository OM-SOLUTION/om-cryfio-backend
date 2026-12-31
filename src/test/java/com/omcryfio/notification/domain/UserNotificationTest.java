package com.omcryfio.notification.domain;

import com.omcryfio.account.domain.Account;
import com.omcryfio.notification.domain.enums.NotificationType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class UserNotificationTest {

    private final Account account = mock(Account.class);

    @Test
    void createsAnUnreadNotificationWithTrimmedText() {
        UserNotification notification = create("  Title  ", "  Body  ");

        assertThat(notification.getAccount()).isSameAs(account);
        assertThat(notification.getNotificationType()).isEqualTo(NotificationType.ADMIN_ANNOUNCEMENT);
        assertThat(notification.getTitle()).isEqualTo("Title");
        assertThat(notification.getBody()).isEqualTo("Body");
        assertThat(notification.getReadAt()).isNull();
    }

    @Test
    void rejectsMissingText() {
        assertThatThrownBy(() -> create(null, "Body")).hasMessage("Title is required");
        assertThatThrownBy(() -> create("Title", "   ")).hasMessage("Body is required");
    }

    @Test
    void enforcesTheSameLengthLimitsAsTheTable() {
        assertThat(create("t".repeat(120), "b".repeat(2000)).getTitle()).hasSize(120);

        assertThatThrownBy(() -> create("t".repeat(121), "Body"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Title cannot exceed 120 characters");
        assertThatThrownBy(() -> create("Title", "b".repeat(2001)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Body cannot exceed 2000 characters");
    }

    private UserNotification create(String title, String body) {
        return UserNotification.create(account, NotificationType.ADMIN_ANNOUNCEMENT, title, body);
    }
}
