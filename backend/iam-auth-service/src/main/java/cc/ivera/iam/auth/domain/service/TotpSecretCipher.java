package cc.ivera.iam.auth.domain.service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;

/**
 * DEF-184: AES-256-GCM at-rest encryption for TOTP Base32 secrets.
 * Format: {@code enc:v1:<base64url(12-byte-iv || ciphertext || 16-byte-tag)>}.
 */
public final class TotpSecretCipher {

    public static final String PREFIX = "enc:v1:";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final byte[] keyBytes;
    private final SecureRandom secureRandom = new SecureRandom();

    public TotpSecretCipher(String rawSecretKey) {
        if (rawSecretKey == null || rawSecretKey.isBlank() || rawSecretKey.trim().length() < 16) {
            throw new IllegalArgumentException("TOTP encryption key must be at least 16 characters");
        }
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            this.keyBytes = sha256.digest(rawSecretKey.trim().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to derive AES-256 key for TOTP encryption", ex);
        }
    }

    public String encrypt(String plainBase32) {
        Objects.requireNonNull(plainBase32, "plainBase32 must not be null");
        if (plainBase32.startsWith(PREFIX)) {
            return plainBase32;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plainBase32.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);
            return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(combined);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to encrypt TOTP secret", ex);
        }
    }

    public String decrypt(String storedValue) {
        Objects.requireNonNull(storedValue, "storedValue must not be null");
        if (!storedValue.startsWith(PREFIX)) {
            return storedValue;
        }
        try {
            byte[] combined = Base64.getUrlDecoder().decode(storedValue.substring(PREFIX.length()));
            if (combined.length <= IV_LENGTH) {
                throw new SecurityException("Corrupted encrypted TOTP secret payload");
            }
            byte[] iv = Arrays.copyOfRange(combined, 0, IV_LENGTH);
            byte[] ciphertext = Arrays.copyOfRange(combined, IV_LENGTH, combined.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (SecurityException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new SecurityException("Failed to decrypt TOTP secret", ex);
        }
    }
}
