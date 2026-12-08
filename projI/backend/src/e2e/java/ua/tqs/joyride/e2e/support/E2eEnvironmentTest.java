package ua.tqs.joyride.e2e.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class E2eEnvironmentTest {

    @TempDir
    Path tempDir;

    static Stream<Arguments> dotEnvValues() {
        return Stream.of(
                Arguments.of("abc # e2e", "abc"),
                Arguments.of("abc\t# trailing tab comment", "abc"),
                Arguments.of("whsec_test#keep", "whsec_test#keep"),
                Arguments.of("whsec_test#keep # e2e comment", "whsec_test#keep"),
                Arguments.of("\"abc\" # comment after double quotes", "abc"),
                Arguments.of("'abc' # comment after single quotes", "abc"),
                Arguments.of("\"abc # inside quotes\" # outside", "abc # inside quotes"),
                Arguments.of("'abc # inside single quotes' # outside", "abc # inside single quotes"),
                Arguments.of("\"escaped \\\"quote\\\"\" # comment", "escaped \"quote\""));
    }

    @ParameterizedTest(name = "line value [{0}] -> [{1}]")
    @MethodSource("dotEnvValues")
    @DisplayName("Parses .env values and strips inline comments like Docker Compose")
    void parsesValuesAndStripsInlineComments(String rawEntry, String expected) throws IOException {
        Path envFile = tempDir.resolve(".env");
        Files.writeString(envFile, "STRIPE_WEBHOOK_SECRET=" + rawEntry + "\n");

        Map<String, String> parsed = E2eEnvironment.parseDotEnv(envFile);

        assertThat(parsed).containsEntry("STRIPE_WEBHOOK_SECRET", expected);
    }

    @Test
    @DisplayName("Omits empty values and comment-only assignments in .env")
    void omitsEmptyAndCommentOnlyAssignments() throws IOException {
        Path envFile = tempDir.resolve(".env");
        Files.writeString(envFile, """
                # full-line comment
                EMPTY=
                COMMENT_ONLY=# inline comment with no value
                SPACED_COMMENT=   # another comment
                QUOTED_EMPTY=""
                VALID=present # comment
                """);

        Map<String, String> parsed = E2eEnvironment.parseDotEnv(envFile);

        assertThat(parsed).containsOnly(Map.entry("VALID", "present"));
    }
}
