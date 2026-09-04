package com.ultimatebank.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * Maps the pre-existing {@code customer} table from the bank Swing app's schema
 * ({@code bank-management-system/sql/database_setup.sql}). This service only reads it and
 * inserts new rows — it never ALTERs the table. A human teller in the Swing app and the
 * REST/console account-open flow mint ids from the same {@code C###} sequence.
 */
@Entity
@Table(name = "customer")
@Getter
@Setter
public class Customer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "customer_id")
    private String customerId;

    @Column(name = "customer_name")
    private String customerName;

    private String branch;

    private String city;

    private String phone;
}
