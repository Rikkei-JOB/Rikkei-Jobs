package com.rikkei.jobs.recruitment.config;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public final class GoogleOAuthCrypto {
    private final String activeId;
    private final Map<String, byte[]> keys = new HashMap<>();
    private final SecureRandom random = new SecureRandom();
    public GoogleOAuthCrypto(@Value("${app.recruitment.google-oauth.encryption-key:}") String key,
        @Value("${app.recruitment.google-oauth.key-id:primary}") String id,
        @Value("${app.recruitment.google-oauth.previous-keys:{}}") String previousKeys) {
        activeId = id;
        try {
            if (!id.matches("[A-Za-z0-9_-]{1,40}")) throw new IllegalArgumentException();
            Map<String,String> old = new ObjectMapper().readValue(previousKeys.isBlank()?"{}":previousKeys, new TypeReference<>() {});
            for (var entry : old.entrySet()) keys.put(entry.getKey(), decode(entry.getValue()));
            if (!key.isBlank()) keys.put(id, decode(key));
        } catch (Exception ex) { throw new IllegalArgumentException("Invalid Google OAuth encryption key configuration"); }
    }
    private static byte[] decode(String value) {
        byte[] bytes = Base64.getDecoder().decode(value);
        if (bytes.length != 32) throw new IllegalArgumentException();
        return bytes;
    }
    public boolean configured() { return keys.containsKey(activeId); }
    public String encrypt(String plaintext, String aad) {
        try {
            byte[] nonce = new byte[12]; random.nextBytes(nonce);
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(keys.get(activeId),"AES"),new GCMParameterSpec(128,nonce));
            cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] payload = new byte[nonce.length+encrypted.length];
            System.arraycopy(nonce,0,payload,0,nonce.length); System.arraycopy(encrypted,0,payload,nonce.length,encrypted.length);
            return "v1."+activeId+"."+Base64.getEncoder().encodeToString(payload);
        } catch (Exception ex) { throw unavailable(); }
    }
    public String decrypt(String envelope, String aad) {
        try {
            String[] parts=envelope.split("\\.",3); if(parts.length!=3 || !"v1".equals(parts[0]))throw new IllegalArgumentException();
            byte[] payload=Base64.getDecoder().decode(parts[2]); if(payload.length<29)throw new IllegalArgumentException();
            var cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(keys.get(parts[1]),"AES"),new GCMParameterSpec(128,Arrays.copyOfRange(payload,0,12)));
            cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(Arrays.copyOfRange(payload,12,payload.length)),StandardCharsets.UTF_8);
        } catch(Exception ex) { throw unavailable(); }
    }
    private static RecruitmentDependencyException unavailable() {
        return new RecruitmentDependencyException(503,"GOOGLE_CREDENTIALS_UNAVAILABLE","Không thể đọc hoặc lưu cấu hình Google. Vui lòng liên hệ quản trị viên.");
    }
}
