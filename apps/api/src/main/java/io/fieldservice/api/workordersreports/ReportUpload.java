package io.fieldservice.api.workordersreports;

import io.fieldservice.api.ApiFailure;
import io.fieldservice.api.RequestText;
import org.apache.commons.fileupload2.core.MultipartInput;
import org.apache.commons.fileupload2.core.ParameterParser;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

public record ReportUpload(String note, byte[] photo) {
    private static final int MAX_PHOTO_BYTES = 5 * 1024 * 1024;
    private static final int MAX_NOTE_BYTES = 8 * 1024;
    private static final int MAX_HEADER_BYTES = 8 * 1024;
    private static final int MAX_BODY_BYTES = MAX_PHOTO_BYTES + 32 * 1024;
    private static final int MAX_ENCODED_BYTES = 4 * ((MAX_BODY_BYTES + 2) / 3);

    public static ReportUpload read(String contentType, String body, boolean base64Encoded) {
        if (!"multipart/form-data".equalsIgnoreCase(mediaType(contentType))) {
            throw new ApiFailure(415, "Use multipart/form-data for the report");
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
            return readParts(input);
        } catch (IOException | IllegalArgumentException failure) {
            throw invalidParts();
        }
    }

    private static ReportUpload readParts(MultipartInput input) throws IOException {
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
                note = RequestText.trim(new String(text, StandardCharsets.UTF_8));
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
        if (note.isEmpty() || note.codePointCount(0, note.length()) > 1_000) {
            throw new ApiFailure(400, "The note must contain 1 to 1,000 characters");
        }
        if (!"image/jpeg".equalsIgnoreCase(photoType) || !isDecodableJpeg(photo)) {
            throw new ApiFailure(415, "The photo must be a valid JPEG");
        }
        return new ReportUpload(note, photo);
    }

    private static byte[] readPart(MultipartInput input, int limit) throws IOException {
        // The multipart stream owns an in-memory request body. Stop reading as soon as the limit is exceeded.
        return input.newInputStream().readNBytes(limit + 1);
    }

    private static boolean isDecodableJpeg(byte[] photo) {
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(photo))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                return false;
            }
            var reader = readers.next();
            try {
                if (!"JPEG".equalsIgnoreCase(reader.getFormatName())) {
                    return false;
                }
                var warning = new AtomicBoolean();
                reader.addIIOReadWarningListener((source, message) -> warning.set(true));
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                // Match the source decoder's pixel limit and bound the size of the decoded raster.
                if ((long) width * height > 268_402_689L) {
                    return false;
                }
                int sample = Math.ceilDiv(Math.max(width, height), 1_600);
                var params = reader.getDefaultReadParam();
                params.setSourceSubsampling(sample, sample, 0, 0);
                return reader.read(0, params) != null && !warning.get();
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException failure) {
            return false;
        }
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

    private static ApiFailure invalidParts() {
        return new ApiFailure(400, "Provide one note and one photo");
    }

    private static ApiFailure tooLarge() {
        return new ApiFailure(413, "The photo must be at most 5 MiB");
    }
}
