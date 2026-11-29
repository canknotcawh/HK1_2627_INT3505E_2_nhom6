package com.soa.gr6.lms.service.imple;

import javax.crypto.Mac;
import javax.crypto.ShortBufferException;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.UUID;

final class SpreadSpectrumSequence {
    private static final String HMAC = "HmacSHA256";
    private final byte[] key;

    SpreadSpectrumSequence(byte[] key) {
        this.key = key.clone();
    }

    byte[] seed(String domain, String config, UUID book, String master, String session, int page, int row, int column) {
        Mac mac = hmac(key);
        mac.update(prefix(domain, config, book, master, session));
        return mac.doFinal(ByteBuffer.allocate(12).putInt(page).putInt(row).putInt(column).array());
    }

    private static byte[] prefix(String domain, String config, UUID book, String master, String session) {
        var prefix = new java.io.ByteArrayOutputStream();
        for (String field : new String[]{domain, BookPreviewSpreadSpectrum.VERSION, config, book.toString(), master, session}) {
            byte[] utf8 = field.getBytes(StandardCharsets.UTF_8);
            prefix.writeBytes(ByteBuffer.allocate(4).putInt(utf8.length).array());
            prefix.writeBytes(utf8);
        }
        return prefix.toByteArray();
    }

    static double[] gaussian(byte[] seed, int length) {
        var stream = new Stream(seed);
        var values = new double[length];
        fillGaussian(stream, values);
        return values;
    }

    private static void fillGaussian(Stream stream, double[] values) {
        for (int i = 0; i < values.length; i += 2) {
            double radius = StrictMath.sqrt(-2 * StrictMath.log(stream.uniform()));
            double angle = 2 * StrictMath.PI * stream.uniform();
            values[i] = radius * StrictMath.cos(angle);
            if (i + 1 < values.length) values[i + 1] = radius * StrictMath.sin(angle);
        }
    }

    final class NullGenerator {
        private final Mac mac = hmac(key);
        private final byte[] prefix;
        private final ByteBuffer coordinates = ByteBuffer.allocate(4 * Integer.BYTES);
        private final byte[] seed = new byte[32];
        private final Stream stream = new Stream(seed);

        NullGenerator(String config, BookPreviewSpreadSpectrum.Context context) {
            prefix = prefix("NULL_V5", config, context.book(), context.master(), context.canonical().toString());
            coordinates.putInt(0, context.page());
        }

        void fill(int sample, int row, int column, double[] values) {
            coordinates.putInt(4, sample).putInt(8, row).putInt(12, column);
            mac.update(prefix);
            mac.update(coordinates.array());
            finish(mac, seed);
            stream.reset(seed);
            fillGaussian(stream, values);
        }
    }

    static final class Stream {
        private final MessageDigest sha256 = sha256();
        private final byte[] innerKey = new byte[64];
        private final byte[] outerKey = new byte[64];
        private final byte[] innerHash = new byte[32];
        private final ByteBuffer counterBytes = ByteBuffer.allocate(Long.BYTES);
        private long counter;
        private final ByteBuffer buffer = ByteBuffer.allocate(32);

        Stream(byte[] seed) {
            reset(seed);
        }

        void reset(byte[] seed) {
            byte[] key = seed.length <= innerKey.length ? seed : sha256.digest(seed);
            Arrays.fill(innerKey, (byte) 0x36);
            Arrays.fill(outerKey, (byte) 0x5c);
            for (int i = 0; i < key.length; i++) {
                innerKey[i] ^= key[i];
                outerKey[i] ^= key[i];
            }
            counter = 0;
            buffer.position(buffer.limit());
        }

        long next() {
            if (!buffer.hasRemaining()) {
                counterBytes.putLong(0, counter++);
                // Reuse HMAC's digest buffers for each counter value.
                sha256.update(innerKey);
                sha256.update(counterBytes.array());
                digestInto(sha256, innerHash);
                sha256.update(outerKey);
                sha256.update(innerHash);
                digestInto(sha256, buffer.array());
                buffer.rewind();
            }
            return buffer.getLong();
        }

        double uniform() {
            return ((next() >>> 11) + 0.5) * 0x1.0p-53;
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("SHA-256 unavailable", error);
        }
    }

    private static void digestInto(MessageDigest digest, byte[] destination) {
        try {
            digest.digest(destination, 0, destination.length);
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Invalid SHA-256 output buffer", error);
        }
    }

    private static Mac hmac(byte[] key) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            init(mac, key);
            return mac;
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", error);
        }
    }

    private static void init(Mac mac, byte[] key) {
        try {
            mac.init(new SecretKeySpec(key, HMAC));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("HMAC-SHA256 key initialization failed", error);
        }
    }

    private static void finish(Mac mac, byte[] output) {
        try {
            mac.doFinal(output, 0);
        } catch (ShortBufferException error) {
            throw new IllegalStateException("Invalid HMAC-SHA256 output buffer", error);
        }
    }
}
