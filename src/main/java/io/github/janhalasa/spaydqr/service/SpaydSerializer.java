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

    private static final Pattern NON_ISO_8859_1 = Pattern.compile("[^\\x00-\\xFF]+");

    /** Strips accents from characters outside ISO-8859-1. Those without a base letter in it become '?'. */
    private static String toIso88591(String value) {
        String stripped = NON_ISO_8859_1.matcher(value)
                .replaceAll(match -> Matcher.quoteReplacement(StringUtils.stripAccents(match.group())));
        return new String(stripped.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.ISO_8859_1);
    }

    private static String normalize(String value, boolean apply) {
        return apply
                ? StringUtils.stripAccents(value.trim()).toUpperCase(Locale.ROOT)
                : value;
    }

    /** Keeps a value from ending its field early: '*' separates fields, '%' starts an escape sequence. */
    private static String escape(String value) {
        return value.replace("%", "%25").replace("*", "%2A");
    }

    public static String serialize(Payment payment) {
        return serialize(payment, false, true);
    }

    /** Checks the general IBAN format and its mod 97 check digits, for any country. */
    private static boolean isValidIban(String iban) {
        if (!iban.matches("[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}")) {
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
        if (StringUtils.isNotBlank(bankAccount.getBic())) {
            result += "+" + bankAccount.getBic();
        }
        return result;
    }

    /**
     * @param normalizeStrings true trims the payment note and beneficiary name, strips all their accents and
     *                         converts them to upper case; false strips only accents ISO-8859-1 cannot represent
     */
    public static String serialize(Payment payment, boolean includeChecksum, boolean normalizeStrings) {
        final Map<String, String> fields = new HashMap<>();
        fields.put("ACC", bankAccountValue(payment.getBankAccount()));

        if (payment.getAlternativeBankAccounts() != null && !payment.getAlternativeBankAccounts().isEmpty()) {
            fields.put("ALT-ACC",payment.getAlternativeBankAccounts().stream()
                    .map(SpaydSerializer::bankAccountValue)
                    .collect(Collectors.joining(",")));
        }

        if (payment.getAmount() != null) {
            if (payment.getAmount().signum() < 0 || payment.getAmount().compareTo(MAX_AMOUNT) > 0) {
                throw new IllegalArgumentException("Amount must be between 0 and " + MAX_AMOUNT + ", got: " + payment.getAmount());
            }
            fields.put("AM", payment.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        }
        if (payment.getCurrencyCode() != null) {
            fields.put("CC", payment.getCurrencyCode());
        }
        if (payment.getOriginatorsReference() != null) {
            fields.put("RF", payment.getOriginatorsReference());
        }
        if (payment.getBeneficiaryName() != null) {
            fields.put("RN", normalize(payment.getBeneficiaryName(), normalizeStrings));
        }
        if (payment.getPaymentDueDate() != null) {
            fields.put("DT", DateTimeFormatter.BASIC_ISO_DATE.format(payment.getPaymentDueDate()));
        }
        if (Boolean.TRUE.equals(payment.getInstantPayment())) {
            fields.put("PT", "IP");
        }
        if (payment.getPaymentNote() != null) {
            fields.put("MSG", normalize(payment.getPaymentNote(), normalizeStrings));
        }
        if (payment.getNotificationType() != null) {
            fields.put("NT", payment.getNotificationType());
        }
        if (payment.getNotificationAddress() != null) {
            fields.put("NTA", payment.getNotificationAddress());
        }
        if (payment.getConstantSymbol() != null) {
            fields.put("X-KS", payment.getConstantSymbol());
        }
        if (payment.getVariableSymbol() != null) {
            fields.put("X-VS", payment.getVariableSymbol());
        }
        if (payment.getSpecificSymbol() != null) {
            fields.put("X-SS", payment.getSpecificSymbol());
        }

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
