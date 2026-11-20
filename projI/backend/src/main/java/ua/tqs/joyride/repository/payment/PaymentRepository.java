package ua.tqs.joyride.repository.payment;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.payment.Payment;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, UUID> {
}
