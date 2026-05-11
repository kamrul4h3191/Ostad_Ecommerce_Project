package com.example.ecommerce.backend.cart.service.impl;

import com.example.ecommerce.backend.cart.dto.request.CartItemAddRequest;
import com.example.ecommerce.backend.cart.dto.response.CartResponse;
import com.example.ecommerce.backend.cart.entity.Cart;
import com.example.ecommerce.backend.cart.entity.CartItem;
import com.example.ecommerce.backend.cart.mapper.CartMapper;
import com.example.ecommerce.backend.cart.repository.CartRepository;
import com.example.ecommerce.backend.cart.service.CartService;
import com.example.ecommerce.backend.common.exception.ResourceConflictException;
import com.example.ecommerce.backend.inventory.entity.Inventory;
import com.example.ecommerce.backend.inventory.repository.InventoryRepository;
import com.example.ecommerce.backend.product.dto.response.ProductResponse;
import com.example.ecommerce.backend.product.entity.Product;
import com.example.ecommerce.backend.product.mapper.ProductMapper;
import com.example.ecommerce.backend.product.repository.ProductRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

import static java.util.stream.Collectors.toList;

/**
 * Implementation of {@link CartService} for managing user shopping carts.
 *
 * <p>Handles cart lookup, first-cart creation, product validation, inventory
 * availability checks, item quantity merging, persistence, and response
 * mapping. Inventory is checked before cart mutation, but it is not reserved by
 * cart operations.</p>
 *
 * @author Pial Kanti Samadder
 */
@Service
@RequiredArgsConstructor
public class CartServiceImpl implements CartService {
    private final CartRepository cartRepository;
    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final CartMapper cartMapper;
    private final ProductMapper productMapper;

    @Override
    @Transactional
    public CartResponse addItem(Long userId, CartItemAddRequest request) {
        Product product = productRepository.findById(request.productId())
                .orElseThrow(() -> new EntityNotFoundException("Product not found: " + request.productId()));

        if (!Boolean.TRUE.equals(product.getIsActive())) {
            throw new ResourceConflictException("Inactive product cannot be added to cart: " + request.productId());
        }

        Inventory inventory = inventoryRepository.findByProductId(request.productId())
                .orElseThrow(() -> new EntityNotFoundException("Inventory not found for product: " + request.productId()));

        Cart cart = cartRepository.findByUserId(userId)
                .orElseGet(() -> createCart(userId));

        Optional<CartItem> existingItem = findItemByProductId(cart, request.productId());
        int requestedCartQuantity = request.quantity() + existingItem
                .map(CartItem::getQuantity)
                .orElse(0);

        validateAvailableQuantity(inventory, requestedCartQuantity);

        if (existingItem.isPresent()) {
            CartItem cartItem = existingItem.get();
            cartItem.setQuantity(requestedCartQuantity);
        } else {
            cart.getItems().add(CartItem.builder()
                    .cart(cart)
                    .product(product)
                    .quantity(request.quantity())
                    .unitPrice(product.getPrice())
                    .build());
        }

        return cartMapper.toResponse(cartRepository.saveAndFlush(cart));
    }

    @Override
    @Transactional(readOnly = true)
    public CartResponse getCart(Long userId) {
        return cartRepository.findByUserId(userId)
                .map(cartMapper::toResponse)
                .orElseGet(() -> cartMapper.toEmptyResponse(userId));
    }

    @Override
    @Transactional
    public void clearCart(Long userId, Long cartId) {
        Cart cart = cartRepository.findById(cartId)
                .orElseThrow(() -> new EntityNotFoundException("Cart not found: " + cartId));

        if (!cart.getUserId().equals(userId)) {
            throw new ResourceConflictException("Cart does not belong to current user: " + cartId);
        }

        cart.getItems().clear();
        cartRepository.saveAndFlush(cart);
    }

    private Cart createCart(Long userId) {
        return Cart.builder()
                .userId(userId)
                .createdBy(userId)
                .modifiedBy(userId)
                .build();
    }

    private Optional<CartItem> findItemByProductId(Cart cart, Long productId) {
        return cart.getItems()
                .stream()
                .filter(item -> item.getProduct().getId().equals(productId))
                .findFirst();
    }

    private void validateAvailableQuantity(Inventory inventory, int requestedCartQuantity) {
        int availableQuantity = inventory.getTotalQuantity() - inventory.getReservedQuantity();
        if (requestedCartQuantity > availableQuantity) {
            throw new ResourceConflictException("Insufficient available inventory for product: "
                                                + inventory.getProduct().getId());
        }
    }

    //suggestion
    public List<ProductResponse> getSuggestions(Long userId) {
        Cart currentCart = cartRepository.findByUserId(userId)
                .orElseThrow(() -> new EntityNotFoundException("Cart not found"));

        Set<Long> productIdsInCart = currentCart.getItems().stream()
                .map(item -> item.getProduct().getId())
                .collect(Collectors.toSet());

        List<Product> sortedCartProducts = currentCart.getItems().stream()
                .map(CartItem::getProduct)
                .sorted(Comparator.comparing(Product::getPrice))
                .toList();

        List<Product> allCandidates = productRepository.findAllIsActiveTrue().stream()
                .filter(p -> !productIdsInCart.contains(p.getId()))
                .toList();

        List<Product> suggestions = new ArrayList<>();

        for (Product cartProduct : sortedCartProducts) {
            if (suggestions.size() >= 3) break;

            allCandidates.stream()
                    .filter(p -> p.getCategory().equals(cartProduct.getCategory()))
                    .filter(p -> Math.abs(p.getPrice() - cartProduct.getPrice()) <= 100)
                    .filter(p -> suggestions.stream().noneMatch(s -> s.getId().equals(p.getId()))) // Not already suggested
                    .min(Comparator.comparingInt(p -> calculateLevenshteinDistance(cartProduct.getName(), p.getName())))
                    .ifPresent(suggestions::add);
        }

        return suggestions.stream().map(productMapper::toResponse).toList();
    }

    private int calculateLevenshteinDistance(String s1, String s2) {
        int[] costs = new int[s2.length() + 1];
        for (int i = 0; i <= s1.length(); i++) {
            int lastValue = i;
            for (int j = 0; j <= s2.length(); j++) {
                if (i == 0) costs[j] = j;
                else if (j > 0) {
                    int newValue = costs[j - 1];
                    if (s1.charAt(i - 1) != s2.charAt(j - 1))
                        newValue = Math.min(Math.min(newValue, lastValue), costs[j]) + 1;
                    costs[j - 1] = lastValue;
                    lastValue = newValue;
                }
            }
            if (i > 0) costs[s2.length()] = lastValue;
        }
        return costs[s2.length()];
    }

}
