# SPAYD QR Java

Java library for generating QR for payments in SPAYD standard used in Czechia.
The result is either an "SPD String" or a QR code in PNG format.
The "SPD String" may be useful if you want to use a different QR code generator.

⭐ If you like this library, please give it a star, so I know someone uses it.

[GitHub repository](https://github.com/janhalasa/spayd-qr-java)

## Overview

Java implementation of the [Czech SPAYD](https://qr-platba.cz/pro-vyvojare/specifikace-formatu/) QR code standard for bank payments.
The following attributes are not supported:
* X-PER,
* X-ID,
* X-URL,
* custom attributes not listed in the standard.

By default, the result is just a bare QR code like this:

![Sample result](spayd-qr.png)

Since version 1.0.3, the border and the "QR platba" title described in the
[graphic manual](https://qr-platba.cz/graficky-manual/) can be added with the `includeBorderAndTitle` parameter:

```java
byte[] qrCodePng = SpaydQrCodeGenerator.generateQrCode(payment, 256, true);
```

![Sample result with the border and title](spayd-qr-border.png)

The title uses the Arial font. If it is not installed, Java uses its default font instead. On a server or in a Docker
image, make sure at least one font is installed, otherwise drawing the title may fail.

Other custom styling of the QR code is not supported.

The library supports the CRC32 checksum implemented according to the specification, but I couldn't find any other
tool supporting this feature, so I couldn't verify the result.

## Installation

[![Latest release](https://img.shields.io/github/v/release/janhalasa/spayd-qr-java)](https://github.com/janhalasa/spayd-qr-java/releases/latest)

If you just want the SPAYD string generator, you can exclude the `com.google.zxing` dependencies.

### Maven

Add the following dependencies to your `pom.xml`:

```xml
<dependencies>
    <dependency>
        <groupId>io.github.janhalasa</groupId>
        <artifactId>spayd-qr-java</artifactId>
        <version>...</version>
    </dependency>
</dependencies>
```

### Gradle

```groovy
dependencies {
    implementation "io.github.janhalasa:spayd-qr-java:1.0.2"
}
```

## Usage

### Simple one-time payment

```java

import io.github.janhalasa.spaydqr.model.BankAccount;
import io.github.janhalasa.spaydqr.model.Payment;
import io.github.janhalasa.spaydqr.service.SpaydQrCodeGenerator;
import io.github.janhalasa.spaydqr.service.SpaydSerializer;

import java.math.BigDecimal;
import java.time.LocalDate;

public class OneTimePayment {
    public static void main(String[] args) throws Exception {
        
        Payment payment = Payment.builder()
                .bankAccount(new BankAccount("CZ5508000000001234567899", "GIBACZPX"))
                .amount(new BigDecimal("123.45"))
                .currencyCode("CZK")
                .paymentDueDate(LocalDate.of(2029, 1, 31))
                .variableSymbol("22222")
                .paymentNote("ZPRAVA PRO PRIJEMCE")
                .build();
        String result = SpaydSerializer.serialize(payment);
        byte[] qrCodePng = SpaydQrCodeGenerator.generateQrCode(payment, 256);
    }
}
```

### Convert Czech bank account number to IBAN

To convert a Czech bank account number to IBAN, you can use the included `CzechIbanGenerator`:

```java
import io.github.janhalasa.spaydqr.service.CzechIbanGenerator;

public class Iban {
    public static void main(String[] args) {
        String iban = CzechIbanGenerator.composeCzechIban("0800", "1234567899", null); // bank code, account number, prefix
        // CZ5508000000001234567899
        String formatted = CzechIbanGenerator.formatIban(iban);
        // CZ55 0800 0000 0012 3456 7899
    }
}
```

## Tests

The library contains multiple tests. The results were compared with the output from the official [SPAYD HTTP API](https://qr-platba.cz/pro-vyvojare/restful-api/).

## License

MIT
