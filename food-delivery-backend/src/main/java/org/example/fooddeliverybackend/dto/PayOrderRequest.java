package org.example.fooddeliverybackend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.example.fooddeliverybackend.entity.PaymentMode;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayOrderRequest {

    private PaymentMode simulate;
    private String idempotencyKey;
}
