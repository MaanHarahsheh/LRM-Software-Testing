/*
 * Laith - R08
 * Checks how optional resource images are read and validated.
 * Covers omitted or invalid files, format detection, byte and pixel
 * limits, and preservation of the original image bytes.
 */
package model.resource;

import jakarta.servlet.http.Part;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.Test;
import static model.resource.ResourceImage.read;
import static org.junit.Assert.*;

public class ResourceImageTest {
    public static byte[] image(String format, int width, int height) throws IOException {
        var out = new ByteArrayOutputStream();
        var image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        assertTrue(ImageIO.write(image, format, out));
        return out.toByteArray();
    }

    // Padding after the PNG end marker changes the byte count without changing dimensions.
    public static byte[] png(int size) throws IOException {
        return Arrays.copyOf(image("png", 2, 2), size);
    }

    private record Upload(String filename, byte[] bytes) implements Part {
        public long getSize() { return bytes.length; }
        public String getSubmittedFileName() { return filename; }
        public InputStream getInputStream() throws IOException {
            if (bytes.length > 5242880) fail("Oversized image opened");
            if (filename.equals("broken")) throw new IOException("Stream unavailable");
            return new ByteArrayInputStream(bytes);
        }
        public String getName() { return "image"; }
        public String getContentType() { return "image/jpeg"; }
        public String getHeader(String name) { return null; }
        public Collection<String> getHeaders(String name) { return List.of(); }
        public Collection<String> getHeaderNames() { return List.of(); }
        public void write(String file) { throw new UnsupportedOperationException(); }
        public void delete() { throw new UnsupportedOperationException(); }
    }

    private void accept(byte[] bytes, String mime) throws IOException {
        var result = read(new Upload("test.jpg", bytes));
        assertEquals(mime, result.mime());
        assertArrayEquals(bytes, result.bytes());
    }

    private void reject(String name, byte[] bytes) {
        assertThrows(IllegalArgumentException.class, () -> read(new Upload(name, bytes)));
    }

    // R08: ResourceImage.read
    @Test public void optionalFile() throws IOException { // 8.1.1-2, 8.2.1
        assertNull(read(null));
        assertNull(read(new Upload("", new byte[0])));
        reject("", new byte[1]);
        reject("empty.jpg", new byte[0]);
    }

    @Test public void detectsActualFormat() throws IOException { // 8.1.3-5, 8.3.1, 8.4.3-4
        accept(image("jpeg", 2, 2), "image/jpeg");
        reject("fake.jpg", new byte[]{1,2,3});
        reject("bad.png", Arrays.copyOf(image("png", 2, 2), 16));
        reject("test.gif", image("gif", 2, 2));
        assertThrows(IOException.class, () -> read(new Upload("broken", new byte[1])));
    }

    @Test public void byteLimit() throws IOException { // 8.2.2, 8.4.1
        accept(png(5242880), "image/png");
        reject("large.png", png(5242881));
    }

    @Test public void pixelLimit() throws IOException { // 8.2.3
        accept(image("png", 4000, 4000), "image/png");
        reject("wide.png", image("png", 24961, 641));
    }
}
