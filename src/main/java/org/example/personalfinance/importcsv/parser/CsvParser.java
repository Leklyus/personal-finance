package org.example.personalfinance.importcsv.parser;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * Парсер CSV-выписок.
 * Формат: date;amount;description (UTF-8, разделитель ;)
 *
 * <p>Ошибки формата (неверная дата, нечисловая сумма, пустое описание) не прерывают
 * разбор: строка попадает в счётчик ошибок. Если в одном дне есть хотя бы одна
 * невалидная строка, весь день считается невалидным и пропускается целиком
 * (нельзя импортировать день частично).
 */
public class CsvParser {

    private static final String EXPECTED_HEADER = "date;amount;description";

    public record CsvRow(LocalDate date, BigDecimal amount, String description) {}

    /**
     * Результат разбора: валидные дни и количество строк с ошибками.
     */
    public record ParseResult(Map<LocalDate, List<CsvRow>> validDays, int errorRows) {}

    /**
     * Проверяет заголовок файла.
     */
    public static boolean isValidHeader(String firstLine) {
        return firstLine != null && EXPECTED_HEADER.equals(firstLine.trim());
    }

    /**
     * Парсит CSV-содержимое, группирует валидные строки по дате.
     *
     * @throws IllegalArgumentException если файл пустой
     */
    public static ParseResult parse(String csvContent) {
        if (csvContent == null || csvContent.isBlank()) {
            throw new IllegalArgumentException("Файл пустой");
        }

        Map<LocalDate, List<CsvRow>> validRowsByDay = new LinkedHashMap<>();
        Map<LocalDate, Integer> rowCountByDay = new LinkedHashMap<>();
        Set<LocalDate> invalidDays = new LinkedHashSet<>();
        int unparseableRows = 0;

        try (CSVParser parser = CSVFormat.Builder.create(CSVFormat.DEFAULT)
                .setDelimiter(';')
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .build()
                .parse(new StringReader(csvContent))) {

            for (CSVRecord record : parser) {
                LocalDate date;
                try {
                    date = LocalDate.parse(record.get("date").trim());
                } catch (Exception e) {
                    // Дату не разобрать — день неизвестен, учитываем строку как ошибку.
                    unparseableRows++;
                    continue;
                }

                rowCountByDay.merge(date, 1, Integer::sum);

                try {
                    BigDecimal amount = parseAmount(record.get("amount"));
                    String description = record.get("description").trim();
                    if (description.isEmpty()) {
                        throw new IllegalArgumentException("Пустое описание");
                    }
                    validRowsByDay.computeIfAbsent(date, k -> new ArrayList<>())
                            .add(new CsvRow(date, amount, description));
                } catch (Exception e) {
                    invalidDays.add(date);
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Ошибка парсинга CSV: " + e.getMessage(), e);
        }

        int errorRows = unparseableRows;
        for (LocalDate day : invalidDays) {
            validRowsByDay.remove(day);
            errorRows += rowCountByDay.getOrDefault(day, 0);
        }

        return new ParseResult(validRowsByDay, errorRows);
    }

    private static BigDecimal parseAmount(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Пустая сумма");
        }
        // BigDecimal корректно разбирает и "+100.00", и "-100.00", и "100.00".
        return new BigDecimal(raw.trim());
    }
}
