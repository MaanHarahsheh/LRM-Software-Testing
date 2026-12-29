package model.resource;

import java.io.*;
import javax.imageio.ImageIO;
import jakarta.servlet.http.Part;

public record ResourceImage(byte[] bytes, String mime) {
    public static final int LIMIT = 5 * 1024 * 1024;

    public static ResourceImage read(Part part) throws IOException {
        if (part == null || (part.getSize() == 0 && "".equals(part.getSubmittedFileName()))) return null;
        if (part.getSize() > LIMIT) throw new IllegalArgumentException("Image exceeds 5 MB.");
        byte[] data;
        try (var stream = part.getInputStream()) {
            data = stream.readAllBytes();
        }
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            var readers = ImageIO.getImageReaders(input);
            if (readers.hasNext()) {
                var reader = readers.next();
                try {
                    reader.setInput(input);
                    String format = reader.getFormatName().toLowerCase(java.util.Locale.ROOT);
                    if ((format.equals("png") || format.equals("jpeg"))
                            && (long) reader.getWidth(0) * reader.getHeight(0) <= 16000000
                            && reader.read(0) != null) {
                        return new ResourceImage(data, "image/" + format);
                    }
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | RuntimeException invalid) {
            // Treat damaged image headers and decoder errors as form errors.
        }
        throw new IllegalArgumentException("Choose a valid PNG or JPEG image up to 16 megapixels.");
    }
}
