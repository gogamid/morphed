package app.gogamid.morphed.extension.futo;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class WritingConfig {
    static final String DEFAULT_URL = "https://api.openai.com/v1/chat/completions";
    static final String DEFAULT_MODEL = "gpt-4.1-mini";
    static final String DEFAULT_PROMPT = "Fix grammar, spelling and punctuation. Improve clarity where needed. " +
            "Preserve the language, meaning, tone, formatting and line breaks.";
    private static final String ALIAS = "morphed_futo_grammar_v1";
    private static final int IV_BYTES = 12;

    final String endpoint;
    final String model;
    final String key;
    final String prompt;
    final String protocol;
    final String headerName, headerValue;

    WritingConfig(String endpoint, String model, String key, String prompt) {
        this(endpoint, model, key, prompt, "chat");
    }

    WritingConfig(String endpoint, String model, String key, String prompt, String protocol) {
        this(endpoint, model, key, prompt, protocol, "", "");
    }

    WritingConfig(String endpoint, String model, String key, String prompt, String protocol,
                  String headerName, String headerValue) {
        this.endpoint = endpoint;
        this.model = model;
        this.key = key;
        this.prompt = prompt;
        this.protocol = protocol;
        this.headerName = headerName;
        this.headerValue = headerValue;
    }

    URI url() {
        try {
            URI uri = URI.create(endpoint);
            String host = uri.getHost();
            if (endpoint.length() > 2048 || host == null || uri.getRawUserInfo() != null ||
                    uri.getRawQuery() != null || uri.getRawFragment() != null ||
                    uri.getPort() == 0 || uri.getPort() > 65535) return null;
            if ("https".equalsIgnoreCase(uri.getScheme())) return uri;
            if ("http".equalsIgnoreCase(uri.getScheme()) && key.isEmpty() && privateIpv4(host)) return uri;
        } catch (IllegalArgumentException ignored) {}
        return null;
    }

    private static boolean privateIpv4(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return false;
        int[] octets = new int[4];
        for (int i = 0; i < octets.length; i++) {
            if (!parts[i].matches("0|[1-9][0-9]{0,2}")) return false;
            octets[i] = Integer.parseInt(parts[i]);
            if (octets[i] > 255) return false;
        }
        return octets[0] == 127 || octets[0] == 10 ||
                octets[0] == 192 && octets[1] == 168 ||
                octets[0] == 172 && octets[1] >= 16 && octets[1] <= 31;
    }

    String destination() {
        URI uri = url();
        if (uri == null) throw new IllegalArgumentException();
        return uri.getScheme().toLowerCase(Locale.ROOT) + "://" + uri.getRawAuthority();
    }

    boolean valid() {
        return url() != null && !model.isEmpty() && model.length() <= 256 &&
                !prompt.isEmpty() && prompt.length() <= 4_000 && key.length() <= 2_048 &&
                key.matches("[!-~]*") && validHeader() && ("chat".equals(protocol) || "responses".equals(protocol)
                || ("anthropic".equals(protocol) || "gemini".equals(protocol)) && !key.isEmpty());
    }

    private boolean validHeader() {
        if (headerName.isEmpty()) return headerValue.isEmpty();
        String name = headerName.toLowerCase(Locale.ROOT);
        return "https".equalsIgnoreCase(url().getScheme())
                && name.matches("x-[a-z0-9-]{1,62}")
                && !name.startsWith("x-forwarded-") && !name.equals("x-api-key")
                && !name.equals("x-goog-api-key") && !name.equals("x-http-method-override")
                && !headerValue.isEmpty() && headerValue.length() <= 2048 && headerValue.matches("[ -~]+");
    }

    private static AtomicFile file(Context context, String name) {
        return new AtomicFile(new File(context.getNoBackupFilesDir(), name));
    }

    private static SecretKey encryptionKey(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey key = (SecretKey) store.getKey(ALIAS, null);
        if (key != null) return key;
        if (!create) throw new IllegalStateException();
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    static synchronized WritingConfig read(Context context) throws Exception {
        JSONObject data = readEncrypted(context, "morphed-grammar");
        if (data == null) return null;
        WritingConfig config = new WritingConfig(data.getString("endpoint"), data.getString("model"),
                data.getString("key"), data.getString("prompt"));
        if (!config.valid()) throw new IllegalStateException();
        return config;
    }

    static synchronized JSONObject readEncrypted(Context context, String name) throws Exception {
        byte[] bytes;
        try {
            bytes = file(context, name).readFully();
        } catch (FileNotFoundException missing) {
            return null;
        }
        if (bytes.length <= IV_BYTES || bytes.length > 8_388_608) throw new IllegalStateException();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, encryptionKey(false), new GCMParameterSpec(128, bytes, 0, IV_BYTES));
        return new JSONObject(new String(
                cipher.doFinal(bytes, IV_BYTES, bytes.length - IV_BYTES), StandardCharsets.UTF_8));
    }

    static synchronized void saveEncrypted(Context context, String name, JSONObject json) throws Exception {
        byte[] data = json.toString().getBytes(StandardCharsets.UTF_8);
        if (data.length + 28 > 8_388_608) throw new IllegalArgumentException("Library is too large");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey(true));
        if (cipher.getIV().length != IV_BYTES) throw new IllegalStateException();
        byte[] encrypted = cipher.doFinal(data);
        AtomicFile file = file(context, name);
        FileOutputStream stream = file.startWrite();
        try {
            stream.write(cipher.getIV());
            stream.write(encrypted);
            file.finishWrite(stream);
        } catch (Exception e) {
            file.failWrite(stream);
            throw e;
        }
    }
}
