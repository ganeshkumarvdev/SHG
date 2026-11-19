package org.shg.geography.service;

import java.util.Map;
import java.util.UUID;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.geography.api.GeographyResponse;
import org.shg.geography.domain.GeographicalUnit;
import org.shg.geography.repository.GeographicalUnitRepository;
import org.shg.geography.repository.GeographyQueries;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class GeographyService {
    private final GeographicalUnitRepository units;
    private final GeographyQueries queries;
    private final DataAccessGuard access;
    private final AdministrationGuard administration;
    private final AuditWriter audit;
    public GeographyService(GeographicalUnitRepository units, GeographyQueries queries, DataAccessGuard access,
                            AdministrationGuard administration, AuditWriter audit) {
        this.units = units; this.queries = queries; this.access = access; this.administration = administration; this.audit = audit;
    }
    public PageResponse<GeographyResponse> list(UUID parentId, int page, int size) { return queries.list(access.current(false), parentId, page, size); }
    public GeographyResponse get(UUID id) { return queries.get(access.current(false), id); }
    public GeographyResponse create(String code, String name, GeographicalUnit.Type type, UUID parentId, String reason) {
        var context = access.current(true);
        administration.require("GEOGRAPHY_MANAGE", false);
        if (parentId != null && !units.existsById(parentId)) { throw ApiException.missing(); }
        var unit = units.saveAndFlush(GeographicalUnit.create(code, name, type, parentId, context.actor().userId(), context.now()));
        audit.appendChange(context.actor().userId(), "GEOGRAPHY_CREATED", "GEOGRAPHY", unit.getId(), reason,
                Map.of("code", code, "type", type.name()));
        return GeographyResponse.from(unit);
    }
    public GeographyResponse update(UUID id, String code, String name, GeographicalUnit.Type type, UUID parentId, long version, String reason) {
        var context = access.current(true);
        administration.require("GEOGRAPHY_MANAGE", false);
        var unit = units.findById(id).orElseThrow(ApiException::missing);
        if (unit.getVersion() != version) { throw ApiException.conflict(); }
        if (parentId != null && !units.existsById(parentId)) { throw ApiException.missing(); }
        var before = GeographyResponse.from(unit);
        unit.update(code, name, type, parentId);
        units.saveAndFlush(unit);
        var after = GeographyResponse.from(unit);
        audit.appendChange(context.actor().userId(), "GEOGRAPHY_UPDATED", "GEOGRAPHY", id, reason,
                Map.of("before", before, "after", after));
        return after;
    }
}
