package io.github.janhalasa.spaydqr.service;

import io.github.janhalasa.spaydqr.model.BankAccount;
import io.github.janhalasa.spaydqr.model.Payment;
import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.zip.CRC32;

public class SpaydSerializer {

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999.99");

    private static String toISO88591(String value, boolean apply) {
        if (value == null) {
            return null;
        }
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

    private static String bankAccountValue(BankAccount bankAccount) {
        if (bankAccount == null || StringUtils.isBlank(bankAccount.getIban())) {
            throw new IllegalArgumentException("Bank account (IBAN) is required");
        }
        String result = CzechIbanGenerator.unformatIban(bankAccount.getIban());
        if (StringUtils.isNotBlank(bankAccount.getBic())) {
            result += "+" + bankAccount.getBic();
        }
        return result;
    }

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
            fields.put("RN", toISO88591(payment.getBeneficiaryName(), normalizeStrings));
        }
        if (payment.getPaymentDueDate() != null) {
            fields.put("DT", DateTimeFormatter.BASIC_ISO_DATE.format(payment.getPaymentDueDate()));
        }
        if (Boolean.TRUE.equals(payment.getInstantPayment())) {
            fields.put("PT", "IP");
        }
        if (payment.getPaymentNote() != null) {
            fields.put("MSG", toISO88591(payment.getPaymentNote(), normalizeStrings));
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
                .map(e -> e.getKey() + ":" + escape(e.getValue()))
                .collect(Collectors.joining("*"));

        String result = "SPD*1.0*" + fieldsAsString;
        if (includeChecksum) {
            CRC32 crc32 = new CRC32();
            crc32.update(result.getBytes(StandardCharsets.UTF_8));
            result += String.format(Locale.ROOT, "*CRC32:%08X", crc32.getValue());
        }
        return result;
    }
}
