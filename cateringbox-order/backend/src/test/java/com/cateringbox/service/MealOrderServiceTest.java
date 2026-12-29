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
import com.cateringbox.model.QuantityChangeLog;
import com.cateringbox.repository.MealOrderRepository;
import com.cateringbox.repository.MenuItemRepository;
import com.cateringbox.repository.QuantityChangeLogRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class MealOrderServiceTest {
  @Mock private MealOrderRepository mealOrderRepository;
  @Mock private MenuItemRepository menuItemRepository;
  @Mock private QuantityChangeLogRepository quantityChangeLogRepository;

  private MealOrderService service;

  @BeforeEach
  void setUp() {
    service = new MealOrderService(
        mealOrderRepository, menuItemRepository, quantityChangeLogRepository, "2026-12-16");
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

  @Test
  void calculateAddedFee_handlesTieredPricingAccurately() {
    assertEquals(225000, MealOrderService.calculateAddedFee(45000, 5));
    assertEquals(450000, MealOrderService.calculateAddedFee(45000, 10));
    assertEquals(652500, MealOrderService.calculateAddedFee(45000, 15));
    assertEquals(649000, MealOrderService.calculateAddedFee(55000, 12));
    assertEquals(797500, MealOrderService.calculateAddedFee(55000, 15));
  }

  @Test
  void changeQuantity_allowsExactRemainingBoxes_andPersistsLog() {
    MenuItem item1 = menu(1L, "Com ga xoi mo", 45000, 60);
    MealOrder o5 = order(5L, item1, "2026-12-18", 40, OrderStatus.PENDING);
    MealOrder o6 = order(6L, item1, "2026-12-18", 15, OrderStatus.CONFIRMED);
    when(mealOrderRepository.findById(5L)).thenReturn(Optional.of(o5));
    when(mealOrderRepository.findByMenuItemIdAndDeliveryDateAndStatusIn(
        eq(1L), eq(LocalDate.parse("2026-12-18")), any()))
        .thenReturn(List.of(o5, o6));
    when(mealOrderRepository.save(any(MealOrder.class))).thenAnswer(inv -> inv.getArgument(0));
    when(quantityChangeLogRepository.findByOrderIdOrderByIdAsc(5L)).thenReturn(List.of());

    Map<String, Object> result = service.changeQuantity(5L, 45);
    MealOrder saved = (MealOrder) result.get("order");
    assertEquals(45, saved.getQuantity());
    assertEquals(1, saved.getModifyCount());
    assertEquals(225000, saved.getAddedAmount());
    assertEquals(225000, result.get("fee"));
    assertEquals(60, item1.getDailyLimit());

    ArgumentCaptor<QuantityChangeLog> captor = ArgumentCaptor.forClass(QuantityChangeLog.class);
    verify(quantityChangeLogRepository).save(captor.capture());
    assertEquals(40, captor.getValue().getOldQuantity());
    assertEquals(45, captor.getValue().getNewQuantity());
    assertEquals(5, captor.getValue().getAddedBoxes());
    assertEquals(225000, captor.getValue().getFee());
    assertEquals(LocalDate.parse("2026-12-16"), captor.getValue().getChangedDate());
  }

  @Test
  void changeQuantity_blocksOverRemaining_andKeepsOrderUnchanged() {
    MenuItem item1 = menu(1L, "Com ga xoi mo", 45000, 60);
    MealOrder o5 = order(5L, item1, "2026-12-18", 40, OrderStatus.PENDING);
    MealOrder o6 = order(6L, item1, "2026-12-18", 15, OrderStatus.CONFIRMED);
    when(mealOrderRepository.findById(5L)).thenReturn(Optional.of(o5));
    when(mealOrderRepository.findByMenuItemIdAndDeliveryDateAndStatusIn(
        eq(1L), eq(LocalDate.parse("2026-12-18")), any()))
        .thenReturn(List.of(o5, o6));

    ApiException ex = assertThrows(ApiException.class, () -> service.changeQuantity(5L, 46));
    assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    assertEquals(40, o5.getQuantity());
    assertEquals(0, o5.getModifyCount());
    verify(mealOrderRepository, never()).save(any());
    verify(quantityChangeLogRepository, never()).save(any());
  }

  @Test
  void changeQuantity_validatesAllErrorCases() {
    MenuItem item6 = menu(6L, "Com ca kho to", 52000, 30);
    MealOrder o9 = order(9L, item6, "2026-12-20", 18, OrderStatus.PENDING);
    o9.setModifyCount(2);
    when(mealOrderRepository.findById(9L)).thenReturn(Optional.of(o9));
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.changeQuantity(9L, 20)).getStatus());

    MealOrder todayOrder = order(1L, item6, "2026-12-16", 10, OrderStatus.CONFIRMED);
    when(mealOrderRepository.findById(1L)).thenReturn(Optional.of(todayOrder));
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.changeQuantity(1L, 15)).getStatus());

    MealOrder delivered = order(11L, item6, "2026-12-20", 10, OrderStatus.DELIVERED);
    when(mealOrderRepository.findById(11L)).thenReturn(Optional.of(delivered));
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.changeQuantity(11L, 15)).getStatus());

    MealOrder cancelled = order(8L, item6, "2026-12-20", 10, OrderStatus.CANCELLED);
    when(mealOrderRepository.findById(8L)).thenReturn(Optional.of(cancelled));
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.changeQuantity(8L, 15)).getStatus());

    MealOrder future = order(21L, item6, "2026-12-23", 10, OrderStatus.PENDING);
    when(mealOrderRepository.findById(21L)).thenReturn(Optional.of(future));
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.changeQuantity(21L, null)).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.changeQuantity(21L, 10)).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.changeQuantity(21L, 41)).getStatus());

    when(mealOrderRepository.findById(999L)).thenReturn(Optional.empty());
    assertEquals(HttpStatus.NOT_FOUND,
        assertThrows(ApiException.class, () -> service.changeQuantity(999L, 20)).getStatus());
  }
}
