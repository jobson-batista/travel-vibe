package br.com.travelvibe.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.travelvibe.common.BusinessException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

class UsernamesTest {

    @ParameterizedTest
    @CsvSource({"ana,ana", "'  Dev.Jobson ',dev.jobson", "@beto_1,beto_1", "1ab,1ab",
            "abcdefghijabcdefghijabcdefghij,abcdefghijabcdefghijabcdefghij"})
    void acceptsAndNormalizes(String raw, String expected) {
        assertThat(Usernames.check(raw)).isEqualTo(expected);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "ab", ".ana", "_ana", "ana silva", "joão", "ana@x.com", "ana-b",
            "abcdefghijabcdefghijabcdefghijk", "@@ana"})
    void refusesInvalidNamesWithAReadableMessage(String raw) {
        assertThatThrownBy(() -> Usernames.check(raw))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getMessage()).isEqualTo(Usernames.MESSAGE);
                });
    }
}
