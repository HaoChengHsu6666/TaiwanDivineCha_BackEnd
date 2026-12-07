package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.dto.AddToCartRequest;
import com.chrishsu.taiwanDivineCha.dto.CartDto;
import com.chrishsu.taiwanDivineCha.dto.UpdateCartItemRequest;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.service.CartService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/cart")
public class CartController {

    @Autowired
    private CartService cartService;

    @PostMapping("/items")
    public ResponseEntity<Void> addItemToCart(@AuthenticationPrincipal User user, @RequestBody @Valid AddToCartRequest addToCartRequest) {
        cartService.addToCart(user, addToCartRequest);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PutMapping("/items")
    public ResponseEntity<Void> updateCartItemQuantity(@AuthenticationPrincipal User user, @RequestBody @Valid UpdateCartItemRequest updateCartItemRequest) {
        cartService.updateCartItem(user, updateCartItemRequest);
        return ResponseEntity.ok().build();
    }

    /** 從購物車移除某規格 (不在購物車內也回 204)。 */
    @DeleteMapping("/items/{variantId}")
    public ResponseEntity<Void> removeCartItem(@AuthenticationPrincipal User user, @PathVariable Long variantId) {
        cartService.removeCartItem(user, variantId);
        return ResponseEntity.noContent().build();
    }

    /**
     * 計價預覽 (公開)：訪客帶 items (localStorage 的購物車)，登入會員可省略 items 計算伺服器購物車。
     * 回傳商品明細、自動促銷、優惠碼 (不能用時附原因)、運費與應付金額，與下單時的計算完全相同。
     */
    @PostMapping("/preview")
    public com.chrishsu.taiwanDivineCha.dto.CartPreviewDto preview(@AuthenticationPrincipal User user,
            @RequestBody @Valid com.chrishsu.taiwanDivineCha.dto.CartPreviewRequest request) {
        return cartService.preview(user, request);
    }

    /** 登入後把訪客購物車併入會員購物車 (數量相加、以庫存為上限)，回傳合併後的購物車與提示。 */
    @PostMapping("/merge")
    public com.chrishsu.taiwanDivineCha.dto.CartMergeResultDto merge(@AuthenticationPrincipal User user,
            @RequestBody @Valid com.chrishsu.taiwanDivineCha.dto.CartMergeRequest request) {
        return cartService.merge(user, request);
    }

    @GetMapping
    public ResponseEntity<CartDto> getCart(@AuthenticationPrincipal User user) {
        CartDto cartDto = cartService.getCart(user);
        return ResponseEntity.ok(cartDto);
    }
}