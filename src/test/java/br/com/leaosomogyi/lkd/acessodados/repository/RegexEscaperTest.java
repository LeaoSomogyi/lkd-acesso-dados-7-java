package br.com.leaosomogyi.lkd.acessodados.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Pattern;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** A mesma tabela do repo .NET: as duas stacks têm de mandar a MESMA regex para o Mongo. */
class RegexEscaperTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "a.b   | a\\.b",
            "(x)   | \\(x\\)",
            "c++   | c\\+\\+",
            "50%   | 50%",
            "[A-Z] | \\[A\\-Z\\]",
            "x\\y  | x\\\\y",
            "ção   | ção",
            "a b#c | a b#c",
            "^$?*{}| \\^\\$\\?\\*\\{\\}"})
    void escapes(String text, String expected) {
        assertThat(RegexEscaper.escape(text)).isEqualTo(expected);
        assertThat(Pattern.compile(RegexEscaper.escape(text)).matcher(text).matches()).isTrue();
    }
}
