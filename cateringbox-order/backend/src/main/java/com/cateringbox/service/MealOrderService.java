package com.cateringbox.service;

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
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MealOrderService {
  public static final int MIN_ORDER_QUANTITY = 5;
  public static final int MAX_MODIFY_COUNT = 2;
  public static final int MAX_ADDED_BOXES = 30;
  public static final int FULL_PRICE_ADDED_BOXES = 10;
  public static final int LATE_FEE_WAIVER_MINUTES = 30;
  public static final int MAX_SERVICE_FEE = 150_000;
  private static final List<OrderStatus> HOLDING_STATUSES =
      List.of(OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.DELIVERED);

  private final MealOrderRepository mealOrderRepository;
  private final MenuItemRepository menuItemRepository;
  private final QuantityChangeLogRepository quantityChangeLogRepository;
  private final String configuredToday;

  public MealOrderService(
      MealOrderRepository mealOrderRepository,
      MenuItemRepository menuItemRepository,
      QuantityChangeLogRepository quantityChangeLogRepository,
      @Value("${cateringbox.today:2026-12-16}") String configuredToday) {
    this.mealOrderRepository = mealOrderRepository;
    this.menuItemRepository = menuItemRepository;
    this.quantityChangeLogRepository = quantityChangeLogRepository;
    this.configuredToday = configuredToday;
  }

  public LocalDate getToday() {
    return LocalDate.parse(configuredToday);
  }

  public LocalDate parseStrictDate(String rawDate, String fieldName) {
    if (rawDate == null || !rawDate.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must be a valid YYYY-MM-DD date");
    }
    try {
      return LocalDate.parse(rawDate);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is not a valid calendar date");
    }
  }

  public static int calculateAddedFee(int unitPrice, int addedBoxes) {
    int fullPriceBoxes = Math.min(addedBoxes, FULL_PRICE_ADDED_BOXES);
    int discountedBoxes = Math.max(addedBoxes - FULL_PRICE_ADDED_BOXES, 0);
    long discountedFee = ((long) unitPrice * 9L * discountedBoxes + 5L) / 10L;
    return (int) ((long) unitPrice * fullPriceBoxes + discountedFee);
  }

  public static int calculateServiceFee(int subtotal, int lateMinutes) {
    if (lateMinutes >= LATE_FEE_WAIVER_MINUTES || subtotal <= 0) {
      return 0;
    }
    long rawService = (((long) subtotal * 5L + 99_999L) / 100_000L) * 1_000L;
    return (int) Math.min(rawService, MAX_SERVICE_FEE);
  }

  public static int calculateVatAmount(int subtotal, int serviceFee) {
    long vatBase = (long) subtotal + serviceFee;
    if (vatBase <= 0) {
      return 0;
    }
    return (int) (((vatBase * 8L + 50_000L) / 100_000L) * 1_000L);
  }

  public static int calculateFillRate(int totalBoxes, int totalDailyLimit) {
    if (totalDailyLimit <= 0 || totalBoxes <= 0) {
      return 0;
    }
    return (int) (((long) totalBoxes * 100L * 2L + totalDailyLimit) / (2L * totalDailyLimit));
  }

  public List<MenuItem> listMenuItems() {
    return menuItemRepository.findAllByOrderByIdAsc();
  }

  public List<MealOrder> listOrders(String statusFilter, String dateFilter) {
    OrderStatus status = null;
    if (statusFilter != null && !statusFilter.isEmpty()) {
      try {
        status = OrderStatus.valueOf(statusFilter);
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid status filter");
      }
    }

    LocalDate date = null;
    if (dateFilter != null && !dateFilter.isEmpty()) {
      date = parseStrictDate(dateFilter, "date");
    }

    if (date != null && status != null) {
      return mealOrderRepository.findByDeliveryDateAndStatusOrderByIdAsc(date, status);
    }
    if (date != null) {
      return mealOrderRepository.findByDeliveryDateOrderByIdAsc(date);
    }
    List<MealOrder> orders = mealOrderRepository.findAllByOrderByIdAsc();
    if (status != null) {
      final OrderStatus targetStatus = status;
      return orders.stream().filter(o -> o.getStatus() == targetStatus).toList();
    }
    return orders;
  }

  private MealOrder findOrder(Long orderId) {
    return mealOrderRepository.findById(orderId)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found"));
  }

  public Map<String, Object> getOrderDetail(Long orderId) {
    MealOrder order = findOrder(orderId);
    List<QuantityChangeLog> history = quantityChangeLogRepository.findByOrderIdOrderByIdAsc(orderId);
    return Map.of("order", order, "history", history);
  }

  public int getRemainingBoxes(MenuItem menuItem, LocalDate deliveryDate) {
    int usedBoxes = mealOrderRepository
        .findByMenuItemIdAndDeliveryDateAndStatusIn(menuItem.getId(), deliveryDate, HOLDING_STATUSES)
        .stream()
        .mapToInt(MealOrder::getQuantity)
        .sum();
    return Math.max(0, menuItem.getDailyLimit() - usedBoxes);
  }

  public MealOrder createOrder(CreateOrderRequest request) {
    if (request == null || request.getCompanyName() == null || request.getCompanyName().isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "companyName is required");
    }
    if (request.getMenuItemId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "menuItemId is required");
    }
    MenuItem menuItem = menuItemRepository.findById(request.getMenuItemId())
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Menu item not found"));
    LocalDate deliveryDate = parseStrictDate(request.getDeliveryDate(), "deliveryDate");
    if (!deliveryDate.isAfter(getToday())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "deliveryDate must be after today");
    }
    Integer quantity = request.getQuantity();
    if (quantity == null || quantity < MIN_ORDER_QUANTITY) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "quantity must be a whole number >= 5");
    }
    int remaining = getRemainingBoxes(menuItem, deliveryDate);
    if (quantity > remaining) {
      throw new ApiException(HttpStatus.CONFLICT, "Not enough boxes left for this menu item on that day");
    }

    MealOrder order = new MealOrder();
    order.setMenuItem(menuItem);
    order.setCompanyName(request.getCompanyName().trim());
    order.setDeliveryDate(deliveryDate);
    order.setQuantity(quantity);
    order.setUnitPrice(menuItem.getUnitPrice());
    order.setBaseAmount(quantity * menuItem.getUnitPrice());
    order.setStatus(OrderStatus.PENDING);
    return mealOrderRepository.save(order);
  }

  public MealOrder confirmOrder(Long orderId) {
    MealOrder order = findOrder(orderId);
    if (order.getStatus() != OrderStatus.PENDING) {
      throw new ApiException(HttpStatus.CONFLICT, "Only PENDING orders can be confirmed");
    }
    if (order.getDeliveryDate().isBefore(getToday())) {
      throw new ApiException(HttpStatus.CONFLICT, "Delivery date has already passed");
    }
    order.setStatus(OrderStatus.CONFIRMED);
    return mealOrderRepository.save(order);
  }

  @Transactional
  public Map<String, Object> changeQuantity(Long orderId, Integer newQuantity) {
    if (newQuantity == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "newQuantity is required");
    }
    MealOrder order = findOrder(orderId);
    if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.CONFIRMED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only PENDING or CONFIRMED orders can increase quantity");
    }
    int oldQuantity = order.getQuantity();
    if (newQuantity <= oldQuantity) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "newQuantity must be greater than current quantity");
    }
    int addedBoxes = newQuantity - oldQuantity;
    if (addedBoxes > MAX_ADDED_BOXES) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "Cannot add more than 30 boxes in one change");
    }
    LocalDate today = getToday();
    if (!order.getDeliveryDate().isAfter(today)) {
      throw new ApiException(HttpStatus.CONFLICT, "Delivery date has arrived or passed; boxes can no longer be added");
    }
    if (order.getDeliveryDate().equals(today.plusDays(1))) {
      throw new ApiException(
          HttpStatus.CONFLICT,
          "Past kitchen cutoff time (delivery is tomorrow); boxes can no longer be added");
    }
    if (order.getModifyCount() >= MAX_MODIFY_COUNT) {
      throw new ApiException(HttpStatus.CONFLICT, "Maximum quantity increase limit (2) reached");
    }
    if (addedBoxes > getRemainingBoxes(order.getMenuItem(), order.getDeliveryDate())) {
      throw new ApiException(HttpStatus.CONFLICT, "Not enough boxes left for this menu item on that day");
    }

    int fee = calculateAddedFee(order.getUnitPrice(), addedBoxes);
    order.setQuantity(newQuantity);
    order.setModifyCount(order.getModifyCount() + 1);
    order.setAddedAmount(order.getAddedAmount() + fee);
    MealOrder saved = mealOrderRepository.save(order);

    QuantityChangeLog log = new QuantityChangeLog();
    log.setOrderId(orderId);
    log.setOldQuantity(oldQuantity);
    log.setNewQuantity(newQuantity);
    log.setAddedBoxes(addedBoxes);
    log.setFee(fee);
    log.setChangedDate(today);
    quantityChangeLogRepository.save(log);

    List<QuantityChangeLog> history = quantityChangeLogRepository.findByOrderIdOrderByIdAsc(orderId);
    return Map.of("order", saved, "fee", fee, "history", history);
  }

  @Transactional
  public MealOrder deliverOrder(Long orderId, Integer lateMinutesInput) {
    int lateMinutes = lateMinutesInput != null ? lateMinutesInput : 0;
    if (lateMinutes < 0) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "lateMinutes must be a whole number >= 0");
    }
    MealOrder order = findOrder(orderId);
    if (order.getStatus() != OrderStatus.CONFIRMED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only CONFIRMED orders can be delivered");
    }
    LocalDate today = getToday();
    if (!order.getDeliveryDate().equals(today)) {
      throw new ApiException(HttpStatus.CONFLICT, "Orders can only be delivered on their delivery date");
    }

    int subtotal = order.getBaseAmount() + order.getAddedAmount();
    int serviceFee = calculateServiceFee(subtotal, lateMinutes);
    int vatAmount = calculateVatAmount(subtotal, serviceFee);
    int totalAmount = subtotal + serviceFee + vatAmount;

    order.setLateMinutes(lateMinutes);
    order.setServiceFee(serviceFee);
    order.setVatAmount(vatAmount);
    order.setTotalAmount(totalAmount);
    order.setStatus(OrderStatus.DELIVERED);
    order.setDeliveredDate(today);
    return mealOrderRepository.save(order);
  }

  public DailyReportResponse getDailyReport(String rawDate) {
    LocalDate date = parseStrictDate(rawDate, "date");
    List<MealOrder> delivered =
        mealOrderRepository.findByDeliveryDateAndStatusOrderByIdAsc(date, OrderStatus.DELIVERED);
    int deliveredOrders = delivered.size();
    int totalBoxes = delivered.stream().mapToInt(MealOrder::getQuantity).sum();
    int totalRevenue = delivered.stream().mapToInt(MealOrder::getTotalAmount).sum();
    int totalDailyLimit = menuItemRepository.findAllByOrderByIdAsc().stream()
        .mapToInt(MenuItem::getDailyLimit)
        .sum();
    int fillRate = calculateFillRate(totalBoxes, totalDailyLimit);
    return new DailyReportResponse(
        date.toString(), deliveredOrders, totalBoxes, totalDailyLimit, fillRate, totalRevenue);
  }
}
