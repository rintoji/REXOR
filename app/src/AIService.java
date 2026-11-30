import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * One small class that asks an AI a question.
 * We use OpenRouter's free model; change the two constants below to use another API.
 *
 * <p>The key is read lazily, so creating the service (and therefore opening the
 * window) never fails just because api-key.txt is missing.
 */
public class AIService {
    private static final String BASE_URL = "https://openrouter.ai/api/v1";
    private static final String MODEL = "openrouter/free";

    public static final String KEY_FILE = "api-key.txt";
    public static final String KEY_PREFIX = "sk-or-v1-";

    private final HttpClient client = HttpClient.newHttpClient();
    private String apiKey;

    public AIService() {
    }

    public AIService(String apiKey) {
        this.apiKey = apiKey == null ? null : apiKey.trim();
    }

    public void setApiKey(String key) {
        this.apiKey = key == null ? null : key.trim();
    }

    /** True when a key is already in memory or in api-key.txt. */
    public boolean hasKey() {
        return (apiKey != null && !apiKey.isBlank()) || readStoredKey() != null;
    }

    /** True when api-key.txt has a non-empty key. Does not touch the network. */
    public static boolean hasApiKey() {
        return readStoredKey() != null;
    }

    /** Returns the key from api-key.txt, or null when the file is missing/empty. */
    public static String readStoredKey() {
        try {
            Path file = Path.of(KEY_FILE);
            if (!Files.exists(file)) return null;
            String key = Files.readString(file).trim();
            return key.isEmpty() ? null : key;
        } catch (IOException e) {
            return null;
        }
    }

    /** Saves the key so the user is asked only once. */
    public static void saveKey(String key) throws IOException {
        Files.writeString(Path.of(KEY_FILE), key.trim() + System.lineSeparator());
    }

    String generate(String systemPrompt, String userPrompt) {
        String key = requireKey();

        String body = "{\"model\":\"" + MODEL + "\",\"messages\":["
                + "{\"role\":\"system\",\"content\":\"" + escape(systemPrompt) + "\"},"
                + "{\"role\":\"user\",\"content\":\"" + escape(userPrompt) + "\"}]}";

        HttpRequest request = HttpRequest.newBuilder(URI.create(BASE_URL + "/chat/completions"))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + key)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException("Could not reach the AI API: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("AI request was interrupted", e);
        }

        int code = response.statusCode();
        if (code == 401 || code == 403) {
            throw new IllegalStateException("The API key was rejected (" + code + "). "
                    + "Put a valid key in " + KEY_FILE + " or run /key in the window.");
        }
        if (code == 429) {
            throw new IllegalStateException("Rate limit reached (429). The free tier is busy — "
                    + "wait a minute and try again.");
        }
        if (code != 200) {
            throw new IllegalStateException("AI API returned " + code + ": " + excerpt(response.body()));
        }

        String answer = extractContent(response.body());
        if (answer == null) {
            throw new IllegalStateException("No answer in AI response: " + excerpt(response.body()));
        }
        return unescape(answer).trim();
    }

    private String requireKey() {
        if (apiKey != null && !apiKey.isBlank()) return apiKey;
        apiKey = readStoredKey();
        if (apiKey == null) {
            throw new IllegalStateException("No API key found. Put it in " + KEY_FILE
                    + " or run /key in the window.");
        }
        return apiKey;
    }

    /** Finds the first "content": "..." value with a simple loop (no regex recursion). */
    private static String extractContent(String json) {
        String marker = "\"content\"";
        int key = json.indexOf(marker);
        while (key >= 0) {
            int colon = json.indexOf(':', key + marker.length());
            if (colon < 0) return null;
            int start = colon + 1;
            while (start < json.length() && Character.isWhitespace(json.charAt(start))) start++;
            if (start < json.length() && json.charAt(start) == '"') {
                StringBuilder value = new StringBuilder();
                boolean escaped = false;
                for (int i = start + 1; i < json.length(); i++) {
                    char c = json.charAt(i);
                    if (escaped) {
                        value.append('\\').append(c);
                        escaped = false;
                    } else if (c == '\\') {
                        escaped = true;
                    } else if (c == '"') {
                        return value.toString();
                    } else {
                        value.append(c);
                    }
                }
            }
            key = json.indexOf(marker, key + marker.length());
        }
        return null;
    }

    private static String excerpt(String text) {
        String shortText = text.replace('\n', ' ').trim();
        return shortText.length() <= 300 ? shortText : shortText.substring(0, 300) + "...";
    }

    private static String escape(String text) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }

    /**
     * Single-pass JSON string decoding. The old chained replace() calls decoded
     * in the wrong order and could not handle \\uXXXX escapes at all.
     */
    private static String unescape(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '\\') {
                out.append(c);
                continue;
            }
            if (++i >= text.length()) {
                out.append('\\');
                break;
            }
            char e = text.charAt(i);
            switch (e) {
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                case 't' -> out.append('\t');
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case '"' -> out.append('"');
                case '\\' -> out.append('\\');
                case '/' -> out.append('/');
                case 'u' -> {
                    if (i + 4 < text.length()) {
                        try {
                            out.append((char) Integer.parseInt(text.substring(i + 1, i + 5), 16));
                            i += 4;
                        } catch (NumberFormatException ex) {
                            out.append('\\').append(e);
                        }
                    } else {
                        out.append('\\').append(e);
                    }
                }
                default -> out.append('\\').append(e);
            }
        }
        return out.toString();
    }
}
