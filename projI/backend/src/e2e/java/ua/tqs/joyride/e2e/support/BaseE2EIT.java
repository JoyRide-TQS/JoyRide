package ua.tqs.joyride.e2e.support;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Namespace;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.extension.TestWatcher;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Tracing;

/**
 * Base class for Playwright end-to-end tests ({@code *E2EIT.java}).
 * <p>
 * Shares one headless Chromium {@link Browser} across the entire JUnit test run (stored in the root
 * {@link ExtensionContext}) and gives every test clean {@link BrowserContext}s and {@link Page}s (TEST-GUIDELINES.md,
 * TP04). Tracing is recorded on the primary test context as well as any isolated or PKCE authentication contexts opened
 * during the test; when a test fails, all of its traces (screenshots and DOM snapshots) are written to
 * {@code target/playwright-traces/} before the contexts close.
 */
public abstract class BaseE2EIT {

    private static final Path TRACE_DIR = Path.of("target", "playwright-traces");
    private static final Namespace BROWSER_NAMESPACE = Namespace.create(BaseE2EIT.class);

    @RegisterExtension
    static final LifecycleExtension LIFECYCLE = new LifecycleExtension();

    static Supplier<SharedBrowser> browserLauncher = SharedBrowser::launch;

    protected BrowserContext context;
    protected Page page;
    protected E2eApiFixtures fixtures;

    private Browser browser;
    private final List<TracedContext> tracedContexts = new ArrayList<>();
    private String currentTracePrefix;
    private int isolatedContextCount;
    private int authContextCount;

    @BeforeEach
    void openIsolatedContext(TestInfo testInfo) {
        String className = testInfo.getTestClass().map(Class::getSimpleName).orElse("UnknownE2EIT");
        String methodName = testInfo.getTestMethod().map(Method::getName).orElse("test");
        currentTracePrefix = className + "-" + methodName;
        isolatedContextCount = 0;
        authContextCount = 0;

        context = openTracedContext(currentTracePrefix + ".zip");
        page = context.newPage();
        fixtures = new E2eApiFixtures(this::newAuthContext, baseUrl());
    }

    protected String baseUrl() {
        return E2eEnvironment.baseUrl();
    }

    /**
     * Opens an additional clean, traced browser context (e.g. to verify a newly registered user in a separate session).
     * Closing the returned handle inside {@code try-with-resources} defers underlying teardown so failure traces are
     * preserved until the test finishes.
     */
    protected BrowserContext newIsolatedContext() {
        isolatedContextCount++;
        return openTracedContext(currentTracePrefix + "-isolated-" + isolatedContextCount + ".zip");
    }

    BrowserContext newAuthContext() {
        authContextCount++;
        return openTracedContext(currentTracePrefix + "-auth-" + authContextCount + ".zip");
    }

    private BrowserContext openTracedContext(String traceFileName) {
        BrowserContext rawContext = browser.newContext(new Browser.NewContextOptions().setViewportSize(1280, 800));
        rawContext.tracing().start(new Tracing.StartOptions()
                .setScreenshots(true)
                .setSnapshots(true));
        tracedContexts.add(new TracedContext(rawContext, traceFileName));
        return deferClose(rawContext);
    }

    private static BrowserContext deferClose(BrowserContext rawContext) {
        return (BrowserContext) Proxy.newProxyInstance(
                BrowserContext.class.getClassLoader(),
                new Class<?>[] {BrowserContext.class},
                (proxy, method, args) -> {
                    if ("close".equals(method.getName()) && (args == null || args.length == 0)) {
                        return null;
                    }
                    try {
                        return method.invoke(rawContext, args);
                    } catch (InvocationTargetException e) {
                        throw e.getTargetException();
                    }
                });
    }

    Path traceDir() {
        return TRACE_DIR;
    }

    private void closeAllContexts(boolean saveTrace) {
        if (tracedContexts.isEmpty()) {
            return;
        }
        List<TracedContext> toClose = List.copyOf(tracedContexts);
        tracedContexts.clear();
        context = null;
        page = null;

        Path targetTraceDir = traceDir();
        RuntimeException failure = null;
        if (saveTrace) {
            try {
                Files.createDirectories(targetTraceDir);
            } catch (IOException e) {
                failure = new IllegalStateException(
                        "Could not create Playwright trace directory: " + e.getMessage(), e);
            }
        }

        for (TracedContext traced : toClose) {
            try {
                if (saveTrace && failure == null) {
                    traced.rawContext().tracing().stop(
                            new Tracing.StopOptions().setPath(targetTraceDir.resolve(traced.traceFileName())));
                } else {
                    traced.rawContext().tracing().stop();
                }
            } catch (RuntimeException e) {
                if (failure == null) {
                    failure = e;
                } else {
                    failure.addSuppressed(e);
                }
            } finally {
                try {
                    traced.rawContext().close();
                } catch (RuntimeException e) {
                    if (failure == null) {
                        failure = e;
                    } else {
                        failure.addSuppressed(e);
                    }
                }
            }
        }

        if (failure != null) {
            throw failure;
        }
    }

    private record TracedContext(BrowserContext rawContext, String traceFileName) {
    }

    private static final class LifecycleExtension implements BeforeAllCallback, BeforeEachCallback, TestWatcher {

        @Override
        public void beforeAll(ExtensionContext extensionContext) {
            sharedBrowser(extensionContext);
        }

        @Override
        public void beforeEach(ExtensionContext extensionContext) {
            BaseE2EIT testInstance = (BaseE2EIT) extensionContext.getRequiredTestInstance();
            testInstance.browser = sharedBrowser(extensionContext).browser();
        }

        @Override
        public void testSuccessful(ExtensionContext extensionContext) {
            closeContexts(extensionContext, false);
        }

        @Override
        public void testAborted(ExtensionContext extensionContext, Throwable cause) {
            closeContexts(extensionContext, false);
        }

        @Override
        public void testFailed(ExtensionContext extensionContext, Throwable cause) {
            closeContexts(extensionContext, true);
        }

        private static SharedBrowser sharedBrowser(ExtensionContext extensionContext) {
            return extensionContext.getRoot()
                    .getStore(BROWSER_NAMESPACE)
                    .computeIfAbsent(SharedBrowser.class, key -> browserLauncher.get(), SharedBrowser.class);
        }

        private static void closeContexts(ExtensionContext extensionContext, boolean saveTrace) {
            extensionContext.getTestInstance()
                    .map(BaseE2EIT.class::cast)
                    .ifPresent(instance -> instance.closeAllContexts(saveTrace));
        }
    }

    static final class SharedBrowser implements AutoCloseable {

        private final Playwright playwright;
        private final Browser browserInstance;

        SharedBrowser(Playwright playwright, Browser browserInstance) {
            this.playwright = playwright;
            this.browserInstance = browserInstance;
        }

        static SharedBrowser launch() {
            // Chromium is installed once beforehand (TESTING.md / ci.yml); skip downloading Firefox and WebKit
            Playwright pw = Playwright.create(
                    new Playwright.CreateOptions().setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")));
            try {
                Browser launched = pw.chromium().launch(
                        new BrowserType.LaunchOptions().setHeadless(E2eEnvironment.headless()));
                return new SharedBrowser(pw, launched);
            } catch (RuntimeException e) {
                pw.close();
                throw e;
            }
        }

        Browser browser() {
            return browserInstance;
        }

        @Override
        public void close() {
            try {
                browserInstance.close();
            } finally {
                playwright.close();
            }
        }
    }
}
