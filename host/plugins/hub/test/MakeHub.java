import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.util.Base64;

/**
 * The little Hub of the developer tools, in the form of RuneLite's (HubList reads both), signed with a key made for this build:
 *   java MakeHub.java <keystore> <password> <out dir> <list file> <name>|<title>|<version>|<description>|<jar>...
 * writes the list, each jar as <name>_<its checksum>.jar, and signer.crt.
 */
class MakeHub {
    public static void main(String[] a) throws Exception {
        KeyStore keys = KeyStore.getInstance("PKCS12");
        keys.load(new FileInputStream(a[0]), a[1].toCharArray());
        Path out = Path.of(a[2]);
        Files.createDirectories(out);
        StringBuilder jars = new StringBuilder(), display = new StringBuilder();
        for (int i = 4; i < a.length; i++) {
            String[] p = a[i].split("\\|");
            byte[] jar = Files.readAllBytes(Path.of(p[4]));
            String hash = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(jar));
            Files.write(out.resolve(p[0] + "_" + hash + ".jar"), jar);
            String comma = i > 4 ? "," : "";
            jars.append(comma).append(String.format("{\"internalName\":\"%s\",\"displayName\":\"%s\",\"jarHash\":\"%s\",\"jarSize\":%d}", p[0], p[1], hash, jar.length));
            display.append(comma).append(String.format("{\"internalName\":\"%s\",\"displayName\":\"%s\",\"version\":\"%s\",\"author\":\"RuneLight\",\"description\":\"%s\",\"createdAt\":0,\"lastUpdatedAt\":0}",
                p[0], p[1], p[2], p[3]));
        }
        byte[] list = ("{\"jars\":[" + jars + "],\"display\":[" + display + "]}").getBytes(StandardCharsets.UTF_8);
        Signature s = Signature.getInstance("SHA256withRSA");
        s.initSign((PrivateKey) keys.getKey("t", a[1].toCharArray()));
        s.update(list);
        byte[] sign = s.sign();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(b);
        d.writeInt(sign.length);
        d.write(sign);
        d.write(list);
        Files.write(out.resolve(a[3]), b.toByteArray());
        Files.write(out.resolve("signer.crt"), keys.getCertificate("t").getEncoded());
    }
}
