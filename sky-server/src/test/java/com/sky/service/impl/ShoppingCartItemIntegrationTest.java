package com.sky.service.impl;

import com.sky.constant.JwtClaimsConstant;
import com.sky.context.BaseContext;
import com.sky.dto.ShoppingCartItemDTO;
import com.sky.properties.JwtProperties;
import com.sky.service.ShoppingCartService;
import com.sky.support.MySqlIntegrationTest;
import com.sky.utils.JwtUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * PUT /user/shoppingCart/item against MySQL with the demo menu (docker/mysql/init/004), where
 * dish 101 (Kung Pao Chicken) has the option groups Spice Level and Dietary Preferences.
 */
class ShoppingCartItemIntegrationTest extends MySqlIntegrationTest {

    private static final long USER_ID = 900_201L;
    private static final long KUNG_PAO = 101L;

    @Autowired
    private ShoppingCartService shoppingCartService;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private JwtProperties jwtProperties;

    @AfterEach
    void emptyTheCart() {
        jdbcTemplate.update("delete from shopping_cart where user_id = ?", USER_ID);
        BaseContext.removeCurrentId();
    }

    @Test
    void settingTheSameQuantityTwiceLeavesOneLineWithThatQuantity() {
        BaseContext.setCurrentId(USER_ID);

        shoppingCartService.setItemQuantity(dish("no garlic, MILD", 2));
        shoppingCartService.setItemQuantity(dish("Mild,No Garlic", 2));

        List<Map<String, Object>> lines = lines();
        assertEquals(1, lines.size());
        assertEquals("Mild,No Garlic", lines.get(0).get("dish_flavor"));
        assertEquals(2, ((Number) lines.get(0).get("number")).intValue());
    }

    @Test
    void theSameDishWithoutOptionsIsALineOfItsOwn() {
        BaseContext.setCurrentId(USER_ID);
        shoppingCartService.setItemQuantity(dish("Mild", 1));

        shoppingCartService.setItemQuantity(dish(null, 3));

        assertEquals(2, lines().size(), "NULL options must not match the Mild line");
        shoppingCartService.setItemQuantity(dish(null, 0));
        List<Map<String, Object>> left = lines();
        assertEquals(1, left.size());
        assertEquals("Mild", left.get(0).get("dish_flavor"));
    }

    @Test
    void theEndpointSetsTheQuantityForTheSignedInCustomer() {
        // createJWT adds the expiry to the map it is given, so the map must be mutable.
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.USER_ID, USER_ID);
        HttpHeaders headers = new HttpHeaders();
        headers.set(jwtProperties.getUserTokenName(), JwtUtil.createJWT(jwtProperties.getUserSecretKey(), 60_000, claims));

        ResponseEntity<Map> response = rest.exchange("/user/shoppingCart/item", HttpMethod.PUT,
                new HttpEntity<>(dish("Extra Spicy", 4), headers), Map.class);

        assertEquals(200, response.getStatusCodeValue());
        assertEquals(1, response.getBody().get("code"));
        List<?> cart = (List<?>) response.getBody().get("data");
        assertEquals(1, cart.size());
        assertEquals(4, ((Map<?, ?>) cart.get(0)).get("number"));
        assertEquals(1, lines().size());
    }

    private List<Map<String, Object>> lines() {
        return jdbcTemplate.queryForList("select dish_flavor, number from shopping_cart where user_id = ? order by id", USER_ID);
    }

    private static ShoppingCartItemDTO dish(String options, int number) {
        ShoppingCartItemDTO request = new ShoppingCartItemDTO();
        request.setDishId(KUNG_PAO);
        request.setDishFlavor(options);
        request.setNumber(number);
        return request;
    }
}
