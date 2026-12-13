package org.example.personalfinance.importcsv;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ImportServiceTest {

    @Test
    void shouldParseValidCsvHeader() {
        assertThat(CsvParser.isValidHeader("date;amount;description")).isTrue();
        assertThat(CsvParser.isValidHeader("wrong;header")).isFalse();
    }

    @Test
    void shouldRejectEmptyFile() {
        assertThatThrownBy(() -> CsvParser.parse(""))
                .isInstanceOf(Exception.class);
    }
}
