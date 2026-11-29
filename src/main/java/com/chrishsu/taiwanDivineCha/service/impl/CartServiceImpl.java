package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.dto.AddToCartRequest;
import com.chrishsu.taiwanDivineCha.dto.CartDto;
import com.chrishsu.taiwanDivineCha.dto.CartItemDto;
import com.chrishsu.taiwanDivineCha.dto.UpdateCartItemRequest;
import com.chrishsu.taiwanDivineCha.model.Cart;
import com.chrishsu.taiwanDivineCha.model.CartItem;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.CartItemRepository;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.service.CartService;
import com.chrishsu.taiwanDivineCha.util.WeightPricing;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class CartServiceImpl implements CartService {

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private ProductRepository productRepository;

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
    public void addToCart(User user, AddToCartRequest addToCartRequest) {
        Cart cart = getOrCreateCart(user);
        // 下架商品視同不存在 (前台也查不到)
        Product product = productRepository.findByIdAndActiveTrue(addToCartRequest.getProductId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到此商品，可能已下架。"));
        if (!WeightPricing.isSupported(addToCartRequest.getWeight())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "重量規格不正確，請選擇一斤、半斤或四兩。");
        }

        if (product.getStock() < addToCartRequest.getQuantity()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, outOfStockMessage(product));
        }

        Optional<CartItem> existingCartItem = cartItemRepository.findByCartAndProductAndWeight(cart, product, addToCartRequest.getWeight());

        if (existingCartItem.isPresent()) {
            CartItem cartItem = existingCartItem.get();
            int newQuantity = cartItem.getQuantity() + addToCartRequest.getQuantity();
            if (product.getStock() < newQuantity) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "購物車內已有 " + cartItem.getQuantity() + " 件，" + outOfStockMessage(product));
            }
            cartItem.setQuantity(newQuantity);
            cartItemRepository.save(cartItem);
        } else {
            CartItem newCartItem = new CartItem();
            newCartItem.setCart(cart);
            newCartItem.setProduct(product);
            newCartItem.setQuantity(addToCartRequest.getQuantity());
            newCartItem.setWeight(addToCartRequest.getWeight());
            cartItemRepository.save(newCartItem);
        }
    }

    @Override
    @Transactional
    public void updateCartItem(User user, UpdateCartItemRequest updateCartItemRequest) {
        Cart cart = getOrCreateCart(user);
        Product product = productRepository.findById(updateCartItemRequest.getProductId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到此商品。"));

        Optional<CartItem> existingCartItem = cartItemRepository.findByCartAndProductAndWeight(cart, product, updateCartItemRequest.getWeight());

        if (existingCartItem.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "購物車內沒有此商品。");
        }

        CartItem cartItem = existingCartItem.get();
        int newQuantity = updateCartItemRequest.getQuantity();

        if (newQuantity == 0) {
            cartItemRepository.delete(cartItem);
        } else {
            if (!Boolean.TRUE.equals(product.getActive())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "此商品已下架，只能從購物車移除。");
            }
            if (product.getStock() < newQuantity) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, outOfStockMessage(product));
            }
            cartItem.setQuantity(newQuantity);
            cartItemRepository.save(cartItem);
        }
    }

    @Override
    @Transactional
    public void removeCartItem(User user, String productId, Integer weight) {
        Cart cart = getOrCreateCart(user);
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到此商品。"));

        cartItemRepository.deleteByCartAndProductAndWeight(cart, product, weight);
    }

    private static String outOfStockMessage(Product product) {
        return product.getStock() > 0
                ? "「" + product.getName() + "」庫存不足，目前剩 " + product.getStock() + " 件。"
                : "「" + product.getName() + "」已售完。";
    }

    @Override
    public CartDto getCart(User user) {
        Cart cart = getOrCreateCart(user);
        List<CartItem> cartItems = cart.getCartItems();

        List<CartItemDto> cartItemDtos = cartItems.stream().map(cartItem -> {
            Product product = cartItem.getProduct();
            CartItemDto dto = new CartItemDto();

            // 與訂單共用同一套重量換算，結帳金額才會與購物車一致
            int adjustedPrice = WeightPricing.unitPrice(product.getPrice(), cartItem.getWeight());

            dto.setProductId(product.getId());
            dto.setProductName(product.getName());
            dto.setImageUrl(product.getImageUrl());
            dto.setCategory(product.getCategory());
            dto.setPrice(adjustedPrice);
            dto.setStock(product.getStock());
            dto.setActive(Boolean.TRUE.equals(product.getActive())); // 已下架的項目前端提示移除，結帳會被擋下
            dto.setQuantity(cartItem.getQuantity());
            dto.setWeight(cartItem.getWeight());
            dto.setSubtotal(adjustedPrice * cartItem.getQuantity());
            return dto;
        }).collect(Collectors.toList());

        CartDto cartDto = new CartDto();
        cartDto.setCartId(cart.getCartId());
        cartDto.setUserId(user.getUserId());
        cartDto.setCartItems(cartItemDtos);
        cartDto.setTotalAmount(cartItemDtos.stream().mapToInt(CartItemDto::getSubtotal).sum());

        return cartDto;
    }
}