package io.fieldservice.api.http.workorders;

import io.fieldservice.api.http.common.HttpFailure;
import io.fieldservice.api.workorders.application.complete.ReportCompletionRules;
import io.fieldservice.api.workorders.contract.WorkOrderFailure;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.function.UnaryOperator;
import javax.imageio.ImageIO;

import static io.fieldservice.api.http.common.HttpFailure.Kind.INVALID_INPUT;
import static io.fieldservice.api.http.common.HttpFailure.Kind.PHOTO_TOO_LARGE;
import static io.fieldservice.api.http.common.HttpFailure.Kind.UNSUPPORTED_REPORT_FORMAT;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class MultipartReportReaderTest {
    private static final String BOUNDARY = "field-service-test-boundary";
    private static final String CONTENT_TYPE = "multipart/form-data; boundary=\"" + BOUNDARY + "\"";
    private static final String VALID_NOTE = "  Pressure checked.  ";
    private static final int FIVE_MIB = 5 * 1024 * 1024;
    private static final String ORDER_ID = "test-order";
    private static final UnaryOperator<String> NOTES = new ReportCompletionRules()::validateAndTrim;

    @Test
    void acceptsAnExactlyFiveMiBJpegAfterDecodingTheLambdaEvent() throws IOException {
        byte[] photo = jpeg(FIVE_MIB);
        var upload = MultipartReportReader.read(ORDER_ID, CONTENT_TYPE, multipart(VALID_NOTE, photo), true, NOTES);
        assertEquals(ORDER_ID, upload.orderId());
        assertEquals("Pressure checked.", upload.note());
        assertArrayEquals(photo, upload.photo());
    }

    @Test
    void rejectsAJpegOneByteAboveTheLimit() throws IOException {
        String body = multipart(VALID_NOTE, jpeg(FIVE_MIB + 1));
        var failure = assertThrows(HttpFailure.class, () -> MultipartReportReader.read(ORDER_ID, CONTENT_TYPE, body, true, NOTES));
        assertEquals(PHOTO_TOO_LARGE, failure.kind());
    }

    @Test
    void aMissingPhotoPartTakesPriorityOverAnInvalidNote() throws IOException {
        String body = multipart(" \u00a0 ", null);

        var failure = assertThrows(HttpFailure.class, () -> MultipartReportReader.read(ORDER_ID, CONTENT_TYPE, body, true, NOTES));

        assertEquals(INVALID_INPUT, failure.kind());
        assertEquals("Provide one note and one photo", failure.getMessage());
    }

    @Test
    void anInvalidNoteTakesPriorityOverAnUndecodableJpeg() throws IOException {
        String body = multipart(" \u00a0 ", new byte[] {1, 2, 3});

        var failure = assertThrows(WorkOrderFailure.class, () -> MultipartReportReader.read(ORDER_ID, CONTENT_TYPE, body, true, NOTES));

        assertEquals(WorkOrderFailure.Kind.INVALID_INPUT, failure.kind());
        assertEquals("The note must contain 1 to 1,000 characters", failure.getMessage());
    }

    @Test
    void aValidNoteStillRequiresAJpegHeaderAndEndMarker() throws IOException {
        byte[] padded = jpeg(1_024);
        int end = padded.length - 1;
        while (padded[end] == 0) {
            end--;
        }
        var truncated = Arrays.copyOf(padded, end);
        byte[] markersOnly = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xd9};
        for (byte[] photo : new byte[][] {new byte[0], new byte[] {1, 2, 3}, truncated, markersOnly}) {
            String body = multipart(VALID_NOTE, photo);
            var failure = assertThrows(HttpFailure.class,
                    () -> MultipartReportReader.read(ORDER_ID, CONTENT_TYPE, body, true, NOTES));
            assertEquals(UNSUPPORTED_REPORT_FORMAT, failure.kind());
            assertEquals("The photo must be a valid JPEG", failure.getMessage());
        }
    }

    private static byte[] jpeg(int size) throws IOException {
        var image = new BufferedImage(32, 24, BufferedImage.TYPE_INT_RGB);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", bytes);
        return Arrays.copyOf(bytes.toByteArray(), size);
    }

    private static String multipart(String note, byte[] photo) throws IOException {
        var body = new ByteArrayOutputStream();
        body.writeBytes(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"note\"\r\n\r\n"
                + note).getBytes(StandardCharsets.UTF_8));
        if (photo != null) {
            body.writeBytes(("\r\n--" + BOUNDARY + "\r\n"
                    + "Content-Disposition: form-data; name=\"photo\"; filename=\"valve.jpg\"\r\n"
                    + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.writeBytes(photo);
        }
        body.writeBytes(("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(body.toByteArray());
    }
}
