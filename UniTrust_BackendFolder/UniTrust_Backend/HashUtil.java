import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public class HashUtil {
    private static final String PBKDF2_PREFIX = "pbkdf2";
    private static final int PBKDF2_ITERATIONS = 65536;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public static String applySha256(String input) {
        try {
            String safeInput = (input == null) ? "" : input;
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(safeInput.getBytes(StandardCharsets.UTF_8));
            return toHex(hash);
        } catch (Exception e) {
            throw new RuntimeException("Error computing SHA-256", e);
        }
    }

    public static boolean matchesSha256(String plainInput, String storedHexHash) {
        if (plainInput == null || storedHexHash == null) return false;
        String normalizedStored = storedHexHash.trim().toLowerCase(Locale.ROOT);
        if (!normalizedStored.matches("[0-9a-f]{64}")) {
            return false;
        }
        String computed = applySha256(plainInput);
        return MessageDigest.isEqual(
            computed.getBytes(StandardCharsets.US_ASCII),
            normalizedStored.getBytes(StandardCharsets.US_ASCII)
        );
    }

    public static String hashPassword(String plainPassword) {
        if (plainPassword == null || plainPassword.isEmpty()) {
            throw new IllegalArgumentException("Password is required.");
        }
        byte[] salt = new byte[SALT_BYTES];
        SECURE_RANDOM.nextBytes(salt);
        byte[] derived = pbkdf2(plainPassword.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS);
        return PBKDF2_PREFIX + "$" + PBKDF2_ITERATIONS + "$" + toHex(salt) + "$" + toHex(derived);
    }

    public static boolean verifyPassword(String plainPassword, String storedHash) {
        if (plainPassword == null || storedHash == null || storedHash.isBlank()) {
            return false;
        }
        String trimmed = storedHash.trim();
        if (trimmed.startsWith(PBKDF2_PREFIX + "$")) {
            String[] parts = trimmed.split("\\$");
            if (parts.length != 4) return false;
            try {
                int iterations = Integer.parseInt(parts[1]);
                byte[] salt = fromHex(parts[2]);
                byte[] expected = fromHex(parts[3]);
                if (iterations < 1000 || salt.length == 0 || expected.length == 0) return false;
                byte[] actual = pbkdf2(plainPassword.toCharArray(), salt, iterations, expected.length * 8);
                return MessageDigest.isEqual(actual, expected);
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
        // Fallback para sa legacy 64-hex SHA-256 hashes (tinatanggihan ang plaintext)
        return matchesSha256(plainPassword, trimmed);
    }

    private static byte[] pbkdf2(char[] password, byte[] salt, int iterations, int keyBits) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, keyBits);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return skf.generateSecret(spec).getEncoded();
        } catch (Exception e) {
            throw new RuntimeException("Error computing PBKDF2 password hash", e);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            String h = Integer.toHexString(0xff & b);
            if (h.length() == 1) hex.append('0');
            hex.append(h);
        }
        return hex.toString();
    }

    private static byte[] fromHex(String hex) {
        if (hex == null || hex.length() % 2 != 0 || !hex.matches("[0-9a-fA-F]+")) {
            throw new IllegalArgumentException("Invalid hex string");
        }
        int len = hex.length();
        byte[] out = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            out[i / 2] = (byte) Integer.parseInt(hex.substring(i, i + 2), 16);
        }
        return out;
    }
}
