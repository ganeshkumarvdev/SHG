import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.springframework.security.crypto.bcrypt.BCrypt;

/** Offline helper: password from stdin, hash only to captured stdout. Java 17. */
public final class RecoveryPasswordHasher {
    public static void main(String[] args) throws Exception {
        byte[] bytes = System.in.readNBytes(73);
        if (bytes.length == 0 || bytes.length > 72) {
            throw new IllegalArgumentException("Invalid password length");
        }
        String password = new String(bytes, StandardCharsets.UTF_8);
        Arrays.fill(bytes, (byte) 0);
        String hash = BCrypt.hashpw(password, BCrypt.gensalt(12));
        if (!BCrypt.checkpw(password, hash)) {
            throw new IllegalStateException("Hash verification failed");
        }
        System.out.print("{bcrypt}" + hash);
    }
}
