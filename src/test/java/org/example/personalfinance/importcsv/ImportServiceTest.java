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
                .isInstanceOf(RuntimeException.class);
    }
}
