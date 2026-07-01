package com.order.process.dto;


import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class OrderSummary {
    private String orderId;
    private InventoryResult inventory;
    private PaymentResult payment;
    private ShippingResult shipping;
    private List<String> errors = new ArrayList<>();
}
