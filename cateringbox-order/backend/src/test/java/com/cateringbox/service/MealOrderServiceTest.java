package com.cateringbox.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.cateringbox.dto.CreateOrderRequest;
import com.cateringbox.exception.ApiException;
import com.cateringbox.model.MealOrder;
import com.cateringbox.model.MenuItem;
import com.cateringbox.model.OrderStatus;
import com.cateringbox.repository.MealOrderRepository;
import com.cateringbox.repository.MenuItemRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class MealOrderServiceTest {
  @Mock private MealOrderRepository mealOrderRepository;
  @Mock private MenuItemRepository menuItemRepository;

  private MealOrderService service;

  @BeforeEach
  void setUp() {
    service = new MealOrderService(mealOrderRepository, menuItemRepository, "2026-12-16");
  }

  private MenuItem menu(Long id, String name, int price, int limit) {
    MenuItem item = new MenuItem();
    item.setId(id);
    item.setName(name);
    item.setUnitPrice(price);
    item.setDailyLimit(limit);
    return item;
  }

  private MealOrder order(Long id, MenuItem item, String date, int qty, OrderStatus status) {
    MealOrder o = new MealOrder();
    o.setId(id);
    o.setMenuItem(item);
    o.setCompanyName("Company " + id);
    o.setDeliveryDate(LocalDate.parse(date));
    o.setQuantity(qty);
    o.setUnitPrice(item.getUnitPrice());
    o.setBaseAmount(qty * item.getUnitPrice());
    o.setStatus(status);
    return o;
  }

  @Test
  void createOrder_blocksOverRemainingLimit_andDoesNotMutateMenuItem() {
    MenuItem item4 = menu(4L, "Com chay thap cam", 40000, 30);
    MealOrder existing = order(4L, item4, "2026-12-19", 25, OrderStatus.PENDING);
    when(menuItemRepository.findById(4L)).thenReturn(Optional.of(item4));
    when(mealOrderRepository.findByMenuItemIdAndDeliveryDateAndStatusIn(
        eq(4L), eq(LocalDate.parse("2026-12-19")), any()))
        .thenReturn(List.of(existing));

    CreateOrderRequest req = new CreateOrderRequest();
    req.setMenuItemId(4L);
    req.setCompanyName("Test Co");
    req.setDeliveryDate("2026-12-19");
    req.setQuantity(10);

    ApiException ex = assertThrows(ApiException.class, () -> service.createOrder(req));
    assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    assertEquals(30, item4.getDailyLimit());
    verify(mealOrderRepository, never()).save(any());
  }

  @Test
  void createOrder_allowsExactRemainingLimit() {
    MenuItem item4 = menu(4L, "Com chay thap cam", 40000, 30);
    MealOrder existing = order(4L, item4, "2026-12-19", 25, OrderStatus.PENDING);
    when(menuItemRepository.findById(4L)).thenReturn(Optional.of(item4));
    when(mealOrderRepository.findByMenuItemIdAndDeliveryDateAndStatusIn(
        eq(4L), eq(LocalDate.parse("2026-12-19")), any()))
        .thenReturn(List.of(existing));
    when(mealOrderRepository.save(any(MealOrder.class))).thenAnswer(inv -> inv.getArgument(0));

    CreateOrderRequest req = new CreateOrderRequest();
    req.setMenuItemId(4L);
    req.setCompanyName("Exact Co");
    req.setDeliveryDate("2026-12-19");
    req.setQuantity(5);

    MealOrder saved = service.createOrder(req);
    assertEquals(5, saved.getQuantity());
    assertEquals(200000, saved.getBaseAmount());
    assertEquals(OrderStatus.PENDING, saved.getStatus());
    assertEquals(30, item4.getDailyLimit());
  }

  @Test
  void createOrder_rejectsUnderMinimumQuantity() {
    MenuItem item4 = menu(4L, "Com chay thap cam", 40000, 30);
    when(menuItemRepository.findById(4L)).thenReturn(Optional.of(item4));

    CreateOrderRequest req = new CreateOrderRequest();
    req.setMenuItemId(4L);
    req.setCompanyName("Small Co");
    req.setDeliveryDate("2026-12-19");
    req.setQuantity(4);

    ApiException ex = assertThrows(ApiException.class, () -> service.createOrder(req));
    assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
  }

  @Test
  void listOrders_combinesDateAndStatusFilter_andRejectsInvalidDate() {
    MenuItem item1 = menu(1L, "Com ga", 45000, 60);
    MealOrder o5 = order(5L, item1, "2026-12-18", 40, OrderStatus.PENDING);
    when(mealOrderRepository.findByDeliveryDateAndStatusOrderByIdAsc(
        LocalDate.parse("2026-12-18"), OrderStatus.PENDING))
        .thenReturn(List.of(o5));

    List<MealOrder> filtered = service.listOrders("PENDING", "2026-12-18");
    assertEquals(1, filtered.size());
    assertEquals(5L, filtered.get(0).getId());

    ApiException badDate = assertThrows(ApiException.class, () -> service.listOrders(null, "2026-13-01"));
    assertEquals(HttpStatus.BAD_REQUEST, badDate.getStatus());
  }

  @Test
  void confirmOrder_allowsTodayPending_blocksPastAndWrongStatusAndMissing() {
    MenuItem item2 = menu(2L, "Com suon", 50000, 50);
    MealOrder todayPending = order(2L, item2, "2026-12-16", 20, OrderStatus.PENDING);
    when(mealOrderRepository.findById(2L)).thenReturn(Optional.of(todayPending));
    when(mealOrderRepository.save(any(MealOrder.class))).thenAnswer(inv -> inv.getArgument(0));

    MealOrder confirmed = service.confirmOrder(2L);
    assertEquals(OrderStatus.CONFIRMED, confirmed.getStatus());

    MealOrder pastPending = order(50L, item2, "2026-12-15", 20, OrderStatus.PENDING);
    when(mealOrderRepository.findById(50L)).thenReturn(Optional.of(pastPending));
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.confirmOrder(50L)).getStatus());

    MealOrder alreadyConfirmed = order(1L, item2, "2026-12-16", 20, OrderStatus.CONFIRMED);
    when(mealOrderRepository.findById(1L)).thenReturn(Optional.of(alreadyConfirmed));
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.confirmOrder(1L)).getStatus());

    when(mealOrderRepository.findById(999L)).thenReturn(Optional.empty());
    assertEquals(HttpStatus.NOT_FOUND,
        assertThrows(ApiException.class, () -> service.confirmOrder(999L)).getStatus());
  }
}
