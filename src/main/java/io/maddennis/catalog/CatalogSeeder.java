package io.maddennis.catalog;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;


/** Inserts SAMPLE products (fictional brands, made-up specs and prices) into an empty catalogue. */
@Component
@ConditionalOnProperty(name = "shop.seed-sample-data", havingValue = "true", matchIfMissing = true)
public class CatalogSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CatalogSeeder.class);
    private final ProductRepository products;
    private final CategoryRepository categories;

    public CatalogSeeder(ProductRepository products, CategoryRepository categories) {
        this.products = products;
        this.categories = categories;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (products.count() > 0) return;
        Map<String, Category> c = categories.findAll().stream().collect(Collectors.toMap(Category::getCode, Function.identity()));
        for (String code : List.of("PHONES", "LAPTOPS", "TVS", "AUDIO", "GAMING", "ACCESSORIES"))
            if (!c.containsKey(code)) { log.warn("Starter category {} is missing; skipping sample data", code); return; }
        products.saveAll(List.of(
            new Product("Nova X1 Smartphone 128GB", "Nova", c.get("PHONES"), "6.5\" AMOLED display, all-day battery and a sharp dual camera.", "Storage: 128 GB\nRAM: 6 GB\nDisplay: 6.5\" AMOLED\nBattery: 5000 mAh", 24999, 25),
            new Product("Nova X1 Pro 256GB", "Nova", c.get("PHONES"), "Flagship performance with a triple camera and fast charging.", "Storage: 256 GB\nRAM: 8 GB\nDisplay: 6.7\" AMOLED 120Hz\nBattery: 5000 mAh", 49999, 12),
            new Product("Zenith A5 Budget Phone", "Zenith", c.get("PHONES"), "Reliable everyday phone with a big battery.", "Storage: 64 GB\nRAM: 4 GB\nDisplay: 6.5\" LCD\nBattery: 5000 mAh", 11999, 40),
            new Product("Aurora Book 14 Laptop", "Aurora", c.get("LAPTOPS"), "Light 14\" laptop for study and office work.", "CPU: 8-core\nRAM: 8 GB\nStorage: 512 GB SSD\nDisplay: 14\" FHD", 64999, 10),
            new Product("Aurora Book 15 Pro", "Aurora", c.get("LAPTOPS"), "Powerful 15\" laptop for creators and developers.", "CPU: 12-core\nRAM: 16 GB\nStorage: 1 TB SSD\nDisplay: 15.6\" QHD", 124999, 6),
            new Product("Volt Chromebook 11", "Volt", c.get("LAPTOPS"), "Compact, fast to boot, great for students.", "RAM: 4 GB\nStorage: 64 GB eMMC\nDisplay: 11.6\" HD\nBattery: up to 12 h", 29999, 18),
            new Product("Lumen 43\" Smart TV", "Lumen", c.get("TVS"), "4K UHD smart TV with built-in streaming apps.", "Size: 43\"\nResolution: 4K UHD\nHDR: Yes\nPorts: 3x HDMI, 2x USB", 36999, 14),
            new Product("Lumen 55\" QLED TV", "Lumen", c.get("TVS"), "Vivid QLED colours and a slim bezel.", "Size: 55\"\nResolution: 4K UHD\nPanel: QLED 120Hz\nPorts: 4x HDMI, 2x USB", 79999, 7),
            new Product("Pixelview 27\" Monitor", "Pixelview", c.get("TVS"), "27\" QHD IPS monitor with thin bezels.", "Size: 27\"\nResolution: 2560x1440\nPanel: IPS 75Hz\nPorts: HDMI, DisplayPort", 27999, 15),
            new Product("Echo Buds Wireless Earbuds", "Echo", c.get("AUDIO"), "True wireless earbuds with noise reduction.", "Battery: 6 h (24 h with case)\nBluetooth: 5.3\nWater resistance: IPX4", 6499, 60),
            new Product("Echo Over-Ear Headphones", "Echo", c.get("AUDIO"), "Comfortable wireless headphones with deep bass.", "Battery: 30 h\nBluetooth: 5.2\nFoldable: Yes", 11999, 22),
            new Product("Boomtube Portable Speaker", "Boomtube", c.get("AUDIO"), "Rugged Bluetooth speaker for outdoors.", "Battery: 12 h\nWater resistance: IP67\nBluetooth: 5.1", 8999, 30),
            new Product("Playbox Console Bundle", "Playbox", c.get("GAMING"), "Home console with two controllers.", "Storage: 1 TB\nOutput: 4K\nControllers: 2 included", 59999, 8),
            new Product("Playbox Wireless Controller", "Playbox", c.get("GAMING"), "Ergonomic wireless controller.", "Connection: Bluetooth / USB-C\nBattery: 20 h", 6999, 35),
            new Product("Charge+ 20,000 mAh Power Bank", "Charge+", c.get("ACCESSORIES"), "Fast-charging power bank with two USB ports.", "Capacity: 20,000 mAh\nOutput: 22.5 W\nPorts: USB-C, USB-A x2", 3499, 80),
            new Product("Charge+ 65W USB-C Charger", "Charge+", c.get("ACCESSORIES"), "Compact GaN charger for phone and laptop.", "Output: 65 W\nPorts: 2x USB-C, 1x USB-A", 3999, 50)
        ));
        log.info("Seeded {} sample products", products.count());
    }
}
