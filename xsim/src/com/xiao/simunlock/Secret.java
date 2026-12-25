package com.xiao.simunlock;

import android.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * PIN 等敏感值的加密存储工具（AES-128-ECB + 内置混淆密钥）。
 * 目的：配置文件 / 缓存文件里不再出现明文 PIN，界面也不回显明文；
 * 纯软件实现，不依赖 Keystore，开机首次解锁前（DE 存储阶段）也能正常加解密。
 * 密文格式：e1:&lt;base64&gt;；读取时若没有 e1: 前缀则按旧版明文兼容处理。
 */
public final class Secret {
    private static final String PREFIX = "e1:";
    private static final byte[] RAW = {
            0x61, (byte) 0xbd, (byte) 0x84, 0x78, 0x0c, 0x19, (byte) 0xdf, 0x5e,
            (byte) 0xe9, 0x6d, 0x76, (byte) 0x94, (byte) 0xdc, (byte) 0xff, (byte) 0xa8, (byte) 0xb7
    };
    private static final byte[] MASK = {
            0x5a, (byte) 0xc3, (byte) 0x91, 0x6e, 0x24, (byte) 0xb7, 0x0d, (byte) 0xf8,
            0x42, (byte) 0x9a, 0x63, 0x1c, (byte) 0xd5, 0x30, (byte) 0xe7, (byte) 0x8b
    };
    private static final byte[] KEY = new byte[16];

    static {
        for (int i = 0; i < 16; i++) KEY[i] = (byte) (RAW[i] ^ MASK[i]);
    }

    private Secret() {}

    public static boolean isEncrypted(String s) {
        return s != null && s.startsWith(PREFIX);
    }

    public static String enc(String plain) {
        if (plain == null || plain.isEmpty()) return "";
        try {
            Cipher c = Cipher.getInstance("AES/ECB/PKCS5Padding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(KEY, "AES"));
            return PREFIX + Base64.encodeToString(c.doFinal(plain.getBytes("UTF-8")), Base64.NO_WRAP);
        } catch (Throwable t) {
            return plain;
        }
    }

    public static String dec(String stored) {
        if (stored == null || stored.isEmpty()) return "";
        if (!isEncrypted(stored)) return stored; // 兼容旧版明文
        try {
            Cipher c = Cipher.getInstance("AES/ECB/PKCS5Padding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(KEY, "AES"));
            byte[] out = c.doFinal(Base64.decode(stored.substring(PREFIX.length()), Base64.NO_WRAP));
            return new String(out, "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }
}
