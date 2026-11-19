package org.shg.groups.api;
import java.time.LocalDate;
import java.util.UUID;
import org.shg.groups.domain.ShgGroup;
public record GroupResponse(UUID id, String code, String name, String registrationReference, LocalDate formationDate,
                            UUID villageId, String status, long version) {
    public static GroupResponse from(ShgGroup group) {
        return new GroupResponse(group.getId(), group.getCode(), group.getName(), group.getRegistrationReference(),
                group.getFormationDate(), group.getVillageId(), group.getStatus().name(), group.getVersion());
    }
}
