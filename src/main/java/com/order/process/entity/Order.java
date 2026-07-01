package com.order.process.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Component;

@Data
@AllArgsConstructor
@NoArgsConstructor
//@Component
public class Order {

    private String orderId;
    private String productId;
    private int quantity;
    private double amount;
}
