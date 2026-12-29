import { useEffect, useState } from "react";
import {
  changeOrderQuantity,
  confirmOrder,
  createOrder,
  deliverOrder,
  fetchDailyReport,
  fetchHealth,
  fetchMenuItems,
  fetchOrderDetail,
  fetchOrders,
} from "./api/ordersApi";

const INITIAL_FORM = {
  menuItemId: "1",
  companyName: "",
  deliveryDate: "2026-12-18",
  quantity: "10",
};

const STATUS_LABELS = {
  PENDING: "Chờ xác nhận",
  CONFIRMED: "Đã xác nhận",
  DELIVERED: "Đã giao",
  CANCELLED: "Đã huỷ",
};

const money = (value) => `${Number(value || 0).toLocaleString("vi-VN")} VND`;

export default function App() {
  const [today, setToday] = useState("...");
  const [menuItems, setMenuItems] = useState([]);
  const [orders, setOrders] = useState([]);
  const [form, setForm] = useState(INITIAL_FORM);
  const [filters, setFilters] = useState({ status: "", date: "" });
  const [banner, setBanner] = useState(null);
  const [selectedDetail, setSelectedDetail] = useState(null);
  const [quantityTarget, setQuantityTarget] = useState(null);
  const [newQuantityInput, setNewQuantityInput] = useState("");
  const [deliverTarget, setDeliverTarget] = useState(null);
  const [lateMinutesInput, setLateMinutesInput] = useState("0");
  const [reportDate, setReportDate] = useState("");
  const [dailyReport, setDailyReport] = useState(null);

  async function loadReport(targetDate) {
    if (!targetDate) return;
    try {
      const data = await fetchDailyReport(targetDate);
      setDailyReport(data);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function refreshList(nextFilters = filters) {
    try {
      const [healthData, ordersData] = await Promise.all([fetchHealth(), fetchOrders(nextFilters)]);
      setToday(healthData.today);
      setOrders(ordersData.orders);
      return healthData.today;
    } catch (err) {
      setBanner({ type: "err", text: err.message });
      return null;
    }
  }

  useEffect(() => {
    refreshList().then((sysToday) => {
      if (sysToday) {
        setReportDate(sysToday);
        loadReport(sysToday);
      }
    });
    fetchMenuItems()
      .then((data) => setMenuItems(data.menuItems))
      .catch((err) => setBanner({ type: "err", text: err.message }));
  }, []);

  async function handleCreate(event) {
    event.preventDefault();
    try {
      const data = await createOrder({ ...form, menuItemId: Number(form.menuItemId), quantity: Number(form.quantity) });
      setBanner({ type: "ok", text: `Đã tạo đơn #${data.order.id}` });
      setForm(INITIAL_FORM);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleConfirm(orderId) {
    try {
      await confirmOrder(orderId);
      setBanner({ type: "ok", text: `Đã xác nhận đơn #${orderId}` });
      await refreshList();
      if (selectedDetail?.order?.id === orderId) {
        const detail = await fetchOrderDetail(orderId);
        setSelectedDetail(detail);
      }
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleViewHistory(orderId) {
    try {
      const detail = await fetchOrderDetail(orderId);
      setSelectedDetail(detail);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function openIncreaseForm(order) {
    setDeliverTarget(null);
    setQuantityTarget(order);
    setNewQuantityInput(String(order.quantity + 5));
  }

  async function handleIncreaseSubmit(event) {
    event.preventDefault();
    if (!quantityTarget) return;
    try {
      const data = await changeOrderQuantity(quantityTarget.id, Number(newQuantityInput));
      setBanner({
        type: "ok",
        text: `Đã tăng suất đơn #${quantityTarget.id} lên ${data.order.quantity} suất (phí lần này: ${money(data.fee)})`,
      });
      setSelectedDetail({ order: data.order, history: data.history });
      setQuantityTarget(null);
      setNewQuantityInput("");
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function openDeliverForm(order) {
    setQuantityTarget(null);
    setDeliverTarget(order);
    setLateMinutesInput("0");
  }

  async function handleDeliverSubmit(event) {
    event.preventDefault();
    if (!deliverTarget) return;
    try {
      const data = await deliverOrder(deliverTarget.id, lateMinutesInput);
      const delivered = data.order;
      setBanner({
        type: "ok",
        text: `Đã giao đơn #${delivered.id} · Phí DV: ${money(delivered.serviceFee)} · VAT: ${money(delivered.vatAmount)} · Tổng: ${money(delivered.totalAmount)}`,
      });
      setDeliverTarget(null);
      setLateMinutesInput("0");
      await refreshList();
      if (selectedDetail?.order?.id === delivered.id) {
        const detail = await fetchOrderDetail(delivered.id);
        setSelectedDetail(detail);
      }
      if (reportDate === delivered.deliveryDate) {
        await loadReport(reportDate);
      }
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleReportSubmit(event) {
    event.preventDefault();
    await loadReport(reportDate);
  }

  function changeFilter(field, value) {
    const next = { ...filters, [field]: value };
    setFilters(next);
    refreshList(next);
  }

  return (
    <div>
      <h1>CateringBox</h1>
      <div className="meta">Đặt suất ăn cho công ty · Ngày hệ thống: {today}</div>

      {banner && <div className={`banner ${banner.type}`}>{banner.text}</div>}

      <div className="card">
        <h3>Tạo đơn suất ăn</h3>
        <form className="form-grid" onSubmit={handleCreate}>
          <select value={form.menuItemId} onChange={(e) => setForm({ ...form, menuItemId: e.target.value })}>
            {menuItems.map((item) => (
              <option key={item.id} value={item.id}>
                {item.name} ({money(item.unitPrice)}/suất, {item.dailyLimit} suất/ngày)
              </option>
            ))}
          </select>
          <input
            placeholder="Tên công ty"
            value={form.companyName}
            onChange={(e) => setForm({ ...form, companyName: e.target.value })}
          />
          <span />
          <label>
            Ngày giao <input type="date" value={form.deliveryDate} onChange={(e) => setForm({ ...form, deliveryDate: e.target.value })} />
          </label>
          <label>
            Số suất <input type="number" min="5" value={form.quantity} onChange={(e) => setForm({ ...form, quantity: e.target.value })} />
          </label>
          <button type="submit">Tạo đơn</button>
        </form>
      </div>

      {quantityTarget && (
        <div className="card">
          <h3>Tăng suất cho đơn #{quantityTarget.id} — {quantityTarget.companyName}</h3>
          <div className="meta">
            Món: {quantityTarget.menuItem?.name} · Ngày giao: {quantityTarget.deliveryDate} · Hiện tại: {quantityTarget.quantity} suất (đã tăng {quantityTarget.modifyCount}/2 lần)
          </div>
          <form className="inline-form" onSubmit={handleIncreaseSubmit}>
            <label>
              Số suất mới{" "}
              <input
                type="number"
                value={newQuantityInput}
                onChange={(e) => setNewQuantityInput(e.target.value)}
              />
            </label>
            <button type="submit">Lưu tăng suất</button>
            <button type="button" className="secondary" onClick={() => setQuantityTarget(null)}>
              Đóng
            </button>
          </form>
        </div>
      )}

      {deliverTarget && (
        <div className="card">
          <h3>Giao đơn #{deliverTarget.id} — {deliverTarget.companyName}</h3>
          <div className="meta">
            Món: {deliverTarget.menuItem?.name} · Ngày giao: {deliverTarget.deliveryDate} · Tạm tính: {money(deliverTarget.baseAmount + deliverTarget.addedAmount)}
          </div>
          <form className="inline-form" onSubmit={handleDeliverSubmit}>
            <label>
              Số phút giao trễ{" "}
              <input
                type="number"
                min="0"
                value={lateMinutesInput}
                onChange={(e) => setLateMinutesInput(e.target.value)}
              />
            </label>
            <button type="submit">Xác nhận giao đơn</button>
            <button type="button" className="secondary" onClick={() => setDeliverTarget(null)}>
              Đóng
            </button>
          </form>
        </div>
      )}

      {selectedDetail && (
        <div className="card">
          <div className="panel-header">
            <h3>Chi tiết & Lịch sử tăng suất — Đơn #{selectedDetail.order.id} ({selectedDetail.order.companyName})</h3>
            <button type="button" className="secondary" onClick={() => setSelectedDetail(null)}>
              Đóng
            </button>
          </div>
          <div className="meta">
            Món: {selectedDetail.order.menuItem?.name} · Số suất hiện tại: {selectedDetail.order.quantity} · Số lần tăng: {selectedDetail.order.modifyCount}/2 · Tổng phí tăng suất: {money(selectedDetail.order.addedAmount)}
            {selectedDetail.order.status === "DELIVERED" && (
              <>
                {" "}· Trễ: {selectedDetail.order.lateMinutes} phút · Phí DV: {money(selectedDetail.order.serviceFee)} · VAT: {money(selectedDetail.order.vatAmount)} · Tổng: {money(selectedDetail.order.totalAmount)}
              </>
            )}
          </div>
          {selectedDetail.history.length === 0 ? (
            <div>Chưa có bản ghi lịch sử tăng suất.</div>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Lần</th><th>Suất cũ</th><th>Suất mới</th><th>Suất thêm</th><th>Phí tăng suất</th><th>Ngày thực hiện</th>
                </tr>
              </thead>
              <tbody>
                {selectedDetail.history.map((item, idx) => (
                  <tr key={item.id}>
                    <td>{idx + 1}</td>
                    <td>{item.oldQuantity}</td>
                    <td>{item.newQuantity}</td>
                    <td>+{item.addedBoxes}</td>
                    <td>{money(item.fee)}</td>
                    <td>{item.changedDate}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      )}

      <div className="card">
        <div className="filter-row">
          <select value={filters.status} onChange={(e) => changeFilter("status", e.target.value)}>
            <option value="">Tất cả trạng thái</option>
            {Object.entries(STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>{label}</option>
            ))}
          </select>
          <label>
            Ngày giao{" "}
            <input
              type="date"
              value={filters.date}
              onChange={(e) => changeFilter("date", e.target.value)}
            />
          </label>
          {filters.date && (
            <button type="button" className="secondary" onClick={() => changeFilter("date", "")}>
              Xoá ngày
            </button>
          )}
        </div>
        <table>
          <thead>
            <tr>
              <th>ID</th><th>Món</th><th>Công ty</th><th>Ngày giao</th><th>Số suất</th><th>Tạm tính / Tổng tiền</th><th>Trạng thái</th><th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {orders.map((order) => (
              <tr key={order.id}>
                <td>{order.id}</td>
                <td>{order.menuItem?.name}</td>
                <td>{order.companyName}</td>
                <td>{order.deliveryDate}</td>
                <td>{order.quantity}</td>
                <td>
                  <div>{money(order.baseAmount + order.addedAmount)}</div>
                  {order.status === "DELIVERED" && (
                    <div className="sub-text">
                      Tổng: {money(order.totalAmount)} (DV {money(order.serviceFee)}, VAT {money(order.vatAmount)})
                    </div>
                  )}
                </td>
                <td>{STATUS_LABELS[order.status] || order.status}</td>
                <td className="actions-cell">
                  {order.status === "PENDING" && (
                    <button type="button" onClick={() => handleConfirm(order.id)}>
                      Xác nhận
                    </button>
                  )}
                  {(order.status === "PENDING" || order.status === "CONFIRMED") && (
                    <button type="button" className="secondary" onClick={() => openIncreaseForm(order)}>
                      Tăng suất
                    </button>
                  )}
                  {order.status === "CONFIRMED" && (
                    <button type="button" onClick={() => openDeliverForm(order)}>
                      Giao đơn
                    </button>
                  )}
                  <button type="button" className="secondary" onClick={() => handleViewHistory(order.id)}>
                    Lịch sử
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="card">
        <h3>Báo cáo theo ngày giao</h3>
        <form className="inline-form" onSubmit={handleReportSubmit}>
          <label>
            Ngày báo cáo{" "}
            <input
              type="date"
              value={reportDate}
              onChange={(e) => setReportDate(e.target.value)}
            />
          </label>
          <button type="submit">Xem báo cáo</button>
        </form>
        {dailyReport && (
          <div className="report-grid">
            <div className="stat-box">
              <div className="stat-label">Số đơn đã giao ({dailyReport.date})</div>
              <div className="stat-value">{dailyReport.deliveredOrders}</div>
            </div>
            <div className="stat-box">
              <div className="stat-label">Tổng số suất đã giao</div>
              <div className="stat-value">
                {dailyReport.totalBoxes} / {dailyReport.totalDailyLimit}
              </div>
            </div>
            <div className="stat-box">
              <div className="stat-label">Tỷ lệ lấp đầy</div>
              <div className="stat-value">{dailyReport.fillRate}%</div>
            </div>
            <div className="stat-box">
              <div className="stat-label">Tổng doanh thu</div>
              <div className="stat-value">{money(dailyReport.totalRevenue)}</div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
