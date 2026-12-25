package com.ld.cardealer.common;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CsvExportWriterTest {

    @Test
    void writesUtf8BomCrLfHeaderAndRows() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (BufferedWriter writer = CsvExportWriter.open(output)) {
            CsvExportWriter.writeRow(writer, List.of("订单号", "金额"));
            CsvExportWriter.writeRow(writer, List.of("SO-1", "120.50"));
        }

        byte[] bytes = output.toByteArray();
        assertThat(bytes[0]).isEqualTo((byte) 0xEF);
        assertThat(bytes[1]).isEqualTo((byte) 0xBB);
        assertThat(bytes[2]).isEqualTo((byte) 0xBF);
        assertThat(new String(bytes, StandardCharsets.UTF_8))
                .isEqualTo("\uFEFF订单号,金额\r\nSO-1,120.50\r\n");
    }

    @Test
    void escapesCommasQuotesAndLineBreaksPerRfc4180() {
        assertThat(CsvExportWriter.escapeCell("a,b")).isEqualTo("\"a,b\"");
        assertThat(CsvExportWriter.escapeCell("a\"b")).isEqualTo("\"a\"\"b\"");
        assertThat(CsvExportWriter.escapeCell("a\nb")).isEqualTo("\"a\nb\"");
        assertThat(CsvExportWriter.escapeCell("a\rb")).isEqualTo("\"a\rb\"");
        assertThat(CsvExportWriter.escapeCell("plain")).isEqualTo("plain");
    }

    @Test
    void prefixesFormulaInjectionCharactersForTextCells() {
        for (String dangerous : List.of("=CMD()", "+1+1", "-1+1", "@SUM(A1:A2)", "\t=1", "\r=1")) {
            assertThat(CsvExportWriter.formatCell(dangerous))
                    .as("dangerous cell %s", dangerous)
                    .isEqualTo("'" + dangerous);
        }
        assertThat(CsvExportWriter.formatCell("normal")).isEqualTo("normal");
        assertThat(CsvExportWriter.formatCell("")).isEmpty();
        assertThat(CsvExportWriter.formatCell(null)).isEmpty();
    }

    @Test
    void leavesSafeNumericValuesAndNegativeAmountsIntact() {
        assertThat(CsvExportWriter.formatCell(-12050L)).isEqualTo("-12050");
        assertThat(CsvExportWriter.formatCell(-120.50)).isEqualTo("-120.5");
        assertThat(CsvExportWriter.formatCell("-120.50")).isEqualTo("-120.50");
        assertThat(CsvExportWriter.formatCell("-1+1")).isEqualTo("'-1+1");
    }

    @Test
    void formatsCentsAsYuanWithTwoDecimals() {
        assertThat(CsvExportWriter.formatCents(null)).isEmpty();
        assertThat(CsvExportWriter.formatCents(0L)).isEqualTo("0.00");
        assertThat(CsvExportWriter.formatCents(5L)).isEqualTo("0.05");
        assertThat(CsvExportWriter.formatCents(12050L)).isEqualTo("120.50");
        assertThat(CsvExportWriter.formatCents(-12050L)).isEqualTo("-120.50");
        assertThat(CsvExportWriter.formatCents(245000000L)).isEqualTo("2450000.00");
    }

    @Test
    void masksMobileAndIdCard() {
        assertThat(CsvExportWriter.maskMobile("13812345678")).isEqualTo("138****5678");
        assertThat(CsvExportWriter.maskMobile("123456")).isEqualTo("****");
        assertThat(CsvExportWriter.maskMobile(null)).isNull();
        assertThat(CsvExportWriter.maskIdCard("330102199001011234"))
                .isEqualTo("3301**********1234");
        assertThat(CsvExportWriter.maskIdCard("12345")).isEqualTo("****");
    }

    @Test
    void writeRowProtectsTextFormulaButKeepsFormattedNegativeCents() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (BufferedWriter writer = CsvExportWriter.open(output)) {
            CsvExportWriter.writeRow(writer, Arrays.asList(
                    "=CMD()", CsvExportWriter.formatCents(-12050L), -12050L, "a,b", null));
        }
        String csv = new String(output.toByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).contains("'=CMD(),-120.50,-12050,\"a,b\",\r\n");
    }
}
