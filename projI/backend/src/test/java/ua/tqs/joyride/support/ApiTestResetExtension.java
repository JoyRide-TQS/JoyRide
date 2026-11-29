package ua.tqs.joyride.support;

import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Resets stateful shared test beans after each test method in {@link ApiIntegrationTest}, ensuring complete isolation
 * while reusing a single Spring context.
 */
public class ApiTestResetExtension implements AfterEachCallback {

    @Override
    public void afterEach(ExtensionContext context) {
        ApplicationContext app = SpringExtension.getApplicationContext(context);
        app.getBean(MutableClock.class).reset();
        app.getBean(RecordingPaymentGateway.class).clear();
        app.getBean(InMemoryAccountDirectory.class).reset();
        app.getBean(RecordingReceiptEmail.class).clear();
        app.getBean(IssuedTokens.class).clear();
        app.getBean(ApiFixtures.class).clearTracking();
    }
}
