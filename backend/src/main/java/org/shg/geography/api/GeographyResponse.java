package org.shg.geography.api;
import java.util.UUID;
import org.shg.geography.domain.GeographicalUnit;
public record GeographyResponse(UUID id, UUID parentId, String type, String code, String name, long version) {
    public static GeographyResponse from(GeographicalUnit unit) {
        return new GeographyResponse(unit.getId(), unit.getParentId(), unit.getType().name(), unit.getCode(), unit.getName(), unit.getVersion());
    }
}
