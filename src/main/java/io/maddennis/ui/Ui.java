package io.maddennis.ui;

import com.vaadin.flow.component.html.Span;
import io.maddennis.order.CustomerOrder;
import io.maddennis.order.FulfilmentStatus;
import io.maddennis.order.OrderStatus;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

final class Ui {
    private Ui() {}

    static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm").withZone(ZoneId.of("Africa/Nairobi"));

    static Span statusPill(OrderStatus status) {
        Span s = new Span(switch (status) {
            case PAID -> "Paid";
            case PENDING_PAYMENT -> "Awaiting payment";
            case CANCELLED -> "Cancelled";
        });
        s.addClassNames("status-pill", status.name().toLowerCase().replace('_', '-'));
        return s;
    }

    /** Delivery progress of a PAID order; a refunded order shows "Refunded" instead. */
    static Span deliveryPill(CustomerOrder o) {
        if (o.getStatus() != OrderStatus.PAID) {
            Span s = new Span("—");
            s.addClassName("muted");
            return s;
        }
        if (o.isRefunded()) {
            Span s = new Span(o.isFullyRefunded() ? "Refunded" : "Part refunded");
            s.addClassNames("status-pill", "refunded");
            return s;
        }
        return fulfilmentPill(o.getFulfilment());
    }

    static Span fulfilmentPill(FulfilmentStatus f) {
        Span s = new Span(f.label());
        s.addClassNames("status-pill", "fulfil-" + f.name().toLowerCase().replace('_', '-'));
        return s;
    }
}
