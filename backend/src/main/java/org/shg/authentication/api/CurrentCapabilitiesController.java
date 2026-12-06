package org.shg.authentication.api;

import org.shg.authorization.service.CurrentCapabilitiesService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CurrentCapabilitiesController {
    private final CurrentCapabilitiesService capabilities;
    public CurrentCapabilitiesController(CurrentCapabilitiesService capabilities) { this.capabilities = capabilities; }
    @GetMapping("/api/v1/auth/capabilities")
    ResponseEntity<CurrentCapabilitiesService.Capabilities> current() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(capabilities.current());
    }
}
