package ua.tqs.joyride.e2e.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.io.TempDir;
import org.junit.platform.launcher.LauncherDiscoveryRequest;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.launcher.listeners.TestExecutionSummary;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Tracing;

class BaseE2EITTest {

    private static final ThreadLocal<Boolean> HARNESS_ACTIVE = ThreadLocal.withInitial(() -> false);
    private static Path activeTraceDir;

    private final Supplier<BaseE2EIT.SharedBrowser> defaultLauncher = BaseE2EIT.browserLauncher;

    @TempDir
    Path tempDir;

    @AfterEach
    void restoreDefaults() {
        BaseE2EIT.browserLauncher = defaultLauncher;
        activeTraceDir = null;
    }

    @Test
    @DisplayName("Shares one launched browser across E2E test classes and closes contexts without trace files on pass")
    void sharesOneBrowserAcrossTestClassesAndDiscardsTracesWhenTestsPass() {
        Playwright playwright = mock(Playwright.class);
        Browser browser = mock(Browser.class);
        List<MockedContext> openedContexts = new ArrayList<>();
        when(browser.newContext(any(Browser.NewContextOptions.class)))
                .thenAnswer(invocation -> newMockedContext(openedContexts).context());

        AtomicInteger launches = new AtomicInteger();
        BaseE2EIT.browserLauncher = () -> {
            launches.incrementAndGet();
            return new BaseE2EIT.SharedBrowser(playwright, browser);
        };
        activeTraceDir = tempDir.resolve("traces");

        TestExecutionSummary summary = executeSamples(FirstPassingSample.class, SecondPassingSample.class);

        assertThat(summary.getTestsSucceededCount())
                .as("failures: %s", summary.getFailures())
                .isEqualTo(2);
        assertThat(summary.getTotalFailureCount()).isZero();
        assertThat(launches.get()).isEqualTo(1);
        assertThat(openedContexts).hasSize(4);

        for (MockedContext opened : openedContexts) {
            InOrder contextOrder = inOrder(opened.tracing(), opened.context());
            contextOrder.verify(opened.tracing()).start(any(Tracing.StartOptions.class));
            contextOrder.verify(opened.tracing()).stop();
            contextOrder.verify(opened.context()).close();
            verify(opened.tracing(), never()).stop(any(Tracing.StopOptions.class));
        }

        InOrder shutdownOrder = inOrder(browser, playwright);
        shutdownOrder.verify(browser).close();
        shutdownOrder.verify(playwright).close();
        assertThat(activeTraceDir).doesNotExist();
    }

    @Test
    @DisplayName("Saves Playwright trace archives for primary, isolated and auth contexts before closing on failure")
    void savesTraceZipForEveryOpenedContextWhenTestFails() {
        Playwright playwright = mock(Playwright.class);
        Browser browser = mock(Browser.class);
        List<MockedContext> openedContexts = new ArrayList<>();
        when(browser.newContext(any(Browser.NewContextOptions.class)))
                .thenAnswer(invocation -> newMockedContext(openedContexts).context());

        BaseE2EIT.browserLauncher = () -> new BaseE2EIT.SharedBrowser(playwright, browser);
        activeTraceDir = tempDir.resolve("failure-traces");

        TestExecutionSummary summary = executeSamples(FailingSample.class);

        assertThat(summary.getTestsFailedCount()).isEqualTo(1);
        assertThat(summary.getFailures())
                .singleElement()
                .extracting(TestExecutionSummary.Failure::getException)
                .isInstanceOf(AssertionError.class)
                .extracting(Throwable::getMessage)
                .isEqualTo("Simulated UI assertion failure");
        assertThat(openedContexts).hasSize(3);
        assertThat(activeTraceDir).isDirectory();

        List<Path> savedPaths = new ArrayList<>();
        for (MockedContext opened : openedContexts) {
            ArgumentCaptor<Tracing.StopOptions> stopCaptor = ArgumentCaptor.forClass(Tracing.StopOptions.class);
            InOrder contextOrder = inOrder(opened.tracing(), opened.context());
            contextOrder.verify(opened.tracing()).start(any(Tracing.StartOptions.class));
            contextOrder.verify(opened.tracing()).stop(stopCaptor.capture());
            contextOrder.verify(opened.context()).close();
            verify(opened.tracing(), never()).stop();
            savedPaths.add(stopCaptor.getValue().path);
        }

        assertThat(savedPaths).containsExactly(
                activeTraceDir.resolve("FailingSample-failingJourney.zip"),
                activeTraceDir.resolve("FailingSample-failingJourney-isolated-1.zip"),
                activeTraceDir.resolve("FailingSample-failingJourney-auth-1.zip"));
    }

    private static MockedContext newMockedContext(List<MockedContext> sink) {
        BrowserContext rawContext = mock(BrowserContext.class);
        Page rawPage = mock(Page.class);
        Tracing tracing = mock(Tracing.class);
        when(rawContext.tracing()).thenReturn(tracing);
        when(rawContext.newPage()).thenReturn(rawPage);
        MockedContext created = new MockedContext(rawContext, tracing);
        sink.add(created);
        return created;
    }

    private static TestExecutionSummary executeSamples(Class<?>... sampleClasses) {
        LauncherDiscoveryRequestBuilder builder = LauncherDiscoveryRequestBuilder.request();
        for (Class<?> sampleClass : sampleClasses) {
            builder.selectors(selectClass(sampleClass));
        }
        LauncherDiscoveryRequest request = builder.build();
        SummaryGeneratingListener listener = new SummaryGeneratingListener();
        HARNESS_ACTIVE.set(true);
        try {
            LauncherFactory.create().execute(request, listener);
        } finally {
            HARNESS_ACTIVE.remove();
        }
        return listener.getSummary();
    }

    private record MockedContext(BrowserContext context, Tracing tracing) {
    }

    static final class HarnessOnlyCondition implements ExecutionCondition {

        @Override
        public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
            return Boolean.TRUE.equals(HARNESS_ACTIVE.get())
                    ? ConditionEvaluationResult.enabled("Executed by BaseE2EITTest harness")
                    : ConditionEvaluationResult.disabled("Synthetic sample executed only by BaseE2EITTest");
        }
    }

    @ExtendWith(HarnessOnlyCondition.class)
    abstract static class SampleBase extends BaseE2EIT {

        @Override
        Path traceDir() {
            return activeTraceDir;
        }
    }

    static class FirstPassingSample extends SampleBase {

        @Test
        void firstJourney() {
            assertThat(context).isNotNull();
            assertThat(page).isNotNull();
            assertThat(fixtures).isNotNull();
            try (BrowserContext isolated = newIsolatedContext();
                    BrowserContext auth = newAuthContext()) {
                assertThat(isolated.newPage()).isNotNull();
                assertThat(auth.newPage()).isNotNull();
            }
        }
    }

    static class SecondPassingSample extends SampleBase {

        @Test
        void secondJourney() {
            assertThat(context).isNotNull();
            assertThat(page).isNotNull();
        }
    }

    static class FailingSample extends SampleBase {

        @Test
        void failingJourney() {
            try (BrowserContext isolated = newIsolatedContext();
                    BrowserContext auth = newAuthContext()) {
                assertThat(isolated.newPage()).isNotNull();
                assertThat(auth.newPage()).isNotNull();
            }
            throw new AssertionError("Simulated UI assertion failure");
        }
    }
}
