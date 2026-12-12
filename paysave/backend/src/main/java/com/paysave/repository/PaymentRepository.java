package com.paysave.repository;

import com.paysave.model.Payment;
import com.paysave.model.PaymentStatus;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends MongoRepository<Payment, String> {
    List<Payment> findByStatus(PaymentStatus status);
    Optional<Payment> findByRazorpayPaymentId(String razorpayPaymentId);
    Optional<Payment> findByOrderId(String orderId);
    long countByStatus(PaymentStatus status);
}
