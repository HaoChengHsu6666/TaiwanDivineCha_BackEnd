package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.dto.AddToCartRequest;
import com.chrishsu.taiwanDivineCha.dto.CartDto;
import com.chrishsu.taiwanDivineCha.dto.CartItemDto;
import com.chrishsu.taiwanDivineCha.dto.UpdateCartItemRequest;
import com.chrishsu.taiwanDivineCha.model.Cart;
import com.chrishsu.taiwanDivineCha.model.CartItem;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.model.ProductVariant;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.CartItemRepository;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.service.CartService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;

/**
 * 伺服器端購物車，以規格 (SKU) 為單位：同一購物車同一規格只有一列。
 * 單價一律取規格目前的售價 (結帳時 OrderServiceImpl 用同一個價格，所以結帳金額等於購物車金額)。
 * 這裡的庫存檢查只是提早提示；真正防止超賣的是結帳時的條件式扣庫存。
 */
@Service
@RequiredArgsConstructor
public class CartServiceImpl implements CartService {

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductVariantRepository variantRepository;

    @Override
    @Transactional
    public Cart getOrCreateCart(User user) {
        return cartRepository.findByUser(user)
                .orElseGet(() -> {
                    Cart newCart = new Cart();
                    newCart.setUser(user);
                    return cartRepository.save(newCart);
                });
    }

    @Override
    @Transactional
    public void addToCart(User user, AddToCartRequest request) {
        Cart cart = getOrCreateCart(user);
        // 下架的規格 / 商品視同不存在 (前台也看不到)
        ProductVariant variant = variantRepository.findWithProductById(request.getVariantId())
                .filter(ProductVariant::isPurchasable)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到此商品，可能已下架。"));

        CartItem cartItem = cartItemRepository.findByCartAndVariant(cart, variant).orElse(null);
        int alreadyInCart = cartItem == null ? 0 : cartItem.getQuantity();
        int newQuantity = alreadyInCart + request.getQuantity();
        if (variant.getStock() < newQuantity) {
            String prefix = alreadyInCart > 0 ? "購物車內已有 " + alreadyInCart + " 件，" : "";
            throw new ResponseStatusException(HttpStatus.CONFLICT, prefix + outOfStockMessage(variant));
        }

        if (cartItem == null) {
            cartItem = new CartItem();
            cartItem.setCart(cart);
            cartItem.setProduct(variant.getProduct());
            cartItem.setVariant(variant);
        }
        cartItem.setQuantity(newQuantity);
        cartItemRepository.save(cartItem);
    }

    @Override
    @Transactional
    public void updateCartItem(User user, UpdateCartItemRequest request) {
        Cart cart = getOrCreateCart(user);
        ProductVariant variant = variantRepository.findWithProductById(request.getVariantId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到此商品。"));
        CartItem cartItem = cartItemRepository.findByCartAndVariant(cart, variant)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "購物車內沒有此商品。"));

        int newQuantity = request.getQuantity();
        if (newQuantity == 0) {
            cart.getCartItems().remove(cartItem);
            cartItemRepository.delete(cartItem);
            return;
        }
        if (!variant.isPurchasable()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "此商品已下架，只能從購物車移除。");
        }
        if (variant.getStock() < newQuantity) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, outOfStockMessage(variant));
        }
        cartItem.setQuantity(newQuantity);
        cartItemRepository.save(cartItem);
    }

    @Override
    @Transactional
    public void removeCartItem(User user, Long variantId) {
        Cart cart = getOrCreateCart(user);
        cart.getCartItems().removeIf(item -> item.getVariant().getId().equals(variantId)); // orphanRemoval 刪除該列
    }

    @Override
    @Transactional
    public CartDto getCart(User user) {
        Cart cart = getOrCreateCart(user);
        List<CartItemDto> items = cart.getCartItems().stream()
                .sorted(Comparator.comparing(CartItem::getCartItemId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(CartServiceImpl::toDto)
                .toList();

        CartDto cartDto = new CartDto();
        cartDto.setCartId(cart.getCartId());
        cartDto.setUserId(user.getUserId());
        cartDto.setCartItems(items);
        cartDto.setTotalAmount(items.stream().mapToInt(CartItemDto::getSubtotal).sum());
        return cartDto;
    }

    private static CartItemDto toDto(CartItem cartItem) {
        ProductVariant variant = cartItem.getVariant();
        Product product = variant.getProduct();
        CartItemDto dto = new CartItemDto();
        dto.setProductId(product.getId());
        dto.setProductName(product.getName());
        dto.setImageUrl(product.getImageUrl());
        dto.setCategory(product.getCategory());
        dto.setVariantId(variant.getId());
        dto.setSku(variant.getSku());
        dto.setVariantType(variant.getType());
        dto.setVariantLabel(variant.getLabel());
        dto.setNetWeightGrams(variant.getNetWeightGrams());
        dto.setPrice(variant.getPrice());
        dto.setStock(variant.getStock());
        dto.setActive(variant.isPurchasable()); // 已下架的項目前端提示移除，結帳會被擋下
        dto.setQuantity(cartItem.getQuantity());
        dto.setSubtotal(variant.getPrice() * cartItem.getQuantity());
        return dto;
    }

    private static String outOfStockMessage(ProductVariant variant) {
        String name = InventoryService.displayName(variant);
        return variant.getStock() > 0
                ? "「" + name + "」庫存不足，目前剩 " + variant.getStock() + " 件。"
                : "「" + name + "」已售完。";
    }
}
