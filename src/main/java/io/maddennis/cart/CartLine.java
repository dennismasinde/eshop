package io.maddennis.cart;

import java.io.Serializable;

public record CartLine(long productId, int quantity) implements Serializable {}
