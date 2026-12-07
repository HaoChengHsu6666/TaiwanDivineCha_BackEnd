package com.chrishsu.taiwanDivineCha.service;

import com.chrishsu.taiwanDivineCha.dto.AddToCartRequest;
import com.chrishsu.taiwanDivineCha.dto.CartDto;
import com.chrishsu.taiwanDivineCha.dto.UpdateCartItemRequest;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.model.Cart;

public interface CartService {
    Cart getOrCreateCart(User user);
    void addToCart(User user, AddToCartRequest addToCartRequest);
    void updateCartItem(User user, UpdateCartItemRequest updateCartItemRequest);
    void removeCartItem(User user, Long variantId);
    CartDto getCart(User user);

    /** 計價預覽：request.items 有值時計算這些商品 (訪客)，否則計算 user 的購物車 (user 為 null → 400)。 */
    com.chrishsu.taiwanDivineCha.dto.CartPreviewDto preview(User user, com.chrishsu.taiwanDivineCha.dto.CartPreviewRequest request);

    /** 把訪客購物車併入會員購物車 (數量相加，以庫存為上限)，回傳合併後的購物車與提示。 */
    com.chrishsu.taiwanDivineCha.dto.CartMergeResultDto merge(User user, com.chrishsu.taiwanDivineCha.dto.CartMergeRequest request);
}