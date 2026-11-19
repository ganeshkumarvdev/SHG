package org.shg.geography.contract;

import java.util.UUID;
import org.shg.geography.domain.GeographicalUnit.Type;
import org.shg.geography.repository.GeographicalUnitRepository;
import org.shg.shared.error.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class GeographyDirectory {
    private final GeographicalUnitRepository units;
    public GeographyDirectory(GeographicalUnitRepository units) { this.units = units; }
    public void requireVillage(UUID id) {
        if (id == null || units.findById(id).filter(unit -> unit.getType() == Type.VILLAGE).isEmpty()) {
            throw new ApiException(400, "INVALID_VILLAGE", "Select an existing village.");
        }
    }
}
