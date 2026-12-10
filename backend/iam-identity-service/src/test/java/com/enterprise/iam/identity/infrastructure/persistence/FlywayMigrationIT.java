package com.enterprise.iam.identity.infrastructure.persistence;

import com.enterprise.iam.testsupport.database.MySqlIntegrationDatabase;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies {@code iam-identity-service} Flyway migrations execute cleanly and idempotently
 * against an isolated MySQL 8.4 schema ({@code iam_identity}) with zero cross-database assumptions (DEF-012).
 */
class FlywayMigrationIT {

    private static MySqlIntegrationDatabase mysql;

    @BeforeAll
    static void startDatabase() {
        mysql = MySqlIntegrationDatabase.start("identity", "iam_identity");
    }

    @AfterAll
    static void stopDatabase() {
        if (mysql != null) {
            mysql.close();
        }
    }

    @Test
    void cleanMigrationThenSecondRunIsNoOpAndValidatePasses() {
        Flyway flyway = Flyway.configure()
                .dataSource(mysql.jdbcUrl(), mysql.username(), mysql.password())
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .baselineOnMigrate(false)
                .outOfOrder(false)
                .validateOnMigrate(true)
                .load();

        MigrateResult first = flyway.migrate();
        MigrateResult second = flyway.migrate();

        assertThat(first.success).isTrue();
        assertThat(first.migrationsExecuted).isGreaterThan(0);
        assertThat(second.success).isTrue();
        assertThat(second.migrationsExecuted).isZero();
        assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
    }
}
