package com.soa.gr6.lms.service.imple;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.UUID;

final class SpreadSpectrumSequence {
    private static final String HMAC = "HmacSHA256";
    private final byte[] key;

    SpreadSpectrumSequence(byte[] key) {
        this.key = key.clone();
    }

    byte[] seed(String domain, String config, UUID book, String master, String session, int page, int row, int column) {
        Mac mac = hmac(key);
        for (String field : new String[]{domain, BookPreviewSpreadSpectrum.VERSION, config, book.toString(), master, session}) {
            byte[] utf8 = field.getBytes(StandardCharsets.UTF_8);
            mac.update(ByteBuffer.allocate(4).putInt(utf8.length).array());
            mac.update(utf8);
        }
        return mac.doFinal(ByteBuffer.allocate(12).putInt(page).putInt(row).putInt(column).array());
    }

    static double[] gaussian(byte[] seed, int length) {
        var stream = new Stream(seed);
        var values = new double[length];
        for (int i = 0; i < length; i += 2) {
            double radius = StrictMath.sqrt(-2 * StrictMath.log(stream.uniform()));
            double angle = 2 * StrictMath.PI * stream.uniform();
            values[i] = radius * StrictMath.cos(angle);
            if (i + 1 < length) values[i + 1] = radius * StrictMath.sin(angle);
        }
        return values;
    }

    static final class Stream {
        private final Mac mac;
        private final ByteBuffer counterBytes = ByteBuffer.allocate(Long.BYTES);
        private long counter;
        private ByteBuffer buffer = ByteBuffer.allocate(0);

        Stream(byte[] seed) {
            this.mac = hmac(seed);
        }

        long next() {
            if (!buffer.hasRemaining()) {
                counterBytes.putLong(0, counter++);
                buffer = ByteBuffer.wrap(mac.doFinal(counterBytes.array()));
            }
            return buffer.getLong();
        }

        double uniform() {
            return ((next() >>> 11) + 0.5) * 0x1.0p-53;
        }
    }

    private static Mac hmac(byte[] key) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(key, HMAC));
            return mac;
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", error);
        }
    }
}
