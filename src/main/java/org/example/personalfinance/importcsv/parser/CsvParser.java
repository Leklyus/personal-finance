package org.example.personalfinance.importcsv.parser;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Парсер CSV-выписок.
 * Формат: date;amount;description (UTF-8, разделитель ;)
 */
public class CsvParser {

    private static final String EXPECTED_HEADER = "date;amount;description";

    public record CsvRow(LocalDate date, BigDecimal amount, String description) {}

    /**
     * Проверяет заголовок файла.
     */
    public static boolean isValidHeader(String firstLine) {
        return EXPECTED_HEADER.equals(firstLine.trim());
    }

    /**
     * Парсит CSV-содержимое и группирует строки по дате.
     */
    public static Map<LocalDate, List<CsvRow>> parse(String csvContent) {
        try {
            Map<LocalDate, List<CsvRow>> result = new HashMap<>();

            try (CSVParser parser = CSVFormat.Builder.create(CSVFormat.DEFAULT)
                    .setDelimiter(';')
                    .setHeader()
                    .setSkipHeaderRecord(true)
                    .setIgnoreEmptyLines(true)
                    .build()
                    .parse(new StringReader(csvContent))) {

                for (CSVRecord record : parser) {
                    String dateStr = record.get("date").trim();
                    String amountStr = record.get("amount").trim();
                    String description = record.get("description").trim();

                    LocalDate date = LocalDate.parse(dateStr);
                    BigDecimal amount = new BigDecimal(amountStr.replace("-", "-").replace("+", ""));
                    // Handle sign: minus means expense, plus means income
                    if (amountStr.startsWith("-")) {
                        amount = amount.negate();
                    } else if (amountStr.startsWith("+")) {
                        amount = amount.abs();
                    } else {
                        amount = amount.abs();
                    }

                    CsvRow row = new CsvRow(date, amount, description);
                    result.computeIfAbsent(date, k -> new ArrayList<>()).add(row);
                }
            }

            return result;
        } catch (IOException e) {
            throw new RuntimeException("Ошибка парсинга CSV: " + e.getMessage(), e);
        }
    }
}
