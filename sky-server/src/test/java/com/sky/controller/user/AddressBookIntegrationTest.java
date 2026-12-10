package com.sky.controller.user;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.constant.JwtClaimsConstant;
import com.sky.constant.MessageConstant;
import com.sky.properties.JwtProperties;
import com.sky.support.MySqlIntegrationTest;
import com.sky.utils.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Customers can read and change only their own addresses, through the real controller and MySQL. */
class AddressBookIntegrationTest extends MySqlIntegrationTest {

    private static final long OWNER = 900_301L;
    private static final long OTHER = 900_302L;

    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtProperties jwtProperties;

    @Test
    void anotherCustomerCannotReadChangeOrDeleteTheAddress() {
        long address = insertAddress(OWNER, "1 Main St", 0);
        long othersDefault = insertAddress(OTHER, "9 Elm St", 1);

        assertNotFound(call(OTHER, HttpMethod.GET, "/user/addressBook/" + address, null));
        assertNotFound(call(OTHER, HttpMethod.PUT, "/user/addressBook", "{\"id\":" + address + ",\"detail\":\"Changed\"}"));
        assertNotFound(call(OTHER, HttpMethod.PUT, "/user/addressBook/default", "{\"id\":" + address + "}"));
        assertNotFound(call(OTHER, HttpMethod.DELETE, "/user/addressBook?id=" + address, null));

        assertEquals("1 Main St", detail(address));
        assertEquals(0, isDefault(address));
        assertEquals(OWNER, jdbcTemplate.queryForObject("select user_id from address_book where id = ?", Long.class, address));
        assertEquals(1, isDefault(othersDefault), "the refused default change left the caller's own default alone");
    }

    @Test
    void theOwnerCanReadChangeAndDeleteTheirAddress() {
        long address = insertAddress(OWNER, "1 Main St", 0);
        String change = "{\"id\":" + address + ",\"detail\":\"2 Main St\"}";

        JSONObject read = call(OWNER, HttpMethod.GET, "/user/addressBook/" + address, null);
        assertEquals(1, read.getIntValue("code"));
        assertEquals("1 Main St", read.getJSONObject("data").getString("detail"));

        assertEquals(1, call(OWNER, HttpMethod.PUT, "/user/addressBook", change).getIntValue("code"));
        assertEquals("2 Main St", detail(address));
        assertEquals(1, call(OWNER, HttpMethod.PUT, "/user/addressBook", change).getIntValue("code"),
                "saving the same values again still succeeds");

        assertEquals(1, call(OWNER, HttpMethod.PUT, "/user/addressBook/default", "{\"id\":" + address + "}").getIntValue("code"));
        assertEquals(1, isDefault(address));

        assertEquals(1, call(OWNER, HttpMethod.DELETE, "/user/addressBook?id=" + address, null).getIntValue("code"));
        assertEquals(0, jdbcTemplate.queryForObject("select count(*) from address_book where id = ?", Integer.class, address));
    }

    private JSONObject call(long userId, HttpMethod method, String path, String json) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.USER_ID, userId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(jwtProperties.getUserTokenName(),
                JwtUtil.createJWT(jwtProperties.getUserSecretKey(), jwtProperties.getUserTtl(), claims));

        ResponseEntity<String> response = rest.exchange(path, method, new HttpEntity<>(json, headers), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode(), response.getBody());
        return JSON.parseObject(response.getBody());
    }

    private static void assertNotFound(JSONObject result) {
        assertEquals(0, result.getIntValue("code"), result.toJSONString());
        assertEquals(MessageConstant.ADDRESS_BOOK_NOT_FOUND, result.getString("msg"));
    }

    private long insertAddress(long userId, String detail, int isDefault) {
        jdbcTemplate.update("insert into address_book (user_id, consignee, phone, detail, is_default) values (?, ?, ?, ?, ?)",
                userId, "Alex", "4085550100", detail, isDefault);
        return jdbcTemplate.queryForObject("select max(id) from address_book where user_id = ?", Long.class, userId);
    }

    private String detail(long address) {
        return jdbcTemplate.queryForObject("select detail from address_book where id = ?", String.class, address);
    }

    private int isDefault(long address) {
        return jdbcTemplate.queryForObject("select is_default from address_book where id = ?", Integer.class, address);
    }
}
