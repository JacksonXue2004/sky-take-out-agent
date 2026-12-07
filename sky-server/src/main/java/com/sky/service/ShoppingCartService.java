package com.sky.service;

import com.sky.dto.ShoppingCartDTO;
import com.sky.dto.ShoppingCartItemDTO;
import com.sky.entity.ShoppingCart;

import java.util.List;

public interface ShoppingCartService {

    void addShoppingCart(ShoppingCartDTO shoppingCartDTO);

    List<ShoppingCart> showShoppingCart();

    void cleanShoppingCart();

    void subShoppingCart(ShoppingCartDTO shoppingCartDTO);

    /** Sets the quantity of one cart line (0 removes it) and returns the whole cart afterwards. */
    List<ShoppingCart> setItemQuantity(ShoppingCartItemDTO shoppingCartItemDTO);
}
