package org.shg.geography.api;

import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.geography.domain.GeographicalUnit.Type;
import org.shg.geography.service.GeographyService;
import org.shg.shared.api.PageResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/geographical-units")
public class GeographyController {
    public record Create(@NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_-]{1,59}") String code,
                         @NotBlank @Size(max = 200) String name, @NotNull Type type, UUID parentId,
                         @NotBlank @Size(max = 1000) String reason) { }
    public record Update(@NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_-]{1,59}") String code,
                         @NotBlank @Size(max = 200) String name, @NotNull Type type, UUID parentId,
                         @Min(0) long expectedVersion, @NotBlank @Size(max = 1000) String reason) { }
    private final GeographyService geography;
    public GeographyController(GeographyService geography) { this.geography = geography; }
    @GetMapping PageResponse<GeographyResponse> list(@RequestParam(required = false) UUID parentId,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return geography.list(parentId, page, size);
    }
    @GetMapping("/{id}") GeographyResponse get(@PathVariable UUID id) { return geography.get(id); }
    @PostMapping ResponseEntity<GeographyResponse> create(@Valid @RequestBody Create request) {
        var unit = geography.create(request.code(), request.name(), request.type(), request.parentId(), request.reason());
        return ResponseEntity.created(java.net.URI.create("/api/v1/geographical-units/" + unit.id())).body(unit);
    }
    @PatchMapping("/{id}") GeographyResponse update(@PathVariable UUID id, @Valid @RequestBody Update request) {
        return geography.update(id, request.code(), request.name(), request.type(), request.parentId(), request.expectedVersion(), request.reason());
    }
}
