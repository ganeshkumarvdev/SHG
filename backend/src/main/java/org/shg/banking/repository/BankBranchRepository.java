package org.shg.banking.repository;
import java.util.UUID;
import org.shg.banking.domain.BankBranch;
import org.springframework.data.jpa.repository.JpaRepository;
public interface BankBranchRepository extends JpaRepository<BankBranch, UUID> { }
