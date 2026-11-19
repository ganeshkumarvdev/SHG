package org.shg.users.repository;

import java.util.Optional;
import java.util.UUID;
import org.shg.users.domain.UserAccount;
import org.springframework.data.repository.Repository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Used only inside the users module; HTTP boundaries expose safe account DTOs. */
public interface UserAccountRepository extends Repository<UserAccount, UUID> {
    Optional<UserAccount> findByLoginNormalized(String loginNormalized);
    Optional<UserAccount> findById(UUID id);
    UserAccount save(UserAccount account);
    void flush();
    Page<UserAccount> findAll(Pageable pageable);
}
