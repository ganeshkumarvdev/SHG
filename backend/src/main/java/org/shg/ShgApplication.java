package org.shg;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class ShgApplication {
    public static void main(String[] args) {
        // JDBC connection startup must not inherit host-specific timezone aliases.
        // Financial business dates use an explicitly selected business zone separately.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(ShgApplication.class, args);
    }
}
