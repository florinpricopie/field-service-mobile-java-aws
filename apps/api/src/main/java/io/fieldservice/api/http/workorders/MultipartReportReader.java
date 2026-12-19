package io.fieldservice.api.http.workorders;

import io.fieldservice.api.http.common.HttpFailure;
import io.fieldservice.api.workorders.contract.request.CompleteWorkOrderRequest;
import org.apache.commons.fileupload2.core.MultipartInput;
import org.apache.commons.fileupload2.core.ParameterParser;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import static io.fieldservice.api.http.common.HttpFailure.Kind.INVALID_INPUT;
import static io.fieldservice.api.http.common.HttpFailure.Kind.PHOTO_TOO_LARGE;
import static io.fieldservice.api.http.common.HttpFailure.Kind.UNSUPPORTED_REPORT_FORMAT;

final class MultipartReportReader {
    private static final int MAX_PHOTO_BYTES = 5 * 1024 * 1024;
    private static final int MAX_NOTE_BYTES = 8 * 1024;
    private static final int MAX_HEADER_BYTES = 8 * 1024;
    private static final int MAX_BODY_BYTES = MAX_PHOTO_BYTES + 32 * 1024;
    private static final int MAX_ENCODED_BYTES = 4 * ((MAX_BODY_BYTES + 2) / 3);

    private MultipartReportReader() {}

    static CompleteWorkOrderRequest read(String orderId, String contentType, String body, boolean base64Encoded,
                                         UnaryOperator<String> validateNote) {
        if (!"multipart/form-data".equalsIgnoreCase(mediaType(contentType))) {
            throw new HttpFailure(UNSUPPORTED_REPORT_FORMAT, "Use multipart/form-data for the report");
        }
        String boundary = parameters(contentType).get("boundary");
        if (body == null || boundary == null || boundary.isEmpty() || boundary.length() > 70
                || !boundary.chars().allMatch(character -> character >= 32 && character <= 126)) {
            throw invalidParts();
        }
        if (body.length() > (base64Encoded ? MAX_ENCODED_BYTES : MAX_BODY_BYTES)) {
            throw tooLarge();
        }

        try {
            byte[] bytes = base64Encoded ? Base64.getDecoder().decode(body) : body.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_BODY_BYTES) {
                throw tooLarge();
            }
            MultipartInput input = MultipartInput.builder().setInputStream(new ByteArrayInputStream(bytes))
                    .setBoundary(boundary.getBytes(StandardCharsets.US_ASCII))
                    .setMaxPartHeaderSize(MAX_HEADER_BYTES).get();
            return readParts(orderId, input, validateNote);
        } catch (IOException | IllegalArgumentException failure) {
            throw invalidParts(failure);
        }
    }

    private static CompleteWorkOrderRequest readParts(String orderId, MultipartInput input,
                                                      UnaryOperator<String> validateNote) throws IOException {
        String note = null;
        byte[] photo = null;
        String photoType = null;
        for (boolean hasPart = input.skipPreamble(); hasPart; hasPart = input.readBoundary()) {
            String headers = input.readHeaders();
            String disposition = partHeader(headers, "Content-Disposition");
            if (!"form-data".equalsIgnoreCase(mediaType(disposition))) {
                throw invalidParts();
            }
            Map<String, String> attributes = parameters(disposition);
            String field = attributes.get("name");
            boolean file = attributes.containsKey("filename") || attributes.containsKey("filename*");
            if ("note".equals(field) && !file && note == null) {
                byte[] text = readPart(input, MAX_NOTE_BYTES);
                if (text.length > MAX_NOTE_BYTES) {
                    throw invalidParts();
                }
                note = new String(text, StandardCharsets.UTF_8);
            } else if ("photo".equals(field) && file && photo == null) {
                photo = readPart(input, MAX_PHOTO_BYTES);
                if (photo.length > MAX_PHOTO_BYTES) {
                    throw tooLarge();
                }
                photoType = mediaType(partHeader(headers, "Content-Type"));
            } else {
                throw invalidParts();
            }
        }

        if (note == null || photo == null) {
            throw invalidParts();
        }
        String trimmed = validateNote.apply(note);
        validateJpeg(photo, photoType);
        return new CompleteWorkOrderRequest(orderId, trimmed, photo);
    }

    private static void validateJpeg(byte[] photo, String mediaType) {
        var invalid = new HttpFailure(UNSUPPORTED_REPORT_FORMAT, "The photo must be a valid JPEG");
        if (!"image/jpeg".equalsIgnoreCase(mediaType) || photo.length < 4
                || (photo[0] & 0xff) != 0xff || (photo[1] & 0xff) != 0xd8) {
            throw invalid;
        }
        // Allow data after EOI. The request size cap also bounds the marker scan.
        int end = photo.length - 2;
        while (end > 1 && ((photo[end] & 0xff) != 0xff || (photo[end + 1] & 0xff) != 0xd9)) {
            end--;
        }
        if (end == 1) {
            throw invalid;
        }
        var reader = ImageIO.getImageReadersByFormatName("JPEG").next();
        // Inspect the JPEG header and dimensions without decoding pixels or verifying entropy data.
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(photo, 0, end + 2))) {
            reader.setInput(stream, true, true);
            long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
            if (pixels <= 0 || pixels > 268_402_689L) {
                throw invalid;
            }
        } catch (IOException | IllegalArgumentException failure) {
            throw new HttpFailure(UNSUPPORTED_REPORT_FORMAT, invalid.getMessage(), failure);
        } finally {
            reader.dispose();
        }
    }

    private static byte[] readPart(MultipartInput input, int limit) throws IOException {
        // The multipart stream owns an in-memory request body. Stop reading as soon as the limit is exceeded.
        return input.newInputStream().readNBytes(limit + 1);
    }

    private static String partHeader(String headers, String name) {
        for (String line : headers.split("\r\n")) {
            int colon = line.indexOf(':');
            if (colon >= 0 && name.equalsIgnoreCase(line.substring(0, colon))) {
                return line.substring(colon + 1).strip();
            }
        }
        return null;
    }

    private static Map<String, String> parameters(String header) {
        ParameterParser parser = new ParameterParser();
        parser.setLowerCaseNames(true);
        return parser.parse(header, ';');
    }

    private static String mediaType(String header) {
        return header == null ? "" : header.split(";", 2)[0].strip();
    }

    private static HttpFailure invalidParts() {
        return invalidParts(null);
    }

    private static HttpFailure invalidParts(Throwable cause) {
        return new HttpFailure(INVALID_INPUT, "Provide one note and one photo", cause);
    }

    private static HttpFailure tooLarge() {
        return new HttpFailure(PHOTO_TOO_LARGE, "The photo must be at most 5 MiB");
    }
}
