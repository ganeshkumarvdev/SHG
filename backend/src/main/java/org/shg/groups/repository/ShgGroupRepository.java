package org.shg.groups.repository;
import java.util.UUID;
import org.shg.groups.domain.ShgGroup;
import org.springframework.data.jpa.repository.JpaRepository;
public interface ShgGroupRepository extends JpaRepository<ShgGroup, UUID> { }
