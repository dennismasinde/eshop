package io.maddennis;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class ShopConfig {
    private final String name;
    private final String currency;

    public ShopConfig(@Value("${shop.name:Eshop}") String name, @Value("${shop.currency:KES}") String currency) {
        this.name = name;
        this.currency = currency;
    }

    public String name() { return name; }
    public String currency() { return currency; }

    /** e.g. "KES 24,999" */
    public String money(long amount) {
        return currency + " " + String.format(Locale.ENGLISH, "%,d", amount);
    }
}
