package com.sky.service.impl;

import com.alibaba.fastjson.JSON;
import com.sky.constant.MessageConstant;
import com.sky.constant.StatusConstant;
import com.sky.context.BaseContext;
import com.sky.dto.ShoppingCartDTO;
import com.sky.dto.ShoppingCartItemDTO;
import com.sky.entity.Dish;
import com.sky.entity.DishFlavor;
import com.sky.entity.Setmeal;
import com.sky.entity.ShoppingCart;
import com.sky.exception.ShoppingCartBusinessException;
import com.sky.mapper.DishFlavorMapper;
import com.sky.mapper.DishMapper;
import com.sky.mapper.SetmealMapper;
import com.sky.mapper.ShoppingCartMapper;
import com.sky.service.ShoppingCartService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.beans.beancontext.BeanContext;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.StringJoiner;

@Service
@Slf4j
public class ShoppingCartServiceImpl implements ShoppingCartService {

    /** The most one cart line may hold. Keep MessageConstant.CART_QUANTITY_INVALID in step. */
    static final int MAX_ITEM_QUANTITY = 20;

    @Autowired
    private ShoppingCartMapper shoppingCartMapper;
    @Autowired
    private DishMapper dishMapper;
    @Autowired
    private SetmealMapper setmealMapper;
    @Autowired
    private DishFlavorMapper dishFlavorMapper;

    public void addShoppingCart(ShoppingCartDTO shoppingCartDTO) {

        ShoppingCart shoppingCart = new ShoppingCart();
        BeanUtils.copyProperties(shoppingCartDTO,shoppingCart);
        Long userId = BaseContext.getCurrentId();
        shoppingCart.setUserId(userId);

        List<ShoppingCart> list = shoppingCartMapper.list(shoppingCart);


        if(list != null && list.size() > 0){
            ShoppingCart cart = list.get(0);
            cart.setNumber(cart.getNumber() + 1);//update shopping_cart set number = ? where id = ?
            shoppingCartMapper.updateNumberById(cart);
        }else {


            Long dishId = shoppingCartDTO.getDishId();
            if(dishId != null){

                Dish dish = dishMapper.getById(dishId);
                shoppingCart.setName(dish.getName());
                shoppingCart.setImage(dish.getImage());
                shoppingCart.setAmount(dish.getPrice());
            }else{

                Long setmealId = shoppingCartDTO.getSetmealId();
                Setmeal setmeal = setmealMapper.getById(setmealId);
                shoppingCart.setName(setmeal.getName());
                shoppingCart.setImage(setmeal.getImage());
                shoppingCart.setAmount(setmeal.getPrice());
            }
            shoppingCart.setNumber(1);
            shoppingCart.setCreateTime(LocalDateTime.now());
            shoppingCartMapper.insert(shoppingCart);
        }
    }

    public List<ShoppingCart> showShoppingCart() {

        Long userId = BaseContext.getCurrentId();
        ShoppingCart shoppingCart = ShoppingCart.builder()
                .userId(userId)
                .build();
        List<ShoppingCart> list = shoppingCartMapper.list(shoppingCart);
        return list;
    }

    public void cleanShoppingCart() {

        Long userId = BaseContext.getCurrentId();
        shoppingCartMapper.deleteByUserId(userId);
    }

    public void subShoppingCart(ShoppingCartDTO shoppingCartDTO) {
        ShoppingCart shoppingCart = new ShoppingCart();
        BeanUtils.copyProperties(shoppingCartDTO,shoppingCart);

        shoppingCart.setUserId(BaseContext.getCurrentId());

        List<ShoppingCart> list = shoppingCartMapper.list(shoppingCart);

        if(list != null && list.size() > 0){
            shoppingCart = list.get(0);

            Integer number = shoppingCart.getNumber();
            if(number == 1){

                shoppingCartMapper.deleteById(shoppingCart.getId());
            }else {

                shoppingCart.setNumber(shoppingCart.getNumber() - 1);
                shoppingCartMapper.updateNumberById(shoppingCart);
            }
        }
    }

