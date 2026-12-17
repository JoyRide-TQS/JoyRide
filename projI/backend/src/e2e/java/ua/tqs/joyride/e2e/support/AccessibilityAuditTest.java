package ua.tqs.joyride.e2e.support;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.deque.html.axecore.results.Check;
import com.deque.html.axecore.results.CheckedNode;
import com.deque.html.axecore.results.Rule;

/** Which accessibility problems fail a test (NFR9), without a browser. */
class AccessibilityAuditTest {

    private final AccessibilityAudit audit = new AccessibilityAudit();

    @ParameterizedTest
    @ValueSource(strings = {"serious", "critical"})
    void aSeriousOrCriticalProblemFailsWithItsPageRuleAndElement(String impact) {
        audit.record("Search", List.of(problem("color-contrast", impact)), List.of());

        assertThatThrownBy(audit::assertPassed)
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("[Search] color-contrast (" + impact + ")")
                .hasMessageContaining("<button></button>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"moderate", "minor"})
    void aLesserProblemDoesNotFail(String impact) {
        audit.record("Search", List.of(problem("region", impact)), List.of());

        assertThatCode(audit::assertPassed).doesNotThrowAnyException();
    }

    @Test
    void theProblemsOfEveryPageAreReportedTogether() {
        audit.record("Search", List.of(problem("label", "critical")), List.of());
        audit.record("Cart", List.of(problem("button-name", "critical")), List.of());

        assertThatThrownBy(audit::assertPassed)
                .hasMessageContaining("2 serious or critical")
                .hasMessageContaining("[Search] label")
                .hasMessageContaining("[Cart] button-name");
    }

    /** Otherwise a page whose contrast was never measured would pass. */
    @Test
    void aRuleThatCrashedFails() {
        Rule crashed = problem("color-contrast", "serious");
        Check error = new Check();
        error.setId("error-occurred");
        crashed.getNodes().get(0).setNone(List.of(error));

        audit.record("Trips", List.of(), List.of(crashed));

        assertThatThrownBy(audit::assertPassed).hasMessageContaining("could not finish: [Trips] color-contrast");
    }

    @Test
    void aRuleThatOnlyNeedsAHumanToDecideDoesNotFail() {
        audit.record("Home", List.of(), List.of(problem("color-contrast", "serious")));

        assertThatCode(audit::assertPassed).doesNotThrowAnyException();
    }

    @Test
    void anAuditThatCheckedNothingFails() {
        assertThatThrownBy(audit::assertPassed).hasMessageContaining("No page was checked");
    }

    private static Rule problem(String id, String impact) {
        CheckedNode node = new CheckedNode();
        node.setHtml("<button></button>");
        node.setFailureSummary("Fix this");
        Rule rule = new Rule();
        rule.setId(id);
        rule.setImpact(impact);
        rule.setNodes(List.of(node));
        return rule;
    }
}
