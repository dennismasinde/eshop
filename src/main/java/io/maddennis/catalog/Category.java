package io.maddennis.catalog;

import jakarta.persistence.*;

import java.io.Serializable;
import java.util.Locale;
import java.util.Set;

/**
 * A product category, managed by the shop in the admin workspace. {@code code} is the stable
 * identifier products point at (it never changes, even when the category is renamed);
 * {@code name} is what shoppers see.
 */
@Entity
@Table(name = "categories", uniqueConstraints = {
        @UniqueConstraint(name = "uk_category_code", columnNames = "code"),
        @UniqueConstraint(name = "uk_category_name", columnNames = "name")})
public class Category implements Serializable {

    /** Codes that have a bundled placeholder picture under /images/products/. */
    private static final Set<String> BUNDLED_PLACEHOLDERS = Set.of("PHONES", "LAPTOPS", "TVS", "AUDIO", "GAMING", "ACCESSORIES");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false, length = 32)
    private String code;

    @Column(nullable = false, length = 64)
    private String name;

    @Column(nullable = false)
    private int sortOrder;

    /** Archived categories are hidden from the shop and from pickers for new products, but stay in the database. */
    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean active = true;

    protected Category() {}

    public Category(String code, String name, int sortOrder) {
        this.code = code;
        this.name = name;
        this.sortOrder = sortOrder;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public int getSortOrder() { return sortOrder; }
    public void setName(String name) { this.name = name; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    /** What shoppers see. */
    public String label() { return name; }

    /** Lower-case form of the code. */
    public String slug() { return code.toLowerCase(Locale.ROOT); }

    /** Placeholder picture for products without their own photo. */
    public String placeholderImage() {
        return "/images/products/" + (BUNDLED_PLACEHOLDERS.contains(code) ? slug() : "generic") + ".svg";
    }
}
