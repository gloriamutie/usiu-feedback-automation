package com.usiu.feedback.survey.service;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PushbackReader;
import java.io.UncheckedIOException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import com.usiu.feedback.survey.exception.InvalidSurveyException;

@Component
public class RecipientCsvReader {
    public static final int MAX_ROWS = 10000;

    public List<String> read(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new InvalidSurveyException("CSV file is empty");
        var decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
        try (var reader = new PushbackReader(new InputStreamReader(file.getInputStream(), decoder), 1)) {
            // Accept UTF-8 files exported by spreadsheets with a leading BOM.
            int first = reader.read();
            if (first != -1 && first != '\uFEFF') reader.unread(first);
            var format = CSVFormat.RFC4180.builder().setIgnoreEmptyLines(false).setTrim(true).get();
            try (var parser = format.parse(reader)) {
                boolean headerSeen = false;
                List<String> emails = new ArrayList<>();
                for (var record : parser) {
                    if (emails.size() >= MAX_ROWS) throw new InvalidSurveyException("CSV exceeds 10000 rows");
                    if (record.size() != 1) {
                        throw new InvalidSurveyException("CSV row " + record.getRecordNumber() + " must contain one email column");
                    }
                    String value = record.get(0);
                    if (!headerSeen && !value.isBlank()) {
                        if (!value.equals("email")) {
                            throw new InvalidSurveyException("CSV must contain exactly one column named email");
                        }
                        headerSeen = true;
                    } else {
                        emails.add(value);
                    }
                }
                if (!headerSeen) throw new InvalidSurveyException("CSV must contain a header named email");
                return emails;
            }
        } catch (IOException | UncheckedIOException | IllegalArgumentException exception) {
            throw new InvalidSurveyException("CSV is malformed or is not valid UTF-8");
        }
    }
}
