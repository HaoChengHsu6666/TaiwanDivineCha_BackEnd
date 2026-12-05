package com.chrishsu.taiwanDivineCha.payment;

import java.util.Map;

/**
 * 前往金流付款頁：前端以 &lt;form method="post" action=action&gt; 帶上 params 送出 (整頁導向)。
 * params 已含 CheckMacValue，前端不可修改。
 */
public record CheckoutForm(String action, Map<String, String> params) {
}
