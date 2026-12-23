package com.soa.gr6.lms.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;

import org.junit.jupiter.api.Test;

import com.soa.gr6.lms.validation.PasswordPolicy.Rule;

class PasswordPolicyStrictTest {

    @Test
    void minimumLengthCountsCodePointsNotUtf16CodeUnits() {
        // 7 code points but 8 Java chars: must still be rejected for MIN_LENGTH only.
        assertThat(PasswordPolicy.violations("Aa1!😀ab")).containsExactly(Rule.MIN_LENGTH);
        // 8 code points, 9 Java chars: valid.
        assertThat(PasswordPolicy.isAcceptable("Aa1!😀abc")).isTrue();
    }

    @Test
    void maximumLengthIsMeasuredInUtf8BytesIncludingMultibyteAndEmoji() {
        String exactly72 = "Aa1!" + "ế".repeat(22) + "xx"; // 4 + 66 + 2 = 72 bytes
        assertThat(exactly72.getBytes(java.nio.charset.StandardCharsets.UTF_8)).hasSize(72);
        assertThat(PasswordPolicy.isAcceptable(exactly72)).isTrue();
        assertThat(PasswordPolicy.violations(exactly72 + "x")).containsExactly(Rule.MAX_BYTES);

        String emojiBytes = "Aa1!" + "😀".repeat(18); // 4 + 72 = 76 bytes
        assertThat(PasswordPolicy.violations(emojiBytes)).containsExactly(Rule.MAX_BYTES);
    }

    @Test
    void nullAndEmptyReportEveryRuleExceptMaximumBytes() {
        EnumSet<Rule> expected = EnumSet.of(
                Rule.MIN_LENGTH, Rule.DIGIT, Rule.LOWERCASE, Rule.UPPERCASE, Rule.SPECIAL);

        assertThat(PasswordPolicy.violations(null)).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(PasswordPolicy.violations("")).containsExactlyInAnyOrderElementsOf(expected);
    }
}
