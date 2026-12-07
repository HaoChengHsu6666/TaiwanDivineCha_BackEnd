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

import com.chrishsu.taiwanDivineCha.dto.CartLineRequest;
import com.chrishsu.taiwanDivineCha.dto.CartMergeRequest;
import com.chrishsu.taiwanDivineCha.dto.CartMergeResultDto;
import com.chrishsu.taiwanDivineCha.dto.CartPreviewDto;
import com.chrishsu.taiwanDivineCha.dto.CartPreviewRequest;
import com.chrishsu.taiwanDivineCha.pricing.PricingLine;
import com.chrishsu.taiwanDivineCha.pricing.PricingResult;
import com.chrishsu.taiwanDivineCha.pricing.PricingService;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 伺服器端購物車，以規格 (SKU) 為單位：同一購物車同一規格只有一列。
 * 單價一律取規格目前的售價 (結帳時 OrderServiceImpl 用同一個價格，所以結帳金額等於購物車金額)。
 * 這裡的庫存檢查只是提早提示；真正防止超賣的是結帳時的條件式扣庫存。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CartServiceImpl implements CartService {

    /** 購物車單一規格的數量上限 (與 AddToCartRequest 相同)。 */
    private static final int MAX_QUANTITY = 999;

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductVariantRepository variantRepository;
    private final PricingService pricingService;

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

    @Override
    @Transactional(readOnly = true)
    public CartPreviewDto preview(User user, CartPreviewRequest request) {
        List<PricingLine> lines;
        if (request.getItems() != null) {
            Map<Long, Integer> quantities = combine(request.getItems());
            Map<Long, ProductVariant> variants = loadVariants(quantities.keySet());
            lines = quantities.entrySet().stream()
                    .filter(e -> variants.containsKey(e.getKey())) // 已不存在的規格不列出 (前端據此清掉)
                    .map(e -> new PricingLine(variants.get(e.getKey()), e.getValue()))
                    .toList();
        } else if (user != null) {
            lines = cartRepository.findByUser(user)
                    .map(cart -> cart.getCartItems().stream()
                            .sorted(Comparator.comparing(CartItem::getCartItemId, Comparator.nullsLast(Comparator.naturalOrder())))
                            .map(item -> new PricingLine(item.getVariant(), item.getQuantity()))
                            .toList())
                    .orElse(List.of());
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "請提供購物車內容。");
        }

        PricingResult pricing = pricingService.price(lines, request.getCouponCode());
        CartPreviewDto dto = new CartPreviewDto();
        dto.setLines(lines.stream().map(line -> toDto(line.variant(), line.quantity())).toList());
        dto.setTotalQuantity(lines.stream().mapToInt(PricingLine::quantity).sum());
        dto.setItemsSubtotal(pricing.itemsSubtotal());
        if (pricing.promotion() != null) {
            dto.setPromotion(new CartPreviewDto.AppliedPromotion(pricing.promotion().getId(),
                    pricing.promotion().getName(), pricing.promotion().getDescription()));
        }
        dto.setPromotionDiscount(pricing.promotionDiscount());
        dto.setPromotionHint(pricing.promotionHint());
        if (pricing.coupon() != null) {
            dto.setCoupon(new CartPreviewDto.AppliedCoupon(pricing.coupon().getCode(), pricing.coupon().getDescription()));
        }
        dto.setCouponDiscount(pricing.couponDiscount());
        dto.setCouponError(pricing.couponError());
        dto.setShippingFee(pricing.shippingFee());
        dto.setFinalTotal(pricing.finalTotal());
        return dto;
    }

    @Override
    @Transactional
    public CartMergeResultDto merge(User user, CartMergeRequest request) {
        getOrCreateCart(user);
        // 鎖住購物車列：與同一會員同時進行的結帳 / 合併依序執行
        Cart cart = cartRepository.findByUserForUpdate(user).orElseThrow();
        Map<Long, Integer> guest = combine(request.getItems());
        Map<Long, ProductVariant> variants = loadVariants(guest.keySet());
        Map<Long, CartItem> existing = cart.getCartItems().stream()
                .collect(Collectors.toMap(item -> item.getVariant().getId(), Function.identity()));

        List<String> notices = new ArrayList<>();
        int merged = 0;
        int missing = 0;
        for (Map.Entry<Long, Integer> entry : guest.entrySet()) {
            ProductVariant variant = variants.get(entry.getKey());
            if (variant == null) {
                missing++;
                continue;
            }
            String name = InventoryService.displayName(variant);
            if (!variant.isPurchasable()) {
                notices.add("「" + name + "」已下架，未加入購物車。");
                continue;
            }
            CartItem item = existing.get(variant.getId());
            int already = item == null ? 0 : item.getQuantity();
            int wanted = Math.min(already + entry.getValue(), MAX_QUANTITY);
            int capped = Math.min(wanted, variant.getStock());
            if (capped <= already) {
                notices.add(variant.getStock() <= 0
                        ? "「" + name + "」已售完，未加入購物車。"
                        : "「" + name + "」庫存只剩 " + variant.getStock() + " 件，購物車內已有 " + already + " 件。");
                continue;
            }
            if (capped < wanted) {
                notices.add("「" + name + "」庫存只剩 " + variant.getStock() + " 件，數量已調整為 " + capped + " 件。");
            }
            if (item == null) {
                item = new CartItem();
                item.setCart(cart);
                item.setProduct(variant.getProduct());
                item.setVariant(variant);
                cart.getCartItems().add(item);
            }
            item.setQuantity(capped);
            cartItemRepository.save(item);
            merged++;
        }
        if (missing > 0) {
            notices.add("有 " + missing + " 項商品已不存在，未加入購物車。");
        }
        log.info("Merged guest cart into user {}: {} of {} lines", user.getUserId(), merged, guest.size());
        return new CartMergeResultDto(getCart(user), merged, notices);
    }

    /** 同一規格出現多次時數量相加 (以上限 999 為限)，保持原本順序。 */
    private static Map<Long, Integer> combine(List<CartLineRequest> lines) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (CartLineRequest line : lines) {
            quantities.merge(line.getVariantId(), line.getQuantity(), (a, b) -> Math.min(a + b, MAX_QUANTITY));
        }
        return quantities;
    }

    private Map<Long, ProductVariant> loadVariants(java.util.Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return variantRepository.findWithProductByIdIn(ids).stream()
                .collect(Collectors.toMap(ProductVariant::getId, Function.identity()));
    }

    private static CartItemDto toDto(CartItem cartItem) {
        return toDto(cartItem.getVariant(), cartItem.getQuantity());
    }

    private static CartItemDto toDto(ProductVariant variant, int quantity) {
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
        dto.setQuantity(quantity);
        dto.setSubtotal(variant.getPrice() * quantity);
        return dto;
    }

    private static String outOfStockMessage(ProductVariant variant) {
        String name = InventoryService.displayName(variant);
        return variant.getStock() > 0
                ? "「" + name + "」庫存不足，目前剩 " + variant.getStock() + " 件。"
                : "「" + name + "」已售完。";
    }
}
