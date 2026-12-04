package com.shine902.entry.support;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

/**
 * 中国大陆居民身份证号码校验（GB 11643-1999），支持 18 位与 15 位旧版。
 */
public final class IdCardValidator {

    private static final int[] WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final char[] CHECK_CODES = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};
    private static final DateTimeFormatter BIRTH_FORMAT = DateTimeFormatter.ofPattern("uuuuMMdd")
            .withResolverStyle(ResolverStyle.STRICT);

    private IdCardValidator() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("[^0-9Xx]", "").toUpperCase();
    }

    public static boolean isValid(String raw) {
        String id = normalize(raw);
        if (id.length() == 15) {
            return isValidLegacy(id);
        }
        if (id.length() != 18) {
            return false;
        }
        if (!id.substring(0, 17).matches("\\d{17}")) {
            return false;
        }
        if (!isValidBirthday(id.substring(6, 14))) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (id.charAt(i) - '0') * WEIGHTS[i];
        }
        return CHECK_CODES[sum % 11] == id.charAt(17);
    }

    private static boolean isValidLegacy(String id) {
        if (!id.matches("\\d{15}")) {
            return false;
        }
        return isValidBirthday("19" + id.substring(6, 12));
    }

    private static boolean isValidBirthday(String birthday) {
        try {
            LocalDate date = LocalDate.parse(birthday, BIRTH_FORMAT);
            LocalDate now = LocalDate.now();
            return !date.isAfter(now) && date.getYear() >= 1900;
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    public static String mask(String id) {
        if (id == null || id.length() < 8) {
            return "****";
        }
        if (id.length() == 18) {
            return id.substring(0, 3) + "***********" + id.substring(14);
        }
        return id.substring(0, 3) + "******" + id.substring(id.length() - 3);
    }

    public static String suffix(String id) {
        if (id == null || id.length() < 4) {
            return "****";
        }
        return id.substring(id.length() - 4);
    }
}
