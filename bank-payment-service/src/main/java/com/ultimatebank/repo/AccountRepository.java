package com.ultimatebank.repo;

import com.ultimatebank.domain.Account;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, Integer> {

    Optional<Account> findByAccountId(String accountId);

    /** Highest {@code A####} id currently in the table — same source the Swing app's {@code autoId()} reads. */
    @Query("select max(a.accountId) from Account a")
    Optional<String> findMaxAccountId();

    /** Pessimistic {@code SELECT ... FOR UPDATE} so two concurrent debits can't race the balance. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.accountId = :accountId")
    Optional<Account> findByAccountIdForUpdate(@Param("accountId") String accountId);
}