    /**
     * Sets how many of one cart line the cart holds; 0 removes the line. A line is a dish with one
     * choice of options, or a combo.
     * <p>
     * addShoppingCart adds one more on every call, so a retried request adds a second one. Here the
     * request states the result, so sending it twice leaves the same cart. The AI assistant changes
     * the cart only through this method, because an agent may repeat a tool call after a timeout.
     */
    @Transactional
    public List<ShoppingCart> setItemQuantity(ShoppingCartItemDTO dto) {
        Integer number = dto.getNumber();
        if (number == null || number < 0 || number > MAX_ITEM_QUANTITY) {
            throw new ShoppingCartBusinessException(MessageConstant.CART_QUANTITY_INVALID);
        }
        boolean isDish = dto.getDishId() != null;
        if (isDish == (dto.getSetmealId() != null)) {
            throw new ShoppingCartBusinessException(MessageConstant.CART_ITEM_INVALID);
        }

        ShoppingCart line = new ShoppingCart();
        line.setUserId(BaseContext.getCurrentId());
        Integer status;
        if (isDish) {
            Dish dish = dishMapper.getById(dto.getDishId());
            line.setDishId(dto.getDishId());
            if (dish == null) {
                // Off the menu: the line can still be removed, by the options it was saved with.
                status = null;
                line.setDishFlavor(blankToNull(dto.getDishFlavor()));
            } else {
                status = dish.getStatus();
                line.setDishFlavor(canonicalOptions(dish.getId(), dto.getDishFlavor()));
                line.setName(dish.getName());
                line.setImage(dish.getImage());
                line.setAmount(dish.getPrice());
            }
        } else {
            Setmeal setmeal = setmealMapper.getById(dto.getSetmealId());
            line.setSetmealId(dto.getSetmealId());
            status = setmeal == null ? null : setmeal.getStatus();
            if (setmeal != null) {
                line.setName(setmeal.getName());
                line.setImage(setmeal.getImage());
                line.setAmount(setmeal.getPrice());
            }
        }
        if (number > 0 && !StatusConstant.ENABLE.equals(status)) {
            throw new ShoppingCartBusinessException(MessageConstant.CART_ITEM_UNAVAILABLE);
        }

        List<ShoppingCart> rows = shoppingCartMapper.listLine(line);
        // More than one row can only come from requests that raced each other. Keeping the first row
        // and deleting the rest makes the line hold exactly the requested number.
        for (int i = number == 0 ? 0 : 1; i < rows.size(); i++) {
            shoppingCartMapper.deleteById(rows.get(i).getId());
        }
        if (number > 0) {
            if (rows.isEmpty()) {
                line.setNumber(number);
                line.setCreateTime(LocalDateTime.now());
                shoppingCartMapper.insert(line);
            } else if (!number.equals(rows.get(0).getNumber())) {
                ShoppingCart row = rows.get(0);
                row.setNumber(number);
                shoppingCartMapper.updateNumberById(row);
            }
        }
        return showShoppingCart();
    }

    /**
     * Checks the requested options against the dish's option groups and writes them the way the menu
     * does, in the menu's group order: " no garlic, MILD " becomes "Mild,No Garlic". At most one
     * option per group. The same choice then always names the same cart line, however it was spelled.
     */
    private String canonicalOptions(Long dishId, String requested) {
        String options = blankToNull(requested);
        if (options == null) {
            return null;
        }
        List<DishFlavor> groups = new ArrayList<>(dishFlavorMapper.getByDishId(dishId));
        groups.sort(Comparator.comparing(DishFlavor::getId));
        String[] chosen = new String[groups.size()];
        for (String part : options.split(",")) {
            String option = part.trim();
            if (option.isEmpty()) {
                continue;
            }
            int group = -1;
            String match = null;
            for (int g = 0; g < groups.size() && match == null; g++) {
                for (String candidate : JSON.parseArray(groups.get(g).getValue(), String.class)) {
                    if (candidate.equalsIgnoreCase(option)) {
                        group = g;
                        match = candidate;
                        break;
                    }
                }
            }
            if (match == null) {
                throw new ShoppingCartBusinessException(MessageConstant.CART_OPTION_INVALID + option);
            }
            if (chosen[group] != null && !chosen[group].equals(match)) {
                throw new ShoppingCartBusinessException(MessageConstant.CART_OPTION_CONFLICT + groups.get(group).getName());
            }
            chosen[group] = match;
        }
        StringJoiner joined = new StringJoiner(",");
        for (String option : chosen) {
            if (option != null) {
                joined.add(option);
            }
        }
        return joined.length() == 0 ? null : joined.toString();
    }

    private static String blankToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }
}
