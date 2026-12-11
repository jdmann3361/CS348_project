package com.cs348.project.dto;

import java.util.List;

public class ReservationRequest {
    private Integer id;
    private Integer userId;
    private String checkoutDate;
    private String returnDate;
    private String status;
    private String purpose;
    private List<ItemSelection> items;

    public static class ItemSelection {
        private Integer equipmentId;
        private Integer quantity;

        public Integer getEquipmentId() { return equipmentId; }
        public void setEquipmentId(Integer equipmentId) { this.equipmentId = equipmentId; }
        public Integer getQuantity() { return quantity; }
        public void setQuantity(Integer quantity) { this.quantity = quantity; }
    }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }
    public Integer getUserId() { return userId; }
    public void setUserId(Integer userId) { this.userId = userId; }
    public String getCheckoutDate() { return checkoutDate; }
    public void setCheckoutDate(String checkoutDate) { this.checkoutDate = checkoutDate; }
    public String getReturnDate() { return returnDate; }
    public void setReturnDate(String returnDate) { this.returnDate = returnDate; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getPurpose() { return purpose; }
    public void setPurpose(String purpose) { this.purpose = purpose; }
    public List<ItemSelection> getItems() { return items; }
    public void setItems(List<ItemSelection> items) { this.items = items; }
}