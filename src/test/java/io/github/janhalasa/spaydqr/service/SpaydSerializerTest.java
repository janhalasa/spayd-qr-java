package io.github.janhalasa.spaydqr.service;

import io.github.janhalasa.spaydqr.model.BankAccount;
import io.github.janhalasa.spaydqr.model.Payment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Generování řetězce SPAYD – základní parametry:
 * https://qr-platba.cz/pro-vyvojare/restful-api/#generator-string
 * https://api.paylibo.com/paylibo/generator/string
 */
public class SpaydSerializerTest {

    @Test
    void givenIbanAndBic_whenSerialize_thenValidSpaydString() {
        String expected = "SPD*1.0*ACC:CZ5508000000001234567899+GIBACZPX";
        Payment payment = Payment.builder()
                .bankAccount(new BankAccount("CZ5508000000001234567899", "GIBACZPX"))
                .build();
        String result = SpaydSerializer.serialize(payment);
        assertEquals(expected, result);
    }

    @Test
    void givenIbanNull_whenSerialize_thenException() {
        Payment payment = Payment.builder()
                .build();
        Exception exception = assertThrows(Exception.class, () -> SpaydSerializer.serialize(payment));
        assertEquals("Bank account (IBAN) is required", exception.getMessage());
    }

    @Test
    void givenAllFieldsSet_whenSerialize_thenValidSpaydString() {
        String expected = "SPD*1.0*ACC:CZ5508000000001234567899+GIBACZPX*ALT-ACC:SK3581800000510543524521+TATRSKBX,SK3112000000198742637541*AM:123.45*CC:CZK*DT:20290131*MSG:ZPRAVA PRO PRIJEMCE*X-KS:0308*X-SS:11111*X-VS:22222";

        Payment payment = Payment.builder()
                .bankAccount(new BankAccount("CZ5508000000001234567899", "GIBACZPX"))
                .alternativeBankAccounts(List.of(
                        new BankAccount("SK3581800000510543524521", "TATRSKBX"),
                        new BankAccount("SK3112000000198742637541")
                ))
                .amount(new BigDecimal("123.45"))
                .currencyCode("CZK")
                .paymentDueDate(LocalDate.of(2029, 1, 31))
                .variableSymbol("22222")
                .specificSymbol("11111")
                .constantSymbol("0308")
                .paymentNote("ZPRAVA PRO PRIJEMCE")
                .build();
        String result = SpaydSerializer.serialize(payment);
        assertEquals(expected, result);
    }

    @Test
    void givenTextsWithSpecialCharacters_whenSerialize_thenValidSpaydStringWithTextConvertedToIso88591() {
        String expected = "SPD*1.0*ACC:CZ5508000000001234567899+GIBACZPX*MSG:ZPRAVA PRO PRIJEMCE";

        Payment payment = Payment.builder()
                .bankAccount(new BankAccount("CZ5508000000001234567899", "GIBACZPX"))
                .paymentNote("   Zpráva pro příjemce   ")
                .build();
        String result = SpaydSerializer.serialize(payment);
        assertEquals(expected, result);
    }

