package org.shg.geography.repository;
import java.util.UUID;
import org.shg.geography.domain.GeographicalUnit;
import org.springframework.data.jpa.repository.JpaRepository;
public interface GeographicalUnitRepository extends JpaRepository<GeographicalUnit, UUID> { }
