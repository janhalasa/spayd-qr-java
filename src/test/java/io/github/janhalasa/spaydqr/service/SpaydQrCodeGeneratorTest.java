package io.github.janhalasa.spaydqr.service;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import io.github.janhalasa.spaydqr.model.BankAccount;
import io.github.janhalasa.spaydqr.model.Payment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SpaydQrCodeGeneratorTest {

    private static String decode(byte[] png) throws Exception {
        BufferedImageLuminanceSource source = new BufferedImageLuminanceSource(ImageIO.read(new ByteArrayInputStream(png)));
        return new QRCodeReader()
                .decode(new BinaryBitmap(new HybridBinarizer(source)), Map.of(DecodeHintType.PURE_BARCODE, true))
                .getText();
    }

    @Test
    void givenPaymentString_whenGenerateQrCode_thenValidQrCode() throws Exception {
        String spaydString = "SPD*1.0*ACC:CZ5508000000001234567899+GIBACZPX*AM:123.45*CC:CZK*DT:20290131*MSG:ZPRAVA PRO PRIJEMCE";
        byte[] qrCode = SpaydQrCodeGenerator.generateQrCodeFromString(spaydString, 100);
        assertEquals(spaydString, decode(qrCode));
    }

    @Test
    void givenCharactersOutsideIso88591_whenGenerateQrCodeFromString_thenOnlyTheirAccentsStripped() throws Exception {
        String prefix = "SPD*1.0*ACC:CZ5508000000001234567899*MSG:";
        byte[] qrCode = SpaydQrCodeGenerator.generateQrCodeFromString(prefix + "Příč", 256);
        assertEquals(prefix + "Príc", decode(qrCode));
    }

    @Test
    void givenPayment_whenGenerateQrCode_thenValidQrCode() throws Exception {
        Payment payment = Payment.builder()
                .bankAccount(new BankAccount("CZ5508000000001234567899", "GIBACZPX"))
                .amount(new java.math.BigDecimal("123.45"))
                .currencyCode("CZK")
                .paymentDueDate(java.time.LocalDate.of(2029, 1, 31))
                .paymentNote("ZPRAVA PRO PRIJEMCE")
                .build();
        byte[] qrCode = SpaydQrCodeGenerator.generateQrCode(payment, 100);
        assertEquals(SpaydSerializer.serialize(payment), decode(qrCode));
    }

    @Test
    void givenPayment_whenGenerateQrCodeWithChecksum_thenValidQrCode() throws Exception {
        Payment payment = Payment.builder()
                .bankAccount(new BankAccount("CZ5508000000001234567899", "GIBACZPX"))
                .amount(new java.math.BigDecimal("123.45"))
                .currencyCode("CZK")
                .paymentDueDate(java.time.LocalDate.of(2029, 1, 31))
                .paymentNote("Zpráva pro příjemce")
                .build();
        byte[] qrImage = SpaydQrCodeGenerator.generateQrCode(payment, 100, true, false);
        assertEquals(SpaydSerializer.serialize(payment, true, false), decode(qrImage));
        // java.nio.file.Files.write(java.nio.file.Path.of("spayd-qr.png"), qrImage);
    }

    @ParameterizedTest
    @ValueSource(ints = {232, 290}) // sizes where the code fills the whole image if it has no border
    void givenDarkBackground_whenGenerateQrCode_thenReadable(int size) throws Exception {
        String spaydString = "SPD*1.0*ACC:CZ5508000000001234567899*AM:1.00";
        BufferedImage qrCode = ImageIO.read(new ByteArrayInputStream(
                SpaydQrCodeGenerator.generateQrCodeFromString(spaydString, size)));
        BufferedImage darkPage = new BufferedImage(size + 100, size + 100, BufferedImage.TYPE_INT_RGB);
        darkPage.createGraphics().drawImage(qrCode, 50, 50, null);

        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(darkPage)));
        assertEquals(spaydString, new QRCodeReader().decode(bitmap).getText());
    }

    @ParameterizedTest
    @ValueSource(ints = {100, 256, 1000})
    void givenBorderAndTitle_whenGenerateQrCode_thenReadable(int size) throws Exception {
        Payment payment = Payment.builder().bankAccount(new BankAccount("CZ5508000000001234567899")).build();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(
                SpaydQrCodeGenerator.generateQrCode(payment, size, true)));

        assertEquals(size, image.getWidth());
        assertEquals(size, image.getHeight());
        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(image)));
        assertEquals(SpaydSerializer.serialize(payment), new QRCodeReader().decode(bitmap).getText());
    }

    @Test
    void givenBorderAndTitle_whenGenerateQrCode_thenDrawnAccordingToManual() throws Exception {
        // 25 modules, so the image is 25 + 13 modules high. With 8 pixels per module, the border is 2 pixels wide.
        int t = 8;
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(
                SpaydQrCodeGenerator.generateQrCodeFromString("SPD*1.0*ACC:CZ5508000000001234567899", 38 * t, true)));
        int frameWidth = (25 + 8) * t + 4;
        int left = (38 * t - frameWidth) / 2;
        int codeLeft = left + 2 + 4 * t;
        int bottomLine = frameWidth - 1;

        assertTrue(isBlack(image, left, 0));
        assertFalse(isBlack(image, left - 1, 0));
        assertTrue(isBlack(image, left + frameWidth - 1, bottomLine));
        assertFalse(isBlack(image, codeLeft - 1, 2 + 4 * t)); // quiet zone
        assertTrue(isBlack(image, codeLeft, 2 + 4 * t)); // first module
        // the gap in the bottom line starts 2T before the title and ends 2T after its 16T
        assertTrue(isBlack(image, codeLeft - 2 * t - 1, bottomLine));
        for (int x = codeLeft - 2 * t; x < codeLeft + 18 * t; x++) {
            assertFalse(isBlack(image, x, bottomLine));
        }
        assertTrue(isBlack(image, codeLeft + 18 * t, bottomLine));
        // the title is under the border and only within its 16T x 4T
        boolean titleFound = false;
        for (int y = frameWidth; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (isBlack(image, x, y)) {
                    titleFound = true;
                    assertTrue(x >= codeLeft && x < codeLeft + 16 * t && y < frameWidth + 4 * t, x + "," + y);
                }
            }
        }
        assertTrue(titleFound);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void givenNegativeSize_whenGenerateQrCode_thenException(boolean includeBorderAndTitle) {
        assertThrows(IllegalArgumentException.class, () -> SpaydQrCodeGenerator.generateQrCodeFromString(
                "SPD*1.0*ACC:CZ5508000000001234567899", -1, includeBorderAndTitle));
    }

    private static boolean isBlack(BufferedImage image, int x, int y) {
        return (image.getRGB(x, y) & 0xFF) < 128;
    }
}
