package org.shg.members.repository;
import java.util.UUID;
import org.shg.members.domain.Member;
import org.springframework.data.jpa.repository.JpaRepository;
public interface MemberRepository extends JpaRepository<Member, UUID> { }
