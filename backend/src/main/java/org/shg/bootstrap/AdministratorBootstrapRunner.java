package org.shg.bootstrap;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.shg.authorization.domain.Permission;
import org.shg.users.service.BootstrapAccountService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnNotWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnNotWebApplication
@ConditionalOnProperty(name = "shg.bootstrap.enabled", havingValue = "true")
public class AdministratorBootstrapRunner implements ApplicationRunner {
    private final BootstrapAccountService bootstrap;
    private final ConfigurableApplicationContext context;
    private final String login;
    private final Path passwordFile;
    private final Set<Permission> additionalPermissions;
    public AdministratorBootstrapRunner(BootstrapAccountService bootstrap, ConfigurableApplicationContext context,
            @Value("${SHG_BOOTSTRAP_LOGIN}") String login, @Value("${SHG_BOOTSTRAP_PASSWORD_FILE}") String passwordFile,
            @Value("${shg.bootstrap.additional-permissions:}") String permissions) {
        this.bootstrap = bootstrap; this.context = context; this.login = login; this.passwordFile = Path.of(passwordFile);
        this.additionalPermissions = Arrays.stream(permissions.split(",")).map(String::strip).filter(value -> !value.isEmpty())
                .map(Permission::valueOf).collect(Collectors.toUnmodifiableSet());
    }
    public void run(ApplicationArguments arguments) throws Exception {
        if (Files.size(passwordFile) > 256) { throw new IllegalArgumentException("Invalid bootstrap credential file"); }
        String password = Files.readString(passwordFile, StandardCharsets.UTF_8)
                .replaceFirst("^\\uFEFF", "").replaceFirst("\\r?\\n$", "");
        bootstrap.initialize(login, password, additionalPermissions);
        context.close();
    }
}
