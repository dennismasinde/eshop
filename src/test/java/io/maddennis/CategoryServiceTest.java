package io.maddennis;

import io.maddennis.auth.AdminAccount;
import io.maddennis.auth.AdminRole;
import io.maddennis.catalog.Category;
import io.maddennis.catalog.CategoryRepository;
import io.maddennis.catalog.CategoryService;
import io.maddennis.catalog.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CategoryServiceTest {

    private CategoryRepository categories;
    private ProductRepository products;
    private CategoryService service;
    private final AdminAccount pm = new AdminAccount("pm@shop.co.ke", AdminRole.PRODUCT_MANAGER);

    private static Category cat(long id, String code, String name, int order) {
        Category c = new Category(code, name, order);
        ReflectionTestUtils.setField(c, "id", id);
        return c;
    }

    @BeforeEach
    void setUp() {
        categories = mock(CategoryRepository.class);
        products = mock(ProductRepository.class);
        service = new CategoryService(categories, products);
        when(categories.save(any(Category.class))).thenAnswer(i -> i.getArgument(0));
        when(categories.findAll()).thenReturn(List.of(cat(1, "PHONES", "Phones", 1)));
    }

    @Test
    void createsWithGeneratedCodeAndNextSortOrder() {
        Category c = service.create(pm, "  Smart   Watches & Bands ");
        assertEquals("Smart Watches & Bands", c.getName());
        assertEquals("SMART_WATCHES_BANDS", c.getCode());
        assertEquals(2, c.getSortOrder());
    }

    @Test
    void codeCollisionGetsASuffix() {
        when(categories.existsByCode("PHONES")).thenReturn(true);
        assertEquals("PHONES_2", service.create(pm, "Phones!").getCode());
    }

    @Test
    void rejectsDuplicateAndBadNames() {
        when(categories.findByNameIgnoreCase("Phones")).thenReturn(Optional.of(cat(1, "PHONES", "Phones", 1)));
        assertThrows(IllegalArgumentException.class, () -> service.create(pm, "Phones"));
        assertThrows(IllegalArgumentException.class, () -> service.create(pm, " x "));
        assertThrows(IllegalArgumentException.class, () -> service.create(pm, null));
    }

    @Test
    void onlyCatalogueManagersMayChangeCategories() {
        assertThrows(SecurityException.class, () -> service.create(new AdminAccount("c@shop.co.ke", AdminRole.CASHIER), "Toys"));
        assertThrows(SecurityException.class, () -> service.create(new AdminAccount("o@shop.co.ke", AdminRole.ORDER_MANAGER), "Toys"));
        assertThrows(SecurityException.class, () -> service.create(null, "Toys"));
        AdminAccount off = new AdminAccount("x@shop.co.ke", AdminRole.ADMIN);
        off.setEnabled(false);
        assertThrows(SecurityException.class, () -> service.create(off, "Toys"));
    }

    @Test
    void deleteRefusedWhileProductsUseItUnlessMoved() {
        Category phones = cat(1, "PHONES", "Phones", 1);
        Category audio = cat(2, "AUDIO", "Audio", 2);
        when(categories.findById(1L)).thenReturn(Optional.of(phones));
        when(categories.findById(2L)).thenReturn(Optional.of(audio));
        when(products.countByCategory(phones)).thenReturn(3L);

        assertThrows(IllegalStateException.class, () -> service.delete(pm, 1L, null));
        assertThrows(IllegalArgumentException.class, () -> service.delete(pm, 1L, 1L));
        verify(categories, never()).delete(any());

        service.delete(pm, 1L, 2L);
        verify(products).reassignCategory(phones, audio);
        verify(categories).delete(phones);
    }

    @Test
    void emptyCategoryDeletesDirectly() {
        Category toys = cat(5, "TOYS", "Toys", 5);
        when(categories.findById(5L)).thenReturn(Optional.of(toys));
        when(products.countByCategory(toys)).thenReturn(0L);
        service.delete(pm, 5L, null);
        verify(categories).delete(toys);
        verify(products, never()).reassignCategory(any(), any());
    }

    @Test
    void movingSwapsNeighbours() {
        Category a = cat(1, "A", "A", 1), b = cat(2, "B", "B", 2), c = cat(3, "C", "C", 3);
        when(categories.findAllByOrderBySortOrderAscNameAsc()).thenReturn(List.of(a, b, c));
        service.move(pm, 3L, -1);
        assertEquals(1, a.getSortOrder());
        assertEquals(3, b.getSortOrder());
        assertEquals(2, c.getSortOrder());
        service.move(pm, 1L, -1);   // already first: no-op
        assertEquals(1, a.getSortOrder());
    }

    @Test
    void archiveHidesCategoryButKeepsItsProducts() {
        Category phones = cat(1, "PHONES", "Phones", 1);
        when(categories.findById(1L)).thenReturn(Optional.of(phones));
        assertTrue(phones.isActive());

        service.archive(pm, 1L);
        assertFalse(phones.isActive());
        verify(categories, never()).delete(any());
        verify(products, never()).reassignCategory(any(), any());

        service.restore(pm, 1L);
        assertTrue(phones.isActive());
    }

    @Test
    void onlyCatalogueManagersMayArchive() {
        assertThrows(SecurityException.class, () -> service.archive(new AdminAccount("c@shop.co.ke", AdminRole.CASHIER), 1L));
        assertThrows(SecurityException.class, () -> service.restore(null, 1L));
    }

    @Test
    void newCategoryCannotReuseAnArchivedName() {
        Category old = cat(9, "TOYS", "Toys", 9);
        old.setActive(false);
        when(categories.findByNameIgnoreCase("Toys")).thenReturn(Optional.of(old));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.create(pm, "Toys"));
        assertTrue(ex.getMessage().contains("Restore it"));
    }
}
