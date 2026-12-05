package com.chrishsu.taiwanDivineCha.payment;

import com.chrishsu.taiwanDivineCha.payment.ecpay.EcpayProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(EcpayProperties.class)
public class PaymentConfig {
}
