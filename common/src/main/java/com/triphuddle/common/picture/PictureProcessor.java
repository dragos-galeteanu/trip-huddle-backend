package com.triphuddle.common.picture;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Turns an uploaded picture into the JPEGs that are served. Each is drawn again from the pixels, so nothing of the
 * original file is kept: no EXIF, and so no GPS location or camera details. The EXIF orientation is applied first,
 * so phone photos stay the right way up.
 */
public final class PictureProcessor {

    // Larger than any phone photo, and small enough that decoding can't exhaust the memory.
    static final long MAX_PIXELS = 50_000_000L;
    private static final float JPEG_QUALITY = 0.85f;

    static {
        // Registers the WebP reader, which isn't found on its own from inside a Spring Boot jar.
        ImageIO.scanForPlugins();
    }

    private PictureProcessor() {
    }

    /**
     * Crop the picture to a centred square and draw it at each size, never larger than the original.
     *
     * @param picture the uploaded file
     * @param sizes the sides of the squares, in pixels
     * @return a JPEG for each size, in the same order
     * @throws IllegalStateException if the file is not a JPEG, PNG or WebP picture, or is too large
     */
    public static List<byte[]> squares(byte[] picture, int... sizes) {
        BufferedImage image = upright(picture);
        int side = Math.min(image.getWidth(), image.getHeight());
        BufferedImage square = image.getSubimage((image.getWidth() - side) / 2, (image.getHeight() - side) / 2,
                side, side);
        List<byte[]> renditions = new ArrayList<>();
        for (int size : sizes) {
            int target = Math.min(size, side);
            renditions.add(jpeg(scaled(square, target, target)));
        }
        return renditions;
    }

    /**
     * Draw the picture so its longest side is at most the given length, keeping its proportions.
     *
     * @param picture the uploaded file
     * @param longestSide the longest side, in pixels
     * @return the JPEG
     * @throws IllegalStateException if the file is not a JPEG, PNG or WebP picture, or is too large
     */
    public static byte[] fitted(byte[] picture, int longestSide) {
        BufferedImage image = upright(picture);
        double ratio = Math.min(1.0, (double) longestSide / Math.max(image.getWidth(), image.getHeight()));
        return jpeg(scaled(image, Math.max(1, (int) Math.round(image.getWidth() * ratio)),
                Math.max(1, (int) Math.round(image.getHeight() * ratio))));
    }

    private static BufferedImage upright(byte[] picture) {
        BufferedImage image = decode(picture);
        int orientation = ExifOrientation.of(picture);
        if (orientation <= 1) {
            return image;
        }
        int w = image.getWidth();
        int h = image.getHeight();
        // x' = m00 x + m01 y + m02, y' = m10 x + m11 y + m12, for each EXIF orientation.
        AffineTransform transform = switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);
            default -> new AffineTransform(0, -1, 1, 0, 0, w);
        };
        boolean isTurned = orientation >= 5;
        BufferedImage turned = new BufferedImage(isTurned ? h : w, isTurned ? w : h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = turned.createGraphics();
        try {
            graphics.drawImage(image, transform, null);
        } finally {
            graphics.dispose();
        }
        return turned;
    }

    private static BufferedImage decode(byte[] picture) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(picture))) {
            Iterator<ImageReader> readers = input == null ? null : ImageIO.getImageReaders(input);
            if (readers == null || !readers.hasNext()) {
                throw new IllegalStateException("The file is not a JPEG, PNG or WebP picture");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                // Checked before decoding: a small file can hold a picture too large to hold in memory.
                if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS) {
                    throw new IllegalStateException("The picture has more than %d pixels".formatted(MAX_PIXELS));
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof IllegalStateException illegalState) {
                throw illegalState;
            }
            throw new IllegalStateException("The picture could not be read", e);
        }
    }

    // Halves the picture while it is more than twice too big, then draws the rest bicubically: one bicubic step
    // from far larger loses detail.
    private static BufferedImage scaled(BufferedImage image, int width, int height) {
        BufferedImage current = image;
        while (current.getWidth() / 2 >= width && current.getHeight() / 2 >= height) {
            current = draw(current, current.getWidth() / 2, current.getHeight() / 2);
        }
        return draw(current, width, height);
    }

    // Draws on white, as JPEG has no transparency.
    private static BufferedImage draw(BufferedImage image, int width, int height) {
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(image, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static byte[] jpeg(BufferedImage image) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(output);
            ImageWriteParam params = writer.getDefaultWriteParam();
            params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            params.setCompressionQuality(JPEG_QUALITY);
            // No metadata is passed on, so the JPEG carries none of the original's.
            writer.write(null, new IIOImage(image, null, null), params);
        } catch (IOException e) {
            throw new IllegalStateException("The picture could not be written", e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }
}
