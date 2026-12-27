import jdk.security.jarsigner.JarSigner;
import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.jar.*;
import java.util.zip.*;

/** JDK 17 build step. Sign the Android bundle and check the signed payload before moving it. */
public final class BundleRelease {
    // Pinned to the previously distributed 1.4.0 upload certificate.
    private static final String PIN = "4133f387f427e3f11b7a46495c1695cee21ecb9461452df2ae361df176a00d30";
    private static final URI TSA = URI.create("http://timestamp.digicert.com");

    private static void require(boolean condition, String reason) {
        if (!condition) throw new SecurityException(reason);
    }

    private static void checkCertificate(X509Certificate cert) throws Exception {
        String actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
        require(PIN.equals(actual), "The upload certificate differs from Orbital Catch 1.4.0");
        cert.checkValidity();
    }

    // The APK's Gradle signing configuration resolves relative paths from android/.
    private static JarSigner signer() throws Exception {
        Properties p = new Properties();
        try (var in = Files.newInputStream(Path.of("keystore.properties"))) { p.load(in); }
        char[] storePass = p.getProperty("storePassword").toCharArray();
        char[] keyPass = p.getProperty("keyPassword").toCharArray();
        var protection = new KeyStore.PasswordProtection(keyPass);
        try {
            KeyStore store = KeyStore.getInstance(new File(p.getProperty("storeFile")), storePass);
            String alias = p.getProperty("keyAlias");
            checkCertificate((X509Certificate)store.getCertificate(alias));
            var entry = (KeyStore.PrivateKeyEntry)store.getEntry(alias, protection);
            return new JarSigner.Builder(entry).signerName("ORBITALC")
                .digestAlgorithm("SHA-256").signatureAlgorithm("SHA384withRSA")
                .tsa(TSA).setProperty("tsaDigestAlg", "SHA-256").build();
        } finally {
            Arrays.fill(storePass, '\0');
            Arrays.fill(keyPass, '\0');
            protection.destroy();
        }
    }

    // Recreate regular ZIP entries so no unsigned POSIX modes are carried into the JAR.
    // Only accept an unsigned AGP intermediary. Never strip signatures from input.
    private static void normalize(Path input, Path normalized) throws Exception {
        try (var src = new ZipFile(input.toFile());
             var dest = new ZipOutputStream(Files.newOutputStream(normalized))) {
            require(src.getEntry("BundleConfig.pb") != null &&
                    src.getEntry("base/manifest/AndroidManifest.xml") != null, "Not an Android bundle");
            for (var it = src.entries(); it.hasMoreElements();) {
                var old = it.nextElement();
                String name = old.getName();
                require(!name.toUpperCase(Locale.ROOT).startsWith("META-INF/"), "Expected unsigned AGP bundle");
                var entry = new ZipEntry(name);
                entry.setMethod(ZipEntry.DEFLATED);
                entry.setTime(old.getTime());
                entry.setSize(old.getSize());
                entry.setCrc(old.getCrc());
                dest.putNextEntry(entry);
                try (var data = src.getInputStream(old)) { data.transferTo(dest); }
                dest.closeEntry();
            }
        }
    }

    // Check the staged output against the unsigned input. This is part of signing,
    // independent of the stock JDK issuer and trust-chain check.
    private static void checkSignedOutput(Path file, Path original) throws Exception {
        CodeSigner signer = null;
        Set<String> names = new HashSet<>();
        int count = 0;
        try (var jar = new JarFile(file.toFile(), true);
             var src = new ZipFile(original.toFile())) {
            var it = jar.entries();
            require(it.hasMoreElements() && it.nextElement().getName().equals(JarFile.MANIFEST_NAME),
                    "Manifest must come first for streaming readers");
            require(jar.getEntry("BundleConfig.pb") != null &&
                    jar.getEntry("base/manifest/AndroidManifest.xml") != null, "Not an Android bundle");
            for (var entries = jar.entries(); entries.hasMoreElements();) {
                var entry = entries.nextElement();
                String name = entry.getName();
                require(names.add(name), "Duplicate ZIP entry");
                if (name.equals(JarFile.MANIFEST_NAME) || name.equals("META-INF/ORBITALC.SF")
                    || name.equals("META-INF/ORBITALC.RSA")) continue;
                try (var in = jar.getInputStream(entry)) {
                    var source = src.getEntry(name);
                    require(source != null, "Unexpected entry: " + name);
                    try (var before = src.getInputStream(source)) {
                        require(Arrays.equals(in.readAllBytes(), before.readAllBytes()), "Payload changed: " + name);
                    }
                }
                CodeSigner[] signers = entry.getCodeSigners();
                require(signers != null && signers.length == 1, "Unsigned or multiply signed: " + name);
                if (signer == null) signer = signers[0];
                require(signer.equals(signers[0]), "Inconsistent signer or timestamp");
                count++;
            }
            require(src.size() == count, "Payload count differs");
        }
        require(signer != null && signer.getTimestamp() != null, "An RFC 3161 timestamp is required");
        var cert = (X509Certificate) signer.getSignerCertPath().getCertificates().get(0);
        checkCertificate(cert);
        var time = signer.getTimestamp().getTimestamp();
        cert.checkValidity(time);
        System.out.println("Signed Android payload entries: " + count);
        System.out.println("RFC 3161 timestamp: " + time.toInstant());
        System.out.println("Android upload certificate SHA-256: " + PIN);
    }

    private static void sign(Path input, Path destination) throws Exception {
        Path dir = Files.createDirectories(destination.toAbsolutePath().getParent());
        require(!input.toRealPath().equals(destination.toAbsolutePath().normalize()), "Separate output required");
        Path unsigned = Files.createTempFile(dir, "unsigned-", ".zip");
        Path staged = Files.createTempFile(dir, "signed-", ".aab");
        try {
            normalize(input, unsigned);
            try (var in = new ZipFile(unsigned.toFile()); var out = Files.newOutputStream(staged)) {
                signer().sign(in, out);
            }
            checkSignedOutput(staged, input);
            Files.move(staged, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(unsigned);
            Files.deleteIfExists(staged);
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3 || !args[0].equals("sign"))
            throw new IllegalArgumentException("Use sign <unsigned.aab> <output.aab>");
        sign(Path.of(args[1]), Path.of(args[2]));
    }
}
