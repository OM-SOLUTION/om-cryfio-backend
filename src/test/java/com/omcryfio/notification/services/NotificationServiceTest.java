package com.omcryfio.notification.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.notification.domain.UserNotification;
import com.omcryfio.notification.domain.enums.NotificationType;
import com.omcryfio.notification.dto.InboxResponse;
import com.omcryfio.notification.dto.NotificationResponse;
import com.omcryfio.notification.repository.UserNotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NotificationServiceTest {

    private final UserNotificationRepository repository = mock(UserNotificationRepository.class);
    private final NotificationService service = new NotificationService(repository);
    private final UUID accountId = UUID.randomUUID();
    private final UUID notificationId = UUID.randomUUID();

    @Test
    void listsOnePageWithTheUnreadCount() {
        UserNotification notification = UserNotification.create(
                mock(Account.class), NotificationType.ADMIN_ANNOUNCEMENT, "Title", "Body");
        PageRequest page = PageRequest.of(1, 100);
        when(repository.findAllByAccount_IdOrderByCreatedAtDescIdDesc(accountId, page))
                .thenReturn(new SliceImpl<>(List.of(notification), page, true));
        when(repository.countByAccount_IdAndReadAtIsNull(accountId)).thenReturn(7L);

        InboxResponse inbox = service.list(accountId, 1, 100);

        assertThat(inbox.items()).singleElement()
                .satisfies(item -> assertThat(item.title()).isEqualTo("Title"));
        assertThat(inbox.page()).isEqualTo(1);
        assertThat(inbox.size()).isEqualTo(100);
        assertThat(inbox.hasNext()).isTrue();
        assertThat(inbox.unreadCount()).isEqualTo(7);
    }

    @Test
    void theResponseCarriesTheStoredIdAndDates() {
        UUID id = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-01-01T10:00:00Z");
        Instant readAt = Instant.parse("2026-01-02T10:00:00Z");
        UserNotification notification = UserNotification.create(
                mock(Account.class), NotificationType.ADMIN_ANNOUNCEMENT, "Title", "Body");
        ReflectionTestUtils.setField(notification, "id", id);
        ReflectionTestUtils.setField(notification, "createdAt", createdAt);
        ReflectionTestUtils.setField(notification, "readAt", readAt);

        NotificationResponse response = NotificationResponse.from(notification);

        assertThat(response).isEqualTo(new NotificationResponse(
                id, NotificationType.ADMIN_ANNOUNCEMENT, "Title", "Body", createdAt, readAt));
        assertThat(response.createdAt()).isEqualTo(createdAt);
    }

    @ParameterizedTest
    @CsvSource({"-1, 20", "0, 0", "0, 101"})
    void rejectsAnInvalidPage(int page, int size) {
        assertThatThrownBy(() -> service.list(accountId, page, size))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        verifyNoInteractions(repository);
    }

    @Test
    void marksAnUnreadNotificationAsRead() {
        when(repository.markAsRead(eq(notificationId), eq(accountId), any())).thenReturn(1);

        assertThatCode(() -> service.markAsRead(accountId, notificationId)).doesNotThrowAnyException();
    }

    @Test
    void markingAnAlreadyReadNotificationSucceeds() {
        when(repository.existsByIdAndAccount_Id(notificationId, accountId)).thenReturn(true);

        assertThatCode(() -> service.markAsRead(accountId, notificationId)).doesNotThrowAnyException();
    }

    @Test
    void anUnknownNotificationIsNotFound() {
        assertThatThrownBy(() -> service.markAsRead(accountId, notificationId))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
    }

    @Test
    void markAllReadReturnsHowManyChanged() {
        when(repository.markAllAsRead(eq(accountId), any())).thenReturn(3);

        assertThat(service.markAllRead(accountId)).isEqualTo(3);
    }
}
