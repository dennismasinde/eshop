package io.maddennis;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import java.nio.file.Paths;

@Configuration
public class ShopWebConfig implements WebMvcConfigurer {
    @Value("${shop.images.directory:./data/product-images}") private String imageDirectory;
    @Override public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = Paths.get(imageDirectory).toAbsolutePath().normalize().toUri().toString();
        registry.addResourceHandler("/product-images/**").addResourceLocations(location);
    }
}
