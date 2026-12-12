package io.maddennis.catalog;

import jakarta.persistence.*;

@Entity
@Table(name = "products")
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;
    @Column(nullable = false)
    private String brand;

    /** Points at categories.code, the same values the old enum stored, so existing rows keep working. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "category", referencedColumnName = "code", nullable = false)
    private Category category;

    @Column(length = 2000)
    private String description;

    /** One "Label: value" per line. */
    @Column(length = 2000)
    private String specs;

    /** Whole currency units (KES). */
    @Column(nullable = false)
    private long price;

    @Column(nullable = false)
    private int stock;

    @Column(length = 1024)
    private String imageUrl;

    @Column(length = 4000)
    private String additionalImageUrls;

    @Column(nullable = false)
    private boolean active = true;

    protected Product() {}

    public Product(String name, String brand, Category category, String description, String specs, long price, int stock) {
        this.name = name;
        this.brand = brand;
        this.category = category;
        this.description = description;
        this.specs = specs;
        this.price = price;
        this.stock = stock;
    }

    /** Own image if set, otherwise the bundled category placeholder. */
    public String imageSrc() {
        return imageUrl != null && !imageUrl.isBlank() ? imageUrl : category.placeholderImage();
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getBrand() { return brand; }
    public Category getCategory() { return category; }
    public String getDescription() { return description; }
    public String getSpecs() { return specs; }
    public long getPrice() { return price; }
    public int getStock() { return stock; }
    public boolean isActive() { return active; }
    public String getAdditionalImageUrls() { return additionalImageUrls; }
    public java.util.List<String> imageUrls() {
        java.util.List<String> urls = new java.util.ArrayList<>();
        if (imageUrl != null && !imageUrl.isBlank()) urls.add(imageUrl);
        if (additionalImageUrls != null && !additionalImageUrls.isBlank())
            for (String url : additionalImageUrls.split("\\n")) if (!url.isBlank()) urls.add(url.trim());
        if (urls.isEmpty()) urls.add(imageSrc());
        return urls;
    }
    public void update(String name, String brand, Category category, String description, String specs, long price, int stock, boolean active) {
        this.name = name; this.brand = brand; this.category = category; this.description = description;
        this.specs = specs; this.price = price; this.stock = stock; this.active = active;
    }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    /** The images actually stored for this product (no category placeholder), main image first. */
    public java.util.List<String> storedImageUrls() {
        java.util.List<String> urls = new java.util.ArrayList<>();
        if (imageUrl != null && !imageUrl.isBlank()) urls.add(imageUrl);
        if (additionalImageUrls != null && !additionalImageUrls.isBlank())
            for (String url : additionalImageUrls.split("\\n")) if (!url.isBlank()) urls.add(url.trim());
        return urls;
    }
    /** Replaces all images; the first one becomes the main image. */
    public void setImages(java.util.List<String> urls) {
        this.imageUrl = urls.isEmpty() ? null : urls.get(0);
        this.additionalImageUrls = urls.size() > 1 ? String.join("\n", urls.subList(1, urls.size())) : null;
    }
    public void addImageUrl(String url) {
        if (this.imageUrl == null || this.imageUrl.isBlank()) this.imageUrl = url;
        else this.additionalImageUrls = (this.additionalImageUrls == null || this.additionalImageUrls.isBlank())
                ? url : this.additionalImageUrls + "\n" + url;
    }
    public void setStock(int stock) { this.stock = stock; }
    public void setActive(boolean active) { this.active = active; }
}