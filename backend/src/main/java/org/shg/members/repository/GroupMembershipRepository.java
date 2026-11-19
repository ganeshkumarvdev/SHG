package org.shg.members.repository;
import java.util.UUID;
import org.shg.members.domain.GroupMembership;
import org.springframework.data.jpa.repository.JpaRepository;
public interface GroupMembershipRepository extends JpaRepository<GroupMembership, UUID> { }
