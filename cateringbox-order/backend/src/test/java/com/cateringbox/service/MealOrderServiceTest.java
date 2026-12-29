package com.cateringbox.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.cateringbox.dto.CreateOrderRequest;
import com.cateringbox.dto.DailyReportResponse;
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

  @Test
  void changeQuantity_blocksTomorrowOrder_pastKitchenCutoff() {
    MenuItem item3 = menu(3L, "Bun bo Hue", 55000, 40);
    MealOrder tomorrowOrder = order(3L, item3, "2026-12-17", 25, OrderStatus.CONFIRMED);
    when(mealOrderRepository.findById(3L)).thenReturn(Optional.of(tomorrowOrder));

    ApiException ex = assertThrows(ApiException.class, () -> service.changeQuantity(3L, 30));
    assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    assertTrue(ex.getMessage().toLowerCase().contains("cutoff"));
    assertEquals(25, tomorrowOrder.getQuantity());
    verify(mealOrderRepository, never()).save(any());
  }

  @Test
  void deliveryFeeAndVatFormulas_matchAllSpecBoundaryCases() {
    assertEquals(68000, MealOrderService.calculateServiceFee(1350000, 0));
    assertEquals(113000, MealOrderService.calculateVatAmount(1350000, 68000));

    assertEquals(62000, MealOrderService.calculateServiceFee(1224000, 0));

    assertEquals(150000, MealOrderService.calculateServiceFee(3200000, 0));
    assertEquals(268000, MealOrderService.calculateVatAmount(3200000, 150000));

    assertEquals(68000, MealOrderService.calculateServiceFee(1350000, 29));
    assertEquals(0, MealOrderService.calculateServiceFee(1350000, 30));
    assertEquals(0, MealOrderService.calculateServiceFee(1350000, 40));

    assertEquals(40, MealOrderService.calculateFillRate(100, 250));
    assertEquals(38, MealOrderService.calculateFillRate(90, 240));
  }

  @Test
  void deliverOrder_updatesAmounts_andBlocksSubsequentConfirmOrQuantityChange() {
    MenuItem item1 = menu(1L, "Com ga xoi mo", 45000, 60);
    MealOrder o1 = order(1L, item1, "2026-12-16", 30, OrderStatus.CONFIRMED);
    when(mealOrderRepository.findById(1L)).thenReturn(Optional.of(o1));
    when(mealOrderRepository.save(any(MealOrder.class))).thenAnswer(inv -> inv.getArgument(0));

    MealOrder delivered = service.deliverOrder(1L, null);
    assertEquals(OrderStatus.DELIVERED, delivered.getStatus());
    assertEquals(0, delivered.getLateMinutes());
    assertEquals(68000, delivered.getServiceFee());
    assertEquals(113000, delivered.getVatAmount());
    assertEquals(1531000, delivered.getTotalAmount());
    assertEquals(LocalDate.parse("2026-12-16"), delivered.getDeliveredDate());

    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.confirmOrder(1L)).getStatus());
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.changeQuantity(1L, 35)).getStatus());
  }

  @Test
  void deliverOrder_appliesServiceFeeCapAndLateWaiver_andValidatesErrors() {
    MenuItem premium = menu(99L, "Premium Bento", 100000, 50);
    MealOrder bigOrder = order(100L, premium, "2026-12-16", 32, OrderStatus.CONFIRMED);
    when(mealOrderRepository.findById(100L)).thenReturn(Optional.of(bigOrder));
    when(mealOrderRepository.save(any(MealOrder.class))).thenAnswer(inv -> inv.getArgument(0));

    MealOrder capped = service.deliverOrder(100L, 29);
    assertEquals(150000, capped.getServiceFee());
    assertEquals(268000, capped.getVatAmount());
    assertEquals(3618000, capped.getTotalAmount());

    MealOrder lateOrder = order(20L, premium, "2026-12-16", 11, OrderStatus.CONFIRMED);
    when(mealOrderRepository.findById(20L)).thenReturn(Optional.of(lateOrder));
    MealOrder waived = service.deliverOrder(20L, 30);
    assertEquals(0, waived.getServiceFee());
    assertEquals(88000, waived.getVatAmount());
    assertEquals(1188000, waived.getTotalAmount());

    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.deliverOrder(20L, -1)).getStatus());

    MealOrder pendingToday = order(2L, premium, "2026-12-16", 10, OrderStatus.PENDING);
    when(mealOrderRepository.findById(2L)).thenReturn(Optional.of(pendingToday));
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.deliverOrder(2L, 0)).getStatus());

    MealOrder tomorrowConfirmed = order(3L, premium, "2026-12-17", 10, OrderStatus.CONFIRMED);
    when(mealOrderRepository.findById(3L)).thenReturn(Optional.of(tomorrowConfirmed));
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> service.deliverOrder(3L, 0)).getStatus());

    when(mealOrderRepository.findById(999L)).thenReturn(Optional.empty());
    assertEquals(HttpStatus.NOT_FOUND,
        assertThrows(ApiException.class, () -> service.deliverOrder(999L, 0)).getStatus());
  }

  @Test
  void getDailyReport_computesMetricsAndValidatesDate() {
    MenuItem m1 = menu(1L, "M1", 45000, 60);
    MenuItem m2 = menu(2L, "M2", 50000, 50);
    MenuItem m3 = menu(3L, "M3", 55000, 40);
    MenuItem m4 = menu(4L, "M4", 40000, 30);
    MenuItem m5 = menu(5L, "M5", 48000, 40);
    MenuItem m6 = menu(6L, "M6", 52000, 30);

    MealOrder o12 = order(12L, m1, "2026-12-15", 35, OrderStatus.DELIVERED);
    o12.setTotalAmount(1786000);
    MealOrder o13 = order(13L, m2, "2026-12-15", 28, OrderStatus.DELIVERED);
    o13.setTotalAmount(1512000);
    MealOrder o14 = order(14L, m3, "2026-12-15", 22, OrderStatus.DELIVERED);
    o14.setTotalAmount(1360000);
    MealOrder o16 = order(16L, m4, "2026-12-15", 15, OrderStatus.DELIVERED);
    o16.setTotalAmount(680000);

    when(mealOrderRepository.findByDeliveryDateAndStatusOrderByIdAsc(
        LocalDate.parse("2026-12-15"), OrderStatus.DELIVERED))
        .thenReturn(List.of(o12, o13, o14, o16));
    when(menuItemRepository.findAllByOrderByIdAsc()).thenReturn(List.of(m1, m2, m3, m4, m5, m6));

    DailyReportResponse report = service.getDailyReport("2026-12-15");
    assertEquals("2026-12-15", report.getDate());
    assertEquals(4, report.getDeliveredOrders());
    assertEquals(100, report.getTotalBoxes());
    assertEquals(250, report.getTotalDailyLimit());
    assertEquals(40, report.getFillRate());
    assertEquals(5338000, report.getTotalRevenue());

    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.getDailyReport(null)).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> service.getDailyReport("2026-02-30")).getStatus());
  }
}
