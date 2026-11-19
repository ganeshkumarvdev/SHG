package org.shg.banking.repository;
import java.util.UUID;
import org.shg.banking.domain.Bank;
import org.springframework.data.jpa.repository.JpaRepository;
public interface BankRepository extends JpaRepository<Bank, UUID> { }
