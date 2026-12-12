package io.maddennis.notify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/** Plain unit tests for the web push helpers: no Spring context, no database, no network. */
class PushPayloadTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "https://fcm.googleapis.com/fcm/send/abc",
            "https://updates.push.services.mozilla.com/wpush/v2/abc",
            "https://web.push.apple.com/QAbc",
            "https://wns2-par02p.notify.windows.com/w/?token=x"})
    void acceptsTheBrowserPushServices(String endpoint) {
        assertTrue(PushPayload.endpointAllowed(endpoint));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://fcm.googleapis.com/x",
            "https://evil.example.com/fcm.googleapis.com",
            "https://fcm.googleapis.com.evil.com/x",
            "https://user@fcm.googleapis.com/x",
            "https://fcm.googleapis.com:8443/x",
            "https://169.254.169.254/latest",
            "not a url", ""})
    void refusesEverythingElse(String endpoint) {
        assertFalse(PushPayload.endpointAllowed(endpoint));
    }

    @Test
    void refusesNull() {
        assertFalse(PushPayload.endpointAllowed(null));
    }

    @Test
    void escapesTheMessage() {
        assertEquals("{\"title\":\"Hi \\\"you\\\"\",\"body\":\"a\\nb\\\\c\",\"url\":\"order/ES-1\",\"tag\":\"ES-1\"}",
                PushPayload.json("Hi \"you\"", "a\nb\\c", "order/ES-1", "ES-1"));
    }

    @Test
    void treatsMissingValuesAsEmpty() {
        assertEquals("{\"title\":\"\",\"body\":\"\",\"url\":\"\",\"tag\":\"\"}", PushPayload.json(null, null, null, null));
    }

    @Test
    void clipsLongText() {
        assertEquals("abc", PushPayload.clip("abc", 5));
        assertEquals("abcd…", PushPayload.clip("abcdefgh", 5));
    }
}
