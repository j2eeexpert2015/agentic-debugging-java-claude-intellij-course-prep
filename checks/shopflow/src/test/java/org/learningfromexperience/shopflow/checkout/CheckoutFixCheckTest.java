package org.learningfromexperience.shopflow.checkout;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.shopflow.catalog.ProductRepository;
import org.learningfromexperience.shopflow.demo.DemoDataService;
import org.learningfromexperience.shopflow.inventory.InsufficientStockException;
import org.learningfromexperience.shopflow.orders.OrderRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Fix check for the failed-order (lessons 2 and 3) scenario: the complete correct behaviour. While the problem is there, at least one test
 * fails; after a complete fix, every test passes. Run by ValidateFix after a fix run, and by check-scenarios.cmd and check-solutions.cmd
 * in the course prep kit; never part of the application.
 */
@SpringBootTest
@Tag("fix-check")
class CheckoutFixCheckTest {

    @Autowired
    private OrderService orderService;

    @Autowired
    private DemoDataService demoDataService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private ProductRepository productRepository;

    @BeforeEach
    void resetShop() {
        demoDataService.reset();
    }

    @Test
    @DisplayName("Failed order fixed: a checkout rejected for stock leaves no order and no stock change (placeOrder(request))")
    void rejectedCheckoutLeavesNothingBehind() {
        assertRejectedCheckoutLeavesNothing(() -> orderService.placeOrder(rejectedCart()));
    }

    @Test
    @DisplayName("Failed order fixed: the same through the checkout with an idempotency key (placeOrder(request, key))")
    void rejectedCheckoutWithKeyLeavesNothingBehind() {
        assertRejectedCheckoutLeavesNothing(() -> orderService.placeOrder(rejectedCart(), "fix-check-1"));
    }

    @Test
    @DisplayName("Failed order fixed: a checkout with enough stock still saves the order and takes the stock")
    void checkoutWithEnoughStockStillWorks() {
        long ordersBefore = orderRepository.count();
        int backpacksBefore = stockOf("P-BACKPACK");

        orderService.placeOrder(new PlaceOrderRequest("C-1002", List.of(new PlaceOrderRequest.Item("P-BACKPACK", 1))));

        assertEquals(ordersBefore + 1, orderRepository.count(), "orders after a successful checkout");
        assertEquals(backpacksBefore - 1, stockOf("P-BACKPACK"), "backpacks in stock after a successful checkout");
    }

    private void assertRejectedCheckoutLeavesNothing(org.junit.jupiter.api.function.Executable checkout) {
        long ordersBefore = orderRepository.count();
        int backpacksBefore = stockOf("P-BACKPACK");
        int headphonesBefore = stockOf("P-HEADPHONES");

        assertThrows(InsufficientStockException.class, checkout);

        assertEquals(ordersBefore, orderRepository.count(), "orders after the rejected checkout");
        assertEquals(backpacksBefore, stockOf("P-BACKPACK"), "backpacks in stock after the rejected checkout");
        assertEquals(headphonesBefore, stockOf("P-HEADPHONES"), "headphones in stock after the rejected checkout");
    }

    private static PlaceOrderRequest rejectedCart() {
        return new PlaceOrderRequest("C-1002", List.of(
                new PlaceOrderRequest.Item("P-BACKPACK", 1),
                new PlaceOrderRequest.Item("P-HEADPHONES", 2)));
    }

    private int stockOf(String productId) {
        return productRepository.findById(productId).orElseThrow().getStock();
    }
}
