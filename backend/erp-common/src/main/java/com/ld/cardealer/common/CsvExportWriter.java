package com.ld.cardealer.common;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class CsvExportWriter {

    private static final String BOM = "\uFEFF";
    private static final String LINE_END = "\r\n";
    private static final java.util.regex.Pattern SAFE_NUMBER =
            java.util.regex.Pattern.compile("^-?\\d+(?:\\.\\d+)?$");

    private CsvExportWriter() {
    }

    public static BufferedWriter open(OutputStream outputStream) throws IOException {
        BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(outputStream, StandardCharsets.UTF_8));
        writer.write(BOM);
        return writer;
    }

    public static void writeRow(BufferedWriter writer, List<?> cells) throws IOException {
        List<?> safeCells = cells == null ? List.of() : cells;
        for (int i = 0; i < safeCells.size(); i++) {
            if (i > 0) {
                writer.write(',');
            }
            writer.write(escapeCell(formatCell(safeCells.get(i))));
        }
        writer.write(LINE_END);
    }

    public static String formatCell(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Number number) {
            return formatNumber(number);
        }
        String text = String.valueOf(value);
        if (text.isEmpty()) {
            return "";
        }
        if (SAFE_NUMBER.matcher(text).matches()) {
            return text;
        }
        return protectFormula(text);
    }

    public static String escapeCell(String cell) {
        if (cell == null || cell.isEmpty()) {
            return "";
        }
        String protectedCell = protectFormula(cell);
        if (protectedCell.indexOf(',') >= 0 || protectedCell.indexOf('"') >= 0
                || protectedCell.indexOf('\r') >= 0 || protectedCell.indexOf('\n') >= 0) {
            return "\"" + protectedCell.replace("\"", "\"\"") + "\"";
        }
        return protectedCell;
    }

    public static String protectFormula(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (SAFE_NUMBER.matcher(text).matches()) {
            return text;
        }
        char first = text.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@'
                || first == '\t' || first == '\r') {
            return "'" + text;
        }
        return text;
    }

    public static String formatCents(Long cents) {
        if (cents == null) {
            return "";
        }
        return BigDecimal.valueOf(cents, 2).toPlainString();
    }

    public static String maskMobile(String mobile) {
        if (mobile == null || mobile.isBlank()) {
            return mobile;
        }
        String trimmed = mobile.trim();
        if (trimmed.length() < 7) {
            return "****";
        }
        return trimmed.substring(0, 3) + "****" + trimmed.substring(trimmed.length() - 4);
    }

    public static String maskIdCard(String idCard) {
        if (idCard == null || idCard.isBlank()) {
            return idCard;
        }
        String trimmed = idCard.trim();
        if (trimmed.length() < 10) {
            return "****";
        }
        return trimmed.substring(0, 4) + "**********" + trimmed.substring(trimmed.length() - 4);
    }

    private static String formatNumber(Number number) {
        if (number instanceof BigDecimal decimal) {
            return decimal.toPlainString();
        }
        if (number instanceof Double || number instanceof Float) {
            return BigDecimal.valueOf(number.doubleValue()).toPlainString();
        }
        return String.valueOf(number);
    }
}
