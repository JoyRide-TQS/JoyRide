package ua.tqs.joyride.repository.payment;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.payment.PaymentMethod;
import ua.tqs.joyride.entity.payment.PaymentMethodType;

@Repository
public interface PaymentMethodRepository extends JpaRepository<PaymentMethod, UUID> {

    Optional<PaymentMethod> findByMethod(PaymentMethodType method);
}
