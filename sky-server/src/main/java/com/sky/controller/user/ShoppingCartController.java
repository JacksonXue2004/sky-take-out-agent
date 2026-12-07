package com.sky.controller.user;

import com.sky.dto.ShoppingCartDTO;
import com.sky.dto.ShoppingCartItemDTO;
import com.sky.entity.ShoppingCart;
import com.sky.result.Result;
import com.sky.service.ShoppingCartService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/user/shoppingCart")
@Slf4j
@Api(tags = "Shopping Cart API")
public class ShoppingCartController {

    @Autowired
    private ShoppingCartService shoppingCartService;

    @PostMapping("/add")
    @ApiOperation("Add")
    public Result add(@RequestBody ShoppingCartDTO shoppingCartDTO){
        log.info("Application event: {}",shoppingCartDTO);
        shoppingCartService.addShoppingCart(shoppingCartDTO);
        return Result.success();
    }

    @GetMapping("/list")
    @ApiOperation("List")
    public Result<List<ShoppingCart>> list(){
        List<ShoppingCart> list = shoppingCartService.showShoppingCart();
        return Result.success(list);
    }

    @DeleteMapping("/clean")
    @ApiOperation("Clean")
    public Result clean(){
        shoppingCartService.cleanShoppingCart();
        return Result.success();
    }

    @PostMapping("/sub")
    @ApiOperation("Sub")
    public Result sub(@RequestBody ShoppingCartDTO shoppingCartDTO){
        log.info("Application event: {}", shoppingCartDTO);
        shoppingCartService.subShoppingCart(shoppingCartDTO);
        return Result.success();
    }

    /**
     * Sets the quantity of one line (0 removes it) and returns the whole cart. Repeating the request
     * leaves the same cart, so clients such as the AI assistant can retry it safely.
     */
    @PutMapping("/item")
    @ApiOperation("Set item quantity")
    public Result<List<ShoppingCart>> setItem(@RequestBody ShoppingCartItemDTO shoppingCartItemDTO){
        log.info("Application event: {}", shoppingCartItemDTO);
        return Result.success(shoppingCartService.setItemQuantity(shoppingCartItemDTO));
    }
}
