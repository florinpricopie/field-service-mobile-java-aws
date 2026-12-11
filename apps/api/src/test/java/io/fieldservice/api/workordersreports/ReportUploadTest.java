package io.fieldservice.api.workordersreports;

import io.fieldservice.api.ApiFailure;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class ReportUploadTest {
    private static final String BOUNDARY = "field-service-test-boundary";
    private static final String CONTENT_TYPE = "multipart/form-data; boundary=\"" + BOUNDARY + "\"";
    private static final int FIVE_MIB = 5 * 1024 * 1024;

    @Test
    void acceptsAnExactlyFiveMiBJpegAfterDecodingTheLambdaEvent() throws IOException {
        byte[] photo = jpeg(FIVE_MIB);
        ReportUpload upload = ReportUpload.read(CONTENT_TYPE, multipart(photo), true);
        assertEquals("Pressure checked.", upload.note());
        assertArrayEquals(photo, upload.photo());
    }

    @Test
    void rejectsAJpegOneByteAboveTheLimit() throws IOException {
        String body = multipart(jpeg(FIVE_MIB + 1));
        assertEquals(413, assertThrows(ApiFailure.class, () -> ReportUpload.read(CONTENT_TYPE, body, true)).status());
    }

    private static byte[] jpeg(int size) throws IOException {
        var image = new BufferedImage(32, 24, BufferedImage.TYPE_INT_RGB);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", bytes);
        return Arrays.copyOf(bytes.toByteArray(), size);
    }

    private static String multipart(byte[] photo) throws IOException {
        var body = new ByteArrayOutputStream();
        body.writeBytes(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"note\"\r\n\r\n"
                + "  Pressure checked.  \r\n--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"photo\"; filename=\"valve.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(photo);
        body.writeBytes(("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(body.toByteArray());
    }
}
