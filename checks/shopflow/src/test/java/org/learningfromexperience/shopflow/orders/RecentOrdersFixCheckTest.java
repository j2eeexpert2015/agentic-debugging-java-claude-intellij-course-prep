package org.learningfromexperience.shopflow.orders;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.shopflow.checkout.OrderService;
import org.learningfromexperience.shopflow.checkout.PlaceOrderRequest;
import org.learningfromexperience.shopflow.demo.DemoDataService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Fix check for the missing-order-playwright (lesson 7) scenario: the complete correct behaviour. While the problem is there, at least one test
 * fails; after a complete fix, every test passes. Run by ValidateFix after a fix run, and by check-scenarios.cmd and
 * check-solutions.cmd in the course prep kit; never part of the application.
 */
@SpringBootTest
@Tag("fix-check")
class RecentOrdersFixCheckTest {

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderHistoryService orderHistoryService;

    @Autowired
    private DemoDataService demoDataService;

    @BeforeEach
    void resetShop() {
        demoDataService.reset();
    }

    @Test
    @DisplayName("Missing order fixed: Asha's new order is the first one in her My Orders")
    void ashaSeesHerNewOrderFirst() {
        Long ashaOrder = placeOneSpeaker("C-1001");

        List<Long> ids = orderIds("C-1001");
        assertFalse(ids.isEmpty(), "Asha's My Orders is empty");
        assertEquals(ashaOrder, ids.get(0), "first order in Asha's My Orders");
    }

    @Test
    @DisplayName("Missing order fixed: Ravi's new order is still the first one in his My Orders")
    void raviStillSeesHisNewOrderFirst() {
        Long raviOrder = placeOneSpeaker("C-1002");

        List<Long> ids = orderIds("C-1002");
        assertFalse(ids.isEmpty(), "Ravi's My Orders is empty");
        assertEquals(raviOrder, ids.get(0), "first order in Ravi's My Orders");
    }

    private Long placeOneSpeaker(String customerId) {
        return orderService.placeOrder(new PlaceOrderRequest(customerId,
                List.of(new PlaceOrderRequest.Item("P-SPEAKER", 1)), "NORTH")).getId();
    }

    private List<Long> orderIds(String customerId) {
        return orderHistoryService.ordersOf(customerId).stream().map(OrderHistoryService.OrderView::id).toList();
    }
}
