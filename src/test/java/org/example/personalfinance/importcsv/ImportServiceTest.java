package org.example.personalfinance.importcsv;

import org.example.personalfinance.importcsv.parser.CsvParser;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImportServiceTest {

    @Test
    void shouldParseValidCsvHeader() {
        assertThat(CsvParser.isValidHeader("date;amount;description")).isTrue();
        assertThat(CsvParser.isValidHeader("wrong;header")).isFalse();
    }

    @Test
    void shouldRejectEmptyFile() {
        assertThatThrownBy(() -> CsvParser.parse(""))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldParseValidRows() {
        String csv = "date;amount;description\n2026-01-01;-100.00;Кофе\n2026-01-01;+50.00;Кэшбэк\n";
        CsvParser.ParseResult result = CsvParser.parse(csv);
        assertThat(result.errorRows()).isZero();
        assertThat(result.validDays()).containsKey(java.time.LocalDate.of(2026, 1, 1));
        assertThat(result.validDays().get(java.time.LocalDate.of(2026, 1, 1))).hasSize(2);
    }

    @Test
    void invalidRowMakesWholeDayInvalid() {
        String csv = "date;amount;description\n2026-01-01;-100.00;Кофе\n2026-01-01;abc;Плохо\n";
        CsvParser.ParseResult result = CsvParser.parse(csv);
        assertThat(result.validDays()).isEmpty();
        assertThat(result.errorRows()).isEqualTo(2);
    }
}
