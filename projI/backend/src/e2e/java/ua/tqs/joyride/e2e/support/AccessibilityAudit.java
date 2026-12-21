package ua.tqs.joyride.e2e.support;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.deque.html.axecore.playwright.AxeBuilder;
import com.deque.html.axecore.results.AxeResults;
import com.deque.html.axecore.results.Rule;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.ReducedMotion;

/**
 * Checks pages with axe-core (NFR9, SCRUM-451). Problems of {@code serious} or {@code critical} impact fail the test;
 * the others are only logged. The problems of every page are gathered and reported together by {@link #assertPassed()},
 * so one run shows all there is to fix.
 */
public final class AccessibilityAudit {

    private static final Logger LOG = LoggerFactory.getLogger(AccessibilityAudit.class);
    private static final Set<String> FAILING_IMPACTS = Set.of("serious", "critical");
    /** The check axe-core adds to a rule that threw an error. */
    private static final String CRASHED_CHECK = "error-occurred";
    /** The tiles and markers drawn by Leaflet, on which axe-core's contrast rule crashes; the map has its own label. */
    private static final String MAP_DRAWING = ".leaflet-map-pane";

    private final List<String> failures = new ArrayList<>();
    private int checkedPages;

    /**
     * Checks the page as it is now: wait for its content first. Motion is reduced, so that no half-faded text is
     * measured.
     */
    public void check(String pageName, Page page) {
        page.emulateMedia(new Page.EmulateMediaOptions().setReducedMotion(ReducedMotion.REDUCE));
        AxeResults results = new AxeBuilder(page).exclude(MAP_DRAWING).analyze();
        record(pageName, results.getViolations(), results.getIncomplete());
    }

    void record(String pageName, List<Rule> violations, List<Rule> undecided) {
        checkedPages++;
        for (Rule violation : violations) {
            String problem = describe(pageName, violation);
            if (FAILING_IMPACTS.contains(violation.getImpact())) {
                failures.add(problem);
            } else {
                LOG.warn("Accessibility, not failing the test: {}", problem);
            }
        }
        // A rule that crashed checked nothing more on that page: without this, its problems would pass unseen
        undecided.stream().filter(AccessibilityAudit::crashed)
                .forEach(rule -> failures.add("axe-core could not finish: " + describe(pageName, rule)));
    }

    private static boolean crashed(Rule rule) {
        return rule.getNodes().stream()
                .flatMap(node -> Stream.of(node.getAny(), node.getAll(), node.getNone()))
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .anyMatch(check -> CRASHED_CHECK.equals(check.getId()));
    }

    /** Fails with every serious or critical problem found, or when no page was checked. */
    public void assertPassed() {
        if (checkedPages == 0) {
            throw new AssertionError("No page was checked for accessibility.");
        }
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " serious or critical accessibility problems:\n"
                    + String.join("\n", failures));
        }
    }

    private static String describe(String pageName, Rule violation) {
        String elements = violation.getNodes().stream()
                .map(node -> "\n    " + node.getHtml() + "\n      " + String.valueOf(node.getFailureSummary())
                        .replaceAll("\\s+", " "))
                .collect(Collectors.joining());
        return "[%s] %s (%s): %s %s%s".formatted(pageName, violation.getId(), violation.getImpact(),
                violation.getHelp(), violation.getHelpUrl(), elements);
    }
}
