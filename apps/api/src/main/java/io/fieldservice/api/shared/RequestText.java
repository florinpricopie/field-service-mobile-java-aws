package io.fieldservice.api.shared;

import java.util.regex.Pattern;

public final class RequestText {
    private static final Pattern SURROUNDING_WHITESPACE = Pattern.compile("^[\\p{Z}\\s\\uFEFF]+|[\\p{Z}\\s\\uFEFF]+$");

    private RequestText() {}

    public static String trim(String value) {
        return SURROUNDING_WHITESPACE.matcher(value).replaceAll("");
    }
}
