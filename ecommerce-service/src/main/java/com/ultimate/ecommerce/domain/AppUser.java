package com.ultimate.ecommerce.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** An end-user account. Identity for order history + cancel/return. */
@Entity
@Table(name = "app_user")
@Getter
@Setter
public class AppUser {

    @Id
    private UUID id = UUID.randomUUID();

    /** Always stored lower-cased. */
    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Column(name = "default_bank_account_id")
    private String defaultBankAccountId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
