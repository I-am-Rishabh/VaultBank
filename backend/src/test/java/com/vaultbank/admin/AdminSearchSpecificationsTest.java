package com.vaultbank.admin;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AdminSearchSpecificationsTest {

    @ParameterizedTest(name = "[{0}] -> [{1}]")
    @CsvSource(delimiter = '|', value = {
            "priya|priya",
            "100%|100\\%",
            "a_b|a\\_b",
            "c:\\x|c:\\\\x"
    })
    void likeWildcardsInUserInputAreEscaped(String input, String expected) {
        assertThat(AdminSearchSpecifications.escape(input)).isEqualTo(expected);
    }
}
