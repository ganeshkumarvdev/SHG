package org.shg.authentication;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.shg.ShgApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class BootstrapCommandIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");
    @TempDir Path directory;

    @Test void localNonWebBootstrapClosesAfterCreatingAnAuditedSetupAccount() throws Exception {
        Path secret = directory.resolve("bootstrap-password.txt");
        Files.writeString(secret, "Bootstrap-Password-2026\n", StandardCharsets.UTF_8);
        var properties = Map.<String, Object>of(
                "SHG_DB_URL", POSTGRES.getJdbcUrl(),
                "SHG_DB_USERNAME", POSTGRES.getUsername(),
                "SHG_DB_PASSWORD", POSTGRES.getPassword(),
                "SHG_BOOTSTRAP_LOGIN", "initial-admin",
                "SHG_BOOTSTRAP_PASSWORD_FILE", secret.toString(),
                "shg.bootstrap.enabled", "true");
        var context = new SpringApplicationBuilder(ShgApplication.class).web(WebApplicationType.NONE).properties(properties).run();
        assertFalse(context.isActive());
        var jdbc = new JdbcTemplate(new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM users", Integer.class));
        assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT must_change_password FROM users", Boolean.class));
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM role_permissions", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM role_permissions WHERE permission_code = 'REPAYMENT_APPROVE'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'ADMIN_BOOTSTRAPPED'", Integer.class));
    }
}
