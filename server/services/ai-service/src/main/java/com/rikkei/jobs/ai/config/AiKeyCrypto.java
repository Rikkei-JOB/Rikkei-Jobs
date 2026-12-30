package com.rikkei.jobs.ai.config;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Mã hoá API key bằng AES-256-GCM. Dạng provider là dữ liệu xác thực kèm theo: key không giải mã được cho provider khác.
 * shortcut: chỉ một khoá mã hoá, đổi khoá thì phải nhập lại API key; cần xoay khoá thì thêm id khoá như GoogleOAuthCrypto.
 */
@Component
public class AiKeyCrypto {

    private static final int NONCE_BYTES = 12;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public AiKeyCrypto(@Value("${app.ai.key-encryption-key:}") String encodedKey) {
        this.key = encodedKey.isBlank() ? null : new SecretKeySpec(decodeKey(encodedKey.trim()), "AES");
    }

    private static byte[] decodeKey(String encoded) {
        try {
            byte[] bytes = Base64.getDecoder().decode(encoded);
            if (bytes.length == 32) {
                return bytes;
            }
        } catch (IllegalArgumentException e) {
            // Không giữ lỗi gốc: rơi xuống thông báo chung bên dưới.
        }
        throw new IllegalStateException("AI_KEY_ENCRYPTION_KEY phải là 32 byte dạng base64 (openssl rand -base64 32)");
    }

    public boolean ready() {
        return key != null;
    }

    public String encrypt(AiProvider provider, String apiKey) {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, provider, nonce)
                    .doFinal(apiKey.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(
                    ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Không mã hoá được API key", e);
        }
    }

    /** Ném GeneralSecurityException khi khoá mã hoá đã đổi hoặc dữ liệu bị sửa. */
    public String decrypt(AiProvider provider, String stored) throws GeneralSecurityException {
        byte[] payload = Base64.getDecoder().decode(stored);
        byte[] nonce = Arrays.copyOf(payload, NONCE_BYTES);
        return new String(cipher(Cipher.DECRYPT_MODE, provider, nonce)
                .doFinal(payload, NONCE_BYTES, payload.length - NONCE_BYTES), StandardCharsets.UTF_8);
    }

    private Cipher cipher(int mode, AiProvider provider, byte[] nonce) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(128, nonce));
        cipher.updateAAD(provider.name().getBytes(StandardCharsets.UTF_8));
        return cipher;
    }
}
