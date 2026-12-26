package io.github.janhalasa.spaydqr.service;

import io.github.janhalasa.spaydqr.model.BankAccount;
import io.github.janhalasa.spaydqr.model.Payment;
import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.CRC32;

public class SpaydSerializer {

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999.99");

    /** Two accounts of the maximum length, joined by a comma. */
    private static final int MAX_ALT_ACC_LENGTH = 93;

    /** Includes the non-breaking spaces, which String.trim() and String.strip() keep. */
    private static final String WHITESPACE = " \t\n\u000B\f\r\u00A0\u2007\u202F";

    private static final Pattern NON_ISO_8859_1 = Pattern.compile("[^\\x00-\\xFF]+");

    private static final Pattern BIC = Pattern.compile("[A-Z0-9]{4}[A-Z]{2}[A-Z0-9]{2}([A-Z0-9]{3})?");

    /** Strips accents from characters outside ISO-8859-1. Those without a base letter in it become '?'. */
    private static String toIso88591(String value) {
        String stripped = NON_ISO_8859_1.matcher(value)
                .replaceAll(match -> Matcher.quoteReplacement(StringUtils.stripAccents(match.group())));
        return new String(stripped.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.ISO_8859_1);
    }

    private static String normalize(String value, boolean apply) {
        return apply
                ? StringUtils.upperCase(StringUtils.stripAccents(value), Locale.ROOT)
                : value;
    }

    /** Keeps a value from ending its field early: '*' separates fields, '%' starts an escape sequence. */
    private static String escape(String value) {
        return value.replace("%", "%25").replace("*", "%2A");
    }

    public static String serialize(Payment payment) {
        return serialize(payment, false, true);
    }

    /** Checks the general IBAN format and its mod 97 check digits for any country, and the exact format for Czechia. */
    private static boolean isValidIban(String iban) {
        if (!iban.matches("[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}")) {
            return false;
        }
        if (iban.startsWith("CZ") && !iban.matches("CZ[0-9]{22}")) {
            return false;
        }
        String digits = (iban.substring(4) + iban.substring(0, 4)).chars()
                .mapToObj(c -> String.valueOf(Character.getNumericValue(c)))
                .collect(Collectors.joining());
        return new BigInteger(digits).mod(BigInteger.valueOf(97)).intValue() == 1;
    }

    private static String bankAccountValue(BankAccount bankAccount) {
        if (bankAccount == null || StringUtils.isBlank(bankAccount.getIban())) {
            throw new IllegalArgumentException("Bank account (IBAN) is required");
        }
        String result = CzechIbanGenerator.unformatIban(bankAccount.getIban()).toUpperCase(Locale.ROOT);
        if (!isValidIban(result)) {
            throw new IllegalArgumentException("IBAN is not valid");
        }
        String bic = StringUtils.upperCase(StringUtils.strip(bankAccount.getBic(), WHITESPACE), Locale.ROOT);
        if (StringUtils.isNotBlank(bic)) {
            if (!BIC.matcher(bic).matches()) {
                throw new IllegalArgumentException("BIC is not valid");
            }
            result += "+" + bic;
        }
        return result;
    }

    /** Trims the value and skips a blank one. The message leaves out the rejected value, because it may be personal data. */
    private static void putText(Map<String, String> fields, String key, String value, String format) {
        String trimmed = StringUtils.strip(value, WHITESPACE);
        if (StringUtils.isBlank(trimmed)) {
            return;
        }
        if (!toIso88591(trimmed).matches(format)) {
            throw new IllegalArgumentException("Invalid value of " + key + ", expected format: " + format);
        }
        fields.put(key, trimmed);
    }

    /**
     * @param normalizeStrings true strips all accents from the payment note and beneficiary name and
     *                         converts them to upper case; false strips only accents ISO-8859-1 cannot represent
     */
    public static String serialize(Payment payment, boolean includeChecksum, boolean normalizeStrings) {
        final Map<String, String> fields = new HashMap<>();
        fields.put("ACC", bankAccountValue(payment.getBankAccount()));

        if (payment.getAlternativeBankAccounts() != null && !payment.getAlternativeBankAccounts().isEmpty()) {
            String alternatives = payment.getAlternativeBankAccounts().stream()
                    .map(SpaydSerializer::bankAccountValue)
                    .collect(Collectors.joining(","));
            if (alternatives.length() > MAX_ALT_ACC_LENGTH) {
                throw new IllegalArgumentException("Alternative bank accounts are too long, maximum is "
                        + MAX_ALT_ACC_LENGTH + " characters, got: " + alternatives.length());
            }
            fields.put("ALT-ACC", alternatives);
        }

        if (payment.getAmount() != null) {
            if (payment.getAmount().signum() < 0 || payment.getAmount().compareTo(MAX_AMOUNT) > 0) {
                throw new IllegalArgumentException("Amount must be between 0 and " + MAX_AMOUNT + ", got: " + payment.getAmount());
            }
            fields.put("AM", payment.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        }
        putText(fields, "CC", StringUtils.upperCase(payment.getCurrencyCode(), Locale.ROOT), "[A-Z]{3}");
        putText(fields, "RF", payment.getOriginatorsReference(), "[0-9]{1,16}");
        putText(fields, "RN", normalize(payment.getBeneficiaryName(), normalizeStrings), "(?s).{1,35}");
        if (payment.getPaymentDueDate() != null) {
            fields.put("DT", DateTimeFormatter.BASIC_ISO_DATE.format(payment.getPaymentDueDate()));
        }
        if (Boolean.TRUE.equals(payment.getInstantPayment())) {
            fields.put("PT", "IP");
        }
        putText(fields, "MSG", normalize(payment.getPaymentNote(), normalizeStrings), "(?s).{1,60}");
        putText(fields, "NT", payment.getNotificationType(), "[PE]");
        putText(fields, "NTA", payment.getNotificationAddress(), ".{1,320}");
        putText(fields, "X-KS", payment.getConstantSymbol(), "[0-9]{1,10}");
        putText(fields, "X-VS", payment.getVariableSymbol(), "[0-9]{1,10}");
        putText(fields, "X-SS", payment.getSpecificSymbol(), "[0-9]{1,10}");

        String fieldsAsString = fields.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> e.getKey() + ":" + escape(toIso88591(e.getValue())))
                .collect(Collectors.joining("*"));

        String result = "SPD*1.0*" + fieldsAsString;
        if (includeChecksum) {
            CRC32 crc32 = new CRC32();
            crc32.update(result.getBytes(StandardCharsets.ISO_8859_1));
            result += String.format(Locale.ROOT, "*CRC32:%08X", crc32.getValue());
        }
        return result;
    }
}