    @Test
    void givenCrcIsRequired_whenSerialize_thenValidSpaydStringWithCrc() {
        String expected = "SPD*1.0*ACC:CZ5508000000001234567899+GIBACZPX*AM:123.45*CC:CZK*DT:20290131*MSG:ZPRAVA PRO PRIJEMCE*X-KS:0308*X-SS:11111*X-VS:22222*CRC32:84AB7D09";
        Payment payment = Payment.builder()
                .bankAccount(new BankAccount("CZ5508000000001234567899", "GIBACZPX"))
                .amount(new BigDecimal("123.45"))
                .currencyCode("CZK")
                .paymentDueDate(LocalDate.of(2029, 1, 31))
                .variableSymbol("22222")
                .specificSymbol("11111")
                .constantSymbol("0308")
                .paymentNote("ZPRAVA PRO PRIJEMCE")
                .build();
        String result = SpaydSerializer.serialize(payment, true, true);
        assertEquals(expected, result);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cs-CZ", "sk-SK", "en-US", "ar-EG"})
    void givenAnyDefaultLocale_whenSerialize_thenSameSpaydString(String languageTag) {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag(languageTag));
            Payment payment = Payment.builder()
                    .bankAccount(new BankAccount(CzechIbanGenerator.composeCzechIban("0800", "1234567899", null)))
                    .amount(new BigDecimal("123.45"))
                    .paymentNote("jidlo")
                    .build();
            assertEquals("SPD*1.0*ACC:CZ5508000000001234567899*AM:123.45*MSG:JIDLO", SpaydSerializer.serialize(payment));
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    void givenSeparatorsInValues_whenSerialize_thenEscaped() {
        Payment payment = Payment.builder()
                .bankAccount(new BankAccount("CZ5508000000001234567899"))
                .paymentNote("50% *AM:9999 %2A")
                .beneficiaryName("1*X-SS:2")
                .build();
        assertEquals("SPD*1.0*ACC:CZ5508000000001234567899*MSG:50%25 %2AAM:9999 %252A*RN:1%2AX-SS:2",
                SpaydSerializer.serialize(payment));
    }

    @Test
    void givenCrcStartsWithZero_whenSerialize_thenCrcHasEightCharacters() {
        Payment payment = Payment.builder()
                .bankAccount(new BankAccount("CZ5508000000001234567899"))
                .variableSymbol("21")
                .build();
        assertEquals("SPD*1.0*ACC:CZ5508000000001234567899*X-VS:21*CRC32:0B98224B", SpaydSerializer.serialize(payment, true, true));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void givenBlankIban_whenSerialize_thenException(String iban) {
        Payment main = Payment.builder().bankAccount(new BankAccount(iban)).build();
        Payment alternative = Payment.builder()
                .bankAccount(new BankAccount("CZ5508000000001234567899"))
                .alternativeBankAccounts(List.of(new BankAccount(iban)))
                .build();
        assertThrows(IllegalArgumentException.class, () -> SpaydSerializer.serialize(main));
        assertThrows(IllegalArgumentException.class, () -> SpaydSerializer.serialize(alternative));
    }

    @Test
    void givenFormattedIbanAndBlankBic_whenSerialize_thenPlainIban() {
        Payment payment = Payment.builder()
                .bankAccount(new BankAccount("CZ55 0800 0000 0012 3456 7899", "\u00A0"))
                .build();
        assertEquals("SPD*1.0*ACC:CZ5508000000001234567899", SpaydSerializer.serialize(payment));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0.01", "10000000"})
    void givenAmountOutOfRange_whenSerialize_thenException(String amount) {
        Payment payment = Payment.builder()
                .bankAccount(new BankAccount("CZ5508000000001234567899"))
                .amount(new BigDecimal(amount))
                .build();
        assertThrows(IllegalArgumentException.class, () -> SpaydSerializer.serialize(payment));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.00", "9999999.99"})
    void givenAmountAtLimit_whenSerialize_thenAccepted(String amount) {
        Payment payment = Payment.builder()
                .bankAccount(new BankAccount("CZ5508000000001234567899"))
                .amount(new BigDecimal(amount))
                .build();
        assertEquals("SPD*1.0*ACC:CZ5508000000001234567899*AM:" + amount, SpaydSerializer.serialize(payment));
    }

    @Test
    void givenCharactersOutsideIso88591_whenSerializeWithoutNormalization_thenOnlyTheirAccentsStripped() {
        Payment payment = Payment.builder()
                .bankAccount(new BankAccount("CZ5508000000001234567899"))
                .beneficiaryName("Ľubomír Łoś")
                .paymentNote("Příliš žluťoučký kůň ŘČĽ 5 €")
                .build();
        assertEquals("SPD*1.0*ACC:CZ5508000000001234567899*MSG:Prílis zlutoucký kun RCL 5 ?*RN:Lubomír Los",
                SpaydSerializer.serialize(payment, false, false));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "CZ5508000000001234567898", // wrong last digit
            "CZ5508000000001234567899,CZ5508000000001234567899",
            "1234567899/0800",
            "CZ55",
            "CZ2408000000001234567", // valid check digits, but too short
            "CZ590800000000123456789A" // valid check digits, but contains a letter
    })
    void givenInvalidIban_whenSerialize_thenException(String iban) {
        Payment payment = Payment.builder().bankAccount(new BankAccount(iban)).build();
        assertThrows(IllegalArgumentException.class, () -> SpaydSerializer.serialize(payment));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "CZ55\u00A00800\u00A00000\u00A00012\u00A03456\u00A07899",
            "CZ55-0800-0000-0012-3456-7899",
            "cz5508000000001234567899"
    })
    void givenIbanInOtherNotation_whenSerialize_thenPlainIban(String iban) {
        Payment payment = Payment.builder().bankAccount(new BankAccount(iban)).build();
        assertEquals("SPD*1.0*ACC:CZ5508000000001234567899", SpaydSerializer.serialize(payment));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "GIBACZPX,SK3112000000198742637541", // would add another account
            "GIBA CZPX",
            "GIBACZP",
            "GIBACZPXXX"
    })
    void givenInvalidBic_whenSerialize_thenException(String bic) {
        BankAccount account = new BankAccount("CZ5508000000001234567899", bic);
        Payment main = Payment.builder().bankAccount(account).build();
        Payment alternative = payment().alternativeBankAccounts(List.of(account)).build();
        assertThrows(IllegalArgumentException.class, () -> SpaydSerializer.serialize(main));
        assertThrows(IllegalArgumentException.class, () -> SpaydSerializer.serialize(alternative));
    }

    @ParameterizedTest
    @ValueSource(strings = {" gibaczpx ", "\u00A0GIBACZPX\u00A0", "GIBACZPXXXX"})
    void givenValidBic_whenSerialize_thenTrimmedAndUpperCase(String bic) {
        Payment payment = Payment.builder().bankAccount(new BankAccount("CZ5508000000001234567899", bic)).build();
        assertEquals("SPD*1.0*ACC:CZ5508000000001234567899+" + bic.replaceAll("[ \u00A0]", "").toUpperCase(Locale.ROOT),
                SpaydSerializer.serialize(payment));
    }

    @Test
    void givenAlternativeAccounts_whenSerialize_thenAtMost93CharactersAccepted() {
        String cz = "CZ5508000000001234567899"; // 24 characters
        String gb = "GB82WEST12345698765432"; // 22 characters
        Payment atLimit = payment().alternativeBankAccounts(List.of(
                new BankAccount(gb), new BankAccount(cz, "GIBACZPX"), new BankAccount(cz, "GIBACZPXXXX"))).build();
        Payment tooLong = payment().alternativeBankAccounts(List.of(
                new BankAccount(cz), new BankAccount(gb, "GIBACZPXXXX"), new BankAccount(gb, "GIBACZPXXXX"))).build();

        String altAcc = gb + "," + cz + "+GIBACZPX," + cz + "+GIBACZPXXXX";
        assertEquals(93, altAcc.length());
        assertEquals("SPD*1.0*ACC:" + cz + "*ALT-ACC:" + altAcc, SpaydSerializer.serialize(atLimit));
        Exception exception = assertThrows(IllegalArgumentException.class, () -> SpaydSerializer.serialize(tooLong));
        assertTrue(exception.getMessage().endsWith("got: 94"), exception.getMessage());
    }

    @Test
    void givenForeignIbanWithLetters_whenSerialize_thenAccepted() {
        Payment payment = Payment.builder().bankAccount(new BankAccount("GB82WEST12345698765432")).build();
        assertEquals("SPD*1.0*ACC:GB82WEST12345698765432", SpaydSerializer.serialize(payment));
    }

    private static Payment.PaymentBuilder payment() {
        return Payment.builder().bankAccount(new BankAccount("CZ5508000000001234567899"));
    }

    static Stream<Payment.PaymentBuilder> invalidFields() {
        return Stream.of(
                payment().currencyCode("Kč"),
                payment().originatorsReference("12345678901234567"),
                payment().beneficiaryName("A".repeat(36)),
                payment().paymentNote("A".repeat(61)),
                payment().notificationType("SMS"),
                payment().notificationAddress("a".repeat(321)),
                payment().constantSymbol("12345678901"),
                payment().variableSymbol("FA-2026"),
                payment().specificSymbol("1 2"));
    }

    @ParameterizedTest
    @MethodSource("invalidFields")
    void givenInvalidField_whenSerialize_thenException(Payment.PaymentBuilder builder) {
        assertThrows(IllegalArgumentException.class, () -> SpaydSerializer.serialize(builder.build()));
    }

    @Test
    void givenFieldsAtLimit_whenSerialize_thenAccepted() {
        Payment payment = payment()
                .currencyCode("czk")
                .originatorsReference("1234567890123456")
                .beneficiaryName("Ř".repeat(35))
                .paymentNote("*".repeat(60))
                .notificationType("E")
                .notificationAddress("ales.dynda@abc.cz")
                .constantSymbol("0000000308")
                .variableSymbol("1234567890")
                .specificSymbol("0")
                .build();
        assertEquals("SPD*1.0*ACC:CZ5508000000001234567899*CC:CZK*MSG:" + "%2A".repeat(60)
                        + "*NT:E*NTA:ales.dynda@abc.cz*RF:1234567890123456*RN:" + "R".repeat(35)
                        + "*X-KS:0000000308*X-SS:0*X-VS:1234567890",
                SpaydSerializer.serialize(payment));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void givenValuesSurroundedByWhitespace_whenSerialize_thenTrimmed(boolean normalizeStrings) {
        Payment payment = payment()
                .currencyCode(" CZK ").originatorsReference(" 1 ")
                .beneficiaryName("\u00A0" + "A".repeat(35) + "\u202F").paymentNote("\t\u00A0 A B\u2007\n")
                .notificationType(" E ").notificationAddress(" a@b.cz ")
                .constantSymbol(" 2 ").variableSymbol("\u00A03\u00A0").specificSymbol(" 4 ")
                .build();
        assertEquals("SPD*1.0*ACC:CZ5508000000001234567899*CC:CZK*MSG:A B*NT:E*NTA:a@b.cz*RF:1*RN:" + "A".repeat(35)
                        + "*X-KS:2*X-SS:4*X-VS:3",
                SpaydSerializer.serialize(payment, false, normalizeStrings));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "\u00A0"})
    void givenBlankFields_whenSerialize_thenSkipped(String blank) {
        Payment payment = payment()
                .currencyCode(blank).originatorsReference(blank).beneficiaryName(blank).paymentNote(blank)
                .notificationType(blank).notificationAddress(blank)
                .constantSymbol(blank).variableSymbol(blank).specificSymbol(blank)
                .build();
        assertEquals("SPD*1.0*ACC:CZ5508000000001234567899", SpaydSerializer.serialize(payment));
        assertEquals("SPD*1.0*ACC:CZ5508000000001234567899", SpaydSerializer.serialize(payment, false, false));
    }
}
