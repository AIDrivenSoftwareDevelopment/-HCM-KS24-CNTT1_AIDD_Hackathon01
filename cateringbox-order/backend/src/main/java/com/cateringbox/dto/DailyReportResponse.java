package com.cateringbox.dto;

public class DailyReportResponse {
  private final String date;
  private final int deliveredOrders;
  private final int totalBoxes;
  private final int totalDailyLimit;
  private final int fillRate;
  private final int totalRevenue;

  public DailyReportResponse(
      String date,
      int deliveredOrders,
      int totalBoxes,
      int totalDailyLimit,
      int fillRate,
      int totalRevenue) {
    this.date = date;
    this.deliveredOrders = deliveredOrders;
    this.totalBoxes = totalBoxes;
    this.totalDailyLimit = totalDailyLimit;
    this.fillRate = fillRate;
    this.totalRevenue = totalRevenue;
  }

  public String getDate() { return date; }
  public int getDeliveredOrders() { return deliveredOrders; }
  public int getTotalBoxes() { return totalBoxes; }
  public int getTotalDailyLimit() { return totalDailyLimit; }
  public int getFillRate() { return fillRate; }
  public int getTotalRevenue() { return totalRevenue; }
}
