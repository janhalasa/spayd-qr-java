package io.github.janhalasa.spaydqr.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import io.github.janhalasa.spaydqr.model.Payment;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

public class SpaydQrCodeGenerator {

    private static final String TITLE = "QR platba";

    public static byte[] generateQrCode(Payment payment, int size)
            throws IOException, WriterException {
        return generateQrCode(payment, size, false);
    }

    /** See {@link #generateQrCodeFromString(String, int, boolean)} for the border and title. */
    public static byte[] generateQrCode(Payment payment, int size, boolean includeBorderAndTitle)
            throws IOException, WriterException {
        return generateQrCodeFromString(SpaydSerializer.serialize(payment), size, includeBorderAndTitle);
    }

    public static byte[] generateQrCode(Payment payment, int size, boolean includeChecksum, boolean normalizeStrings)
            throws IOException, WriterException {
        return generateQrCode(payment, size, includeChecksum, normalizeStrings, false);
    }

    /** See {@link #generateQrCodeFromString(String, int, boolean)} for the border and title. */
    public static byte[] generateQrCode(Payment payment, int size, boolean includeChecksum, boolean normalizeStrings,
                                        boolean includeBorderAndTitle) throws IOException, WriterException {
        String code = SpaydSerializer.serialize(payment, includeChecksum, normalizeStrings);
        return generateQrCodeFromString(code, size, includeBorderAndTitle);
    }

    public static byte[] generateQrCodeFromString(String spaydString, int size) throws IOException, WriterException {
        return generateQrCodeFromString(spaydString, size, false);
    }

    /**
     * @param spaydString the text to encode. Characters outside ISO-8859-1 lose their accents, or become '?' if they
     *                    have no base letter in it.
     * @param size width and height of the image in pixels, including the border and title. The image is larger
     *             if the code does not fit.
     * @param includeBorderAndTitle true draws the border and the "QR platba" title according to
     *                              https://qr-platba.cz/graficky-manual/. The title needs the Arial font installed,
     *                              otherwise Java uses its default font.
     */
    public static byte[] generateQrCodeFromString(String spaydString, int size, boolean includeBorderAndTitle)
            throws IOException, WriterException {
        if (size < 0) {
            throw new IllegalArgumentException("Size cannot be negative, got: " + size);
        }
        ByteArrayOutputStream pngOutputStream = new ByteArrayOutputStream();
        if (includeBorderAndTitle) {
            // Size 0 and no margin give one pixel per module
            ImageIO.write(drawBorderAndTitle(encode(spaydString, 0, 0), size), "PNG", pngOutputStream);
        } else {
            // The QR standard requires a white border of 4 modules
            ImageIO.write(toImage(encode(spaydString, size, 4)), "PNG", pngOutputStream);
        }
        return pngOutputStream.toByteArray();
    }

    private static BitMatrix encode(String spaydString, int size, int margin) throws WriterException {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        hints.put(EncodeHintType.CHARACTER_SET, "ISO-8859-1");
        hints.put(EncodeHintType.MARGIN, margin);
        return new QRCodeWriter().encode(SpaydSerializer.toIso88591(spaydString), BarcodeFormat.QR_CODE, size, size, hints);
    }

    private static BufferedImage toImage(BitMatrix pixels) {
        BufferedImage image = new BufferedImage(pixels.getWidth(), pixels.getHeight(), BufferedImage.TYPE_BYTE_BINARY);
        // Much faster than image.setRGB(), which converts the color of every pixel. 0 is black, 1 is white.
        WritableRaster raster = image.getRaster();
        for (int y = 0; y < pixels.getHeight(); y++) {
            for (int x = 0; x < pixels.getWidth(); x++) {
                raster.setSample(x, y, 0, pixels.get(x, y) ? 0 : 1);
            }
        }
        return image;
    }

    /** All dimensions are multiples of the module size, called "T" in the graphic manual. */
    private static BufferedImage drawBorderAndTitle(BitMatrix modules, int size) {
        int count = modules.getWidth();
        int heightInModules = count + 2 * 4 + 4 + 1; // code, quiet zone, title, border lines
        int t = Math.max(1, size / heightInModules);
        int imageSize = Math.max(size, heightInModules * t);
        // The manual says 1.5 pt, but an image has no physical size, so this keeps the ratio of the manual's drawing
        int line = Math.max(1, Math.round(t / 4f));

        int frameInner = (count + 2 * 4) * t;
        int frameOuter = frameInner + 2 * line;
        int left = (imageSize - frameOuter) / 2;
        int top = (imageSize - heightInModules * t) / 2;
        int codeLeft = left + line + 4 * t;
        int codeTop = top + line + 4 * t;

        BufferedImage image = new BufferedImage(imageSize, imageSize, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, imageSize, imageSize);
        g.setColor(Color.BLACK);
        g.fillRect(left, top, frameOuter, frameOuter);
        g.setColor(Color.WHITE);
        g.fillRect(left + line, top + line, frameInner, frameInner);
        // Gap in the bottom line: the title 16T wide and 2T on both sides
        g.fillRect(codeLeft - 2 * t, top + line + frameInner, (2 + 16 + 2) * t, line);

        g.setColor(Color.BLACK);
        for (int y = 0; y < count; y++) {
            for (int x = 0; x < count; x++) {
                if (modules.get(x, y)) {
                    g.fillRect(codeLeft + x * t, codeTop + y * t, t, t);
                }
            }
        }

        // Scaling the outline fits the title into 16T x 4T with any font
        Shape title = new Font("Arial", Font.BOLD, 100)
                .createGlyphVector(new FontRenderContext(null, true, true), TITLE).getOutline();
        Rectangle2D bounds = title.getBounds2D();
        double scale = Math.min(16 * t / bounds.getWidth(), 4 * t / bounds.getHeight());
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate(codeLeft, top + frameOuter);
        g.scale(scale, scale);
        g.translate(-bounds.getX(), -bounds.getY());
        g.fill(title);
        g.dispose();
        return image;
    }
}
