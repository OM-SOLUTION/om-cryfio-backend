package com.omcryfio;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.repository.AccountRepository;
import jakarta.persistence.EntityManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresMigrationTest.ContainerConfig.class)
class PostgresMigrationTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class ContainerConfig {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17-alpine")
                    .withDatabaseName("omcryfio_test")
                    .withUsername("omcryfio_test")
                    .withPassword("omcryfio_test");
        }
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Flyway flyway;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void appliesMigrationsToPostgres() {
        String databaseName = jdbcTemplate.queryForObject(
                "select current_database()",
                String.class
        );

        Integer postgresVersion = jdbcTemplate.queryForObject(
                "show server_version_num",
                Integer.class
        );

        assertThat(databaseName).isEqualTo("omcryfio_test");
        assertThat(postgresVersion).isBetween(170000, 179999);
        assertThat(flyway.info().current()).isNotNull();
        assertThat(flyway.info().current().getVersion().getVersion())
                .isEqualTo("23");
        assertThat(flyway.info().pending()).isEmpty();
    }

    @Test
    void savesAndFindsAnAccountInPostgres(){
        Account account = Account.createPending("  Person@Example.com  ");
        UUID accountId = accountRepository.saveAndFlush(account).getId();
        entityManager.clear();
        Account savedAccount = accountRepository.findById(accountId).orElseThrow();
        assertThat(savedAccount.getEmail()).isEqualTo("person@example.com");
        assertThat(savedAccount.getStatus()).isEqualTo(AccountStatus.PENDING_REGISTRATION);
        assertThat(savedAccount.getQuotaBytes()).isEqualTo(Account.DEFAULT_QUOTA_BYTES);
        assertThat(savedAccount.getCreatedAt()).isNotNull();

        assertThat(accountRepository.findByEmail("person@example.com"))
                .isPresent();
    }

    @Test
    void databaseRejectsDuplicateAccountEmails() {
        accountRepository.saveAndFlush(
                Account.createPending("person@example.com")
        );

        assertThatThrownBy(() ->
                accountRepository.saveAndFlush(
                        Account.createPending("PERSON@example.com")
                )
        ).isInstanceOf(DataIntegrityViolationException.class);
    }
}
