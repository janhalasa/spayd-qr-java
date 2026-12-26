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
}
