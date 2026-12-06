package org.shg.authorization;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class MigrationUpgradeIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    @Test void v2PreservesExistingUserAndAuditHistoryAndRequiresCredentialSetup() {
        var source = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        var jdbc = new JdbcTemplate(source);
        Flyway.configure().dataSource(source).target("1").load().migrate();
        UUID id = UUID.randomUUID();
        String existingHash = "{bcrypt}" + "x".repeat(60);
        jdbc.update("INSERT INTO users(id, login_normalized, password_hash, active) VALUES (?, 'existing-user', ?, TRUE)", id, existingHash);
        jdbc.update("INSERT INTO audit_logs(id, actor_id, action, entity_type, entity_id, reason) VALUES (?, ?, 'USER_CREATED', 'USER', ?, 'Historical event')",
                UUID.randomUUID(), id, id);
        Flyway.configure().dataSource(source).target("2").load().migrate();
        assertEquals(existingHash, jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, id));
        assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT must_change_password FROM users WHERE id = ?", Boolean.class, id));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE entity_id = ?", Integer.class, id));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM security_policy_lock", Integer.class));
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("3").load().migrate();
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("4").load().migrate();
        assertEquals(4, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("5").load().migrate();
        assertEquals(5, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("6").load().migrate();
        assertEquals(6, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("7").load().migrate();
        assertEquals(7, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("8").load().migrate();
        assertEquals(8, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("9").load().migrate();
        assertEquals(9, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("10").load().migrate();
        assertEquals(10, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("11").load().migrate();
        assertEquals(11, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("12").load().migrate();
        assertEquals(12, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("13").load().migrate();
        assertEquals(13, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("14").load().migrate();
        assertEquals(14, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("15").load().migrate();
        assertEquals(15, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("16").load().migrate();
        assertEquals(16, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("17").load().migrate();
        assertEquals(17, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).target("18").load().migrate();
        assertEquals(18, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        Flyway.configure().dataSource(source).load().migrate();
        assertEquals(19, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE entity_id = ?", Integer.class, id));
    }
}
