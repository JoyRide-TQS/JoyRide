package ua.tqs.joyride.entity.payment;

public enum PaymentMethodType {
    CASH(PaymentChannel.IN_PERSON),
    CARD_IN_PERSON(PaymentChannel.IN_PERSON),
    CARD(PaymentChannel.ONLINE),
    MB_WAY(PaymentChannel.ONLINE);

    private final PaymentChannel channel;

    PaymentMethodType(PaymentChannel channel) {
        this.channel = channel;
    }

    public PaymentChannel getChannel() {
        return channel;
    }
}
