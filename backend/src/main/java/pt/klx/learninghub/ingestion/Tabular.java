package pt.klx.learninghub.ingestion;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.LoggerFactory;

import pt.klx.learninghub.shared.api.ApiException;

/** Reads CSV (UTF-8, optional BOM) and XLSX sheets into header-keyed rows with their source row number. */
public final class Tabular {

    /** @param row 1-based file row (the header is row 1) */
    public record Row_(int row, Map<String, String> values) {

        public String get(String header) {
            return values.get(header);
        }
    }

    public record Table(List<String> headers, List<Row_> rows) {
    }

    private Tabular() {
    }

    public static Table csv(byte[] bytes, char delimiter) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == '﻿') {
            text = text.substring(1);
        }
        CSVFormat fmt = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).setHeader().setSkipHeaderRecord(true)
            .setAllowMissingColumnNames(true).setIgnoreEmptyLines(true).setTrim(false).get();
        try (CSVParser p = CSVParser.parse(new StringReader(text), fmt)) {
            List<String> headers = p.getHeaderNames().stream().map(h -> h == null ? "" : h.trim()).toList();
            List<Row_> rows = new ArrayList<>();
            for (CSVRecord r : p) {
                Map<String, String> m = new LinkedHashMap<>();
                for (int i = 0; i < headers.size() && i < r.size(); i++) {
                    if (!headers.get(i).isEmpty()) {
                        m.put(headers.get(i), r.get(i));
                    }
                }
                rows.add(new Row_((int) r.getRecordNumber() + 1, m));
            }
            return new Table(headers, rows);
        } catch (IOException | RuntimeException e) {
            throw ApiException.invalid("import.unreadableCsv", "The CSV file could not be read");
        }
    }

    private static final long MAX_XML_BYTES = 64L * 1024 * 1024;

    /**
     * Minimal streaming reader for the first worksheet: shared, inline, ISO-date ("d"), boolean and numeric
     * cells. DTDs and external entities are disabled; decompressed parts are size-capped.
     */
    public static Table xlsx(byte[] bytes) {
        try {
            Map<String, byte[]> parts = new java.util.HashMap<>();
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                ZipEntry e;
                while ((e = zip.getNextEntry()) != null) {
                    String n = e.getName();
                    if (n.equals("xl/sharedStrings.xml") || n.startsWith("xl/worksheets/sheet")) {
                        parts.put(n, zip.readNBytes((int) MAX_XML_BYTES));
                    }
                }
            }
            List<String> shared = sharedStrings(parts.get("xl/sharedStrings.xml"));
            byte[] sheet = parts.get("xl/worksheets/sheet1.xml");
            if (sheet == null) {
                sheet = parts.entrySet().stream().filter(en -> en.getKey().endsWith(".xml"))
                    .sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue).findFirst().orElseThrow();
            }
            List<Map<Integer, String>> raw = new ArrayList<>();
            List<Integer> rowNumbers = new ArrayList<>();
            XMLStreamReader x = factory().createXMLStreamReader(new ByteArrayInputStream(sheet));
            Map<Integer, String> current = null;
            int col = -1;
            String type = null;
            StringBuilder value = null;
            while (x.hasNext()) {
                int ev = x.next();
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    switch (x.getLocalName()) {
                        case "row" -> {
                            current = new java.util.TreeMap<>();
                            String r = x.getAttributeValue(null, "r");
                            rowNumbers.add(r == null ? raw.size() + 1 : Integer.parseInt(r));
                        }
                        case "c" -> {
                            col = column(x.getAttributeValue(null, "r"), current == null ? 0 : current.size());
                            type = x.getAttributeValue(null, "t");
                            value = new StringBuilder();
                        }
                        case "v", "t" -> {
                            if (value != null) {
                                value.append(x.getElementText());
                            }
                        }
                        default -> { }
                    }
                } else if (ev == XMLStreamConstants.END_ELEMENT) {
                    if (x.getLocalName().equals("c") && current != null && value != null) {
                        String v = value.toString();
                        if ("s".equals(type) && !v.isEmpty()) {
                            v = shared.get(Integer.parseInt(v.trim()));
                        } else if ("b".equals(type)) {
                            v = "1".equals(v) ? "true" : "false";
                        }
                        current.put(col, v);
                        value = null;
                    } else if (x.getLocalName().equals("row") && current != null) {
                        raw.add(current);
                        current = null;
                    }
                }
            }
            if (raw.isEmpty()) {
                return new Table(List.of(), List.of());
            }
            Map<Integer, String> head = raw.get(0);
            int width = head.keySet().stream().max(Integer::compare).orElse(-1) + 1;
            List<String> headers = new ArrayList<>();
            for (int c = 0; c < width; c++) {
                headers.add(head.getOrDefault(c, "").trim());
            }
            List<Row_> rows = new ArrayList<>();
            for (int i = 1; i < raw.size(); i++) {
                Map<Integer, String> r = raw.get(i);
                if (r.values().stream().allMatch(String::isBlank)) {
                    continue;
                }
                Map<String, String> m = new LinkedHashMap<>();
                for (int c = 0; c < width; c++) {
                    if (!headers.get(c).isEmpty()) {
                        m.put(headers.get(c), r.getOrDefault(c, ""));
                    }
                }
                rows.add(new Row_(rowNumbers.get(i), m));
            }
            return new Table(headers, rows);
        } catch (IOException | XMLStreamException | RuntimeException e) {
            LoggerFactory.getLogger(Tabular.class).warn("Workbook could not be read", e);
            throw ApiException.invalid("import.unreadableXlsx", "The workbook could not be read");
        }
    }

    private static List<String> sharedStrings(byte[] xml) throws XMLStreamException {
        List<String> out = new ArrayList<>();
        if (xml == null) {
            return out;
        }
        XMLStreamReader x = factory().createXMLStreamReader(new ByteArrayInputStream(xml));
        StringBuilder sb = null;
        while (x.hasNext()) {
            int ev = x.next();
            if (ev == XMLStreamConstants.START_ELEMENT) {
                if (x.getLocalName().equals("si")) {
                    sb = new StringBuilder();
                } else if (x.getLocalName().equals("t") && sb != null) {
                    sb.append(x.getElementText());
                }
            } else if (ev == XMLStreamConstants.END_ELEMENT && x.getLocalName().equals("si") && sb != null) {
                out.add(sb.toString());
                sb = null;
            }
        }
        return out;
    }

    private static XMLInputFactory factory() {
        XMLInputFactory f = XMLInputFactory.newInstance();
        f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return f;
    }

    /** "AB12" -> 27 (0-based column). */
    private static int column(String ref, int fallback) {
        if (ref == null) {
            return fallback;
        }
        int c = 0;
        for (char ch : ref.toCharArray()) {
            if (!Character.isLetter(ch)) {
                break;
            }
            c = c * 26 + (Character.toUpperCase(ch) - 'A' + 1);
        }
        return c - 1;
    }
}
