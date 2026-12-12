package io.maddennis;

import io.maddennis.catalog.ProductRepository;
import io.maddennis.inventory.InventoryService;
import io.maddennis.inventory.MovementType;
import io.maddennis.inventory.StockMovement;
import io.maddennis.inventory.StockMovementRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InventoryServiceTest {

    private ProductRepository products;
    private StockMovementRepository movements;
    private InventoryService inventory;

    @BeforeEach
    void setUp() {
        products = mock(ProductRepository.class);
        movements = mock(StockMovementRepository.class);
        inventory = new InventoryService(products, movements);
        when(products.nameOf(7L)).thenReturn("Phone X");
    }

    @Test
    void successfulRemovalIsLoggedWithBalance() {
        when(products.removeIfAvailable(7L, 2)).thenReturn(1);
        when(products.stockOf(7L)).thenReturn(3);

        assertTrue(inventory.tryRemove(7L, 2, MovementType.SHOP_SALE, "SH-1", "till@shop.co.ke"));

        ArgumentCaptor<StockMovement> cap = ArgumentCaptor.forClass(StockMovement.class);
        verify(movements).save(cap.capture());
        assertEquals(-2, cap.getValue().getDelta());
        assertEquals(3, cap.getValue().getBalanceAfter());
        assertEquals(MovementType.SHOP_SALE, cap.getValue().getType());
        assertEquals("Phone X", cap.getValue().getProductName());
    }

    @Test
    void refusedRemovalChangesAndLogsNothing() {
        when(products.removeIfAvailable(7L, 9)).thenReturn(0);
        assertFalse(inventory.tryRemove(7L, 9, MovementType.SHOP_SALE, "SH-2", "till@shop.co.ke"));
        verify(movements, never()).save(any());
    }

    @Test
    void rejectsNonPositiveQuantities() {
        assertThrows(IllegalArgumentException.class, () -> inventory.tryRemove(7L, 0, MovementType.SHOP_SALE, null, "x"));
        assertThrows(IllegalArgumentException.class, () -> inventory.add(7L, -1, MovementType.RESTOCK, null, "x", null));
        assertThrows(IllegalArgumentException.class, () -> inventory.setOnHand(7L, -5, "x", null));
    }
}
