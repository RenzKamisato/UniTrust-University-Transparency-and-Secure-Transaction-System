import java.util.HashMap;
import java.util.Map;

// Simpleng JSON helper para sa isang object na walang nested na laman.
public class Json {
    private final String text;
    private int pos = 0;

    private Json(String text) {
        this.text = text;
    }

    public static String quote(String value) {
        if (value == null) return "\"\"";
        StringBuilder out = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
            else out.append(c);
        }
        return out.append('"').toString();
    }

    // Nagtatapon ng IllegalArgumentException kapag mali ang JSON.
    public static Map<String, String> parseObject(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Empty JSON body.");
        }
        return new Json(text).readObject();
    }

    private Map<String, String> readObject() {
        Map<String, String> result = new HashMap<>();
        expect('{');
        if (peek() == '}') {
            pos++;
            return result;
        }
        while (true) {
            String key = readString();
            expect(':');
            result.put(key, peek() == '"' ? readString() : readLiteral());
            if (peek() == '}') {
                pos++;
                return result;
            }
            expect(',');
        }
    }

    private char peek() {
        while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) pos++;
        if (pos >= text.length()) throw new IllegalArgumentException("Incomplete JSON");
        return text.charAt(pos);
    }

    private void expect(char wanted) {
        if (peek() != wanted) throw new IllegalArgumentException("Invalid JSON");
        pos++;
    }

    private String readString() {
        expect('"');
        StringBuilder out = new StringBuilder();
        while (pos < text.length()) {
            char c = text.charAt(pos++);
            if (c == '"') return out.toString();
            if (c != '\\') {
                out.append(c);
                continue;
            }
            if (pos >= text.length()) break;
            char next = text.charAt(pos++);
            if (next == 'n') out.append('\n');
            else if (next == 'r') out.append('\r');
            else if (next == 't') out.append('\t');
            else if (next == 'b') out.append('\b');
            else if (next == 'f') out.append('\f');
            else if (next == 'u' && pos + 4 <= text.length()) {
                out.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                pos += 4;
            } else if (next == '"' || next == '\\' || next == '/') out.append(next);
            else throw new IllegalArgumentException("Invalid JSON escape");
        }
        throw new IllegalArgumentException("Incomplete JSON string");
    }

    private String readLiteral() {
        int start = pos;
        while (pos < text.length() && ",}".indexOf(text.charAt(pos)) < 0) pos++;
        String literal = text.substring(start, pos).trim();
        if (!literal.matches("true|false|null|-?\\d+(\\.\\d+)?")) {
            throw new IllegalArgumentException("Invalid JSON value");
        }
        return literal;
    }
}
