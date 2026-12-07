package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * One cart line and the quantity it should have. Used by PUT /user/shoppingCart/item.
 */
@Data
public class ShoppingCartItemDTO implements Serializable {

    /** Set either dishId or setmealId, not both. */
    private Long dishId;
    private Long setmealId;

    /** Dish options separated by commas, as the menu lists them, for example "Mild,No Garlic". */
    private String dishFlavor;

    /** How many the cart should hold: 0 to 20. 0 removes the line. */
    private Integer number;
}
