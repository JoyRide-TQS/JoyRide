package ua.tqs.joyride.e2e.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.extension.ExtensionContext;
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
 * Shares one headless Chromium {@link Browser} across the run and gives every test a clean {@link BrowserContext} and
 * {@link Page} (TEST-GUIDELINES.md, TP04). When a test fails, its Playwright trace (screenshots and DOM snapshots) is
 * written to {@code target/playwright-traces/} before the context closes.
 */
public abstract class BaseE2EIT {

    private static final Path TRACE_DIR = Path.of("target", "playwright-traces");

    private static Playwright playwright;
    private static Browser browser;

    protected BrowserContext context;
    protected Page page;
    protected E2eApiFixtures fixtures;
    private String currentTraceName;

    @RegisterExtension
    final TestWatcher traceOnFailure = new TestWatcher() {
        @Override
        public void testSuccessful(ExtensionContext extensionContext) {
            closeContext(false);
        }

        @Override
        public void testAborted(ExtensionContext extensionContext, Throwable cause) {
            closeContext(false);
        }

        @Override
        public void testFailed(ExtensionContext extensionContext, Throwable cause) {
            closeContext(true);
        }
    };

    @BeforeAll
    static void startBrowser() {
        // Chromium is installed once beforehand (TESTING.md / ci.yml); skip downloading Firefox and WebKit on startup
        playwright = Playwright.create(
                new Playwright.CreateOptions().setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")));
        browser = playwright.chromium().launch(
                new BrowserType.LaunchOptions().setHeadless(E2eEnvironment.headless()));
    }

    @AfterAll
    static void stopBrowser() {
        if (browser != null) {
            browser.close();
            browser = null;
        }
        if (playwright != null) {
            playwright.close();
            playwright = null;
        }
    }

    @BeforeEach
    void openIsolatedContext(TestInfo testInfo) {
        String className = testInfo.getTestClass().map(Class::getSimpleName).orElse("UnknownE2EIT");
        String methodName = testInfo.getTestMethod().map(java.lang.reflect.Method::getName).orElse("test");
        currentTraceName = className + "-" + methodName + ".zip";

        context = newIsolatedContext();
        context.tracing().start(new Tracing.StartOptions()
                .setScreenshots(true)
                .setSnapshots(true));
        page = context.newPage();
        fixtures = new E2eApiFixtures(browser, baseUrl());
    }

    protected String baseUrl() {
        return E2eEnvironment.baseUrl();
    }

    /** Opens an additional clean browser context (e.g. to verify a newly registered user in a separate session). */
    protected BrowserContext newIsolatedContext() {
        return browser.newContext(new Browser.NewContextOptions().setViewportSize(1280, 800));
    }

    private void closeContext(boolean saveTrace) {
        if (context == null) {
            return;
        }
        try {
            if (saveTrace) {
                Files.createDirectories(TRACE_DIR);
                context.tracing().stop(new Tracing.StopOptions().setPath(TRACE_DIR.resolve(currentTraceName)));
            } else {
                context.tracing().stop();
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not save Playwright trace: " + e.getMessage(), e);
        } finally {
            context.close();
            context = null;
            page = null;
        }
    }
}
