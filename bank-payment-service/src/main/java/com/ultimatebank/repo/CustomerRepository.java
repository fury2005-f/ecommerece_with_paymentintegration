package com.ultimatebank.repo;

import com.ultimatebank.domain.Customer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, Integer> {

    Optional<Customer> findByCustomerId(String customerId);

    /** Highest {@code C###} id currently in the table — same source the Swing app's {@code autoId()} reads. */
    @Query("select max(c.customerId) from Customer c")
    Optional<String> findMaxCustomerId();
}
