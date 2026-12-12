package io.maddennis.notify;

import java.util.Collection;

/** Something that can also tell a person's phones about a notification (web push). */
public interface PushSender {

    /** Best-effort and non-blocking: a failure here must never get in the way of an order or a payment. */
    void push(Collection<String> emails, String title, String body, String link, String orderNumber);
}
