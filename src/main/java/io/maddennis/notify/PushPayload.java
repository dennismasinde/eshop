package io.maddennis.notify;

import java.net.URI;
import java.util.List;

/** Small, dependency-free helpers for web push: the message JSON and a check on where we are willing to send. */
final class PushPayload {
    private PushPayload() {}

    /** Hosts (and their sub-domains) that run the browser push services: Chrome, Firefox, Safari and Edge. */
    private static final List<String> PUSH_HOSTS = List.of(
            "googleapis.com", "mozilla.com", "push.apple.com", "windows.com", "microsoft.com");

    /**
     * The browser decides where a subscription points. Only https addresses on the known push services are
     * accepted, so nobody can make the server call an arbitrary address.
     */
    static boolean endpointAllowed(String endpoint) {
        if (endpoint == null || endpoint.isBlank() || endpoint.length() > 1000) return false;
        try {
            URI u = URI.create(endpoint.trim());
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getUserInfo() != null) return false;
            if (u.getPort() != -1 && u.getPort() != 443) return false;
            String host = u.getHost();
            if (host == null) return false;
            host = host.toLowerCase();
            for (String allowed : PUSH_HOSTS) {
                if (host.equals(allowed) || host.endsWith("." + allowed)) return true;
            }
            return false;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** {"title":"...","body":"...","url":"...","tag":"..."} with every value escaped. */
    static String json(String title, String body, String url, String tag) {
        return "{\"title\":" + quote(title) + ",\"body\":" + quote(body) + ",\"url\":" + quote(url) + ",\"tag\":" + quote(tag) + "}";
    }

    static String clip(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, Math.max(0, max - 1)) + "…";
    }

    private static String quote(String s) {
        if (s == null) s = "";
        StringBuilder sb = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20 || c == '\u2028' || c == '\u2029') sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }
}
