package pt.klx.learninghub.shared.util;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

/** CSV export with UTF-8 BOM, CRLF and spreadsheet formula-injection protection (SECURITY_ANALYSIS.md). */
public final class Csv {

    private Csv() {
    }

    public static byte[] write(List<String> header, List<List<String>> rows, char delimiter) {
        StringWriter w = new StringWriter();
        w.write('﻿');
        CSVFormat f = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).setRecordSeparator("\r\n").get();
        try (CSVPrinter p = new CSVPrinter(w, f)) {
            p.printRecord(header);
            for (List<String> r : rows) {
                p.printRecord(r.stream().map(Csv::safe).toList());
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return w.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Prefixes cells that a spreadsheet would execute as a formula. */
    public static String safe(String v) {
        if (v == null || v.isEmpty()) {
            return "";
        }
        char c = v.charAt(0);
        return c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r' ? "'" + v : v;
    }
}
