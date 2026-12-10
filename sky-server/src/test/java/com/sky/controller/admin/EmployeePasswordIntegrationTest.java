package com.sky.controller.admin;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.constant.JwtClaimsConstant;
import com.sky.constant.MessageConstant;
import com.sky.properties.JwtProperties;
import com.sky.support.MySqlIntegrationTest;
import com.sky.utils.JwtUtil;
import com.sky.utils.PasswordHasher;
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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The merchant portal's change-password call, through the admin token check, the controller and MySQL. */
class EmployeePasswordIntegrationTest extends MySqlIntegrationTest {

    private static final String EDIT_PASSWORD = "/admin/employee/editPassword";

    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtProperties jwtProperties;

    @Test
    void anEmployeeChangesTheirPasswordAndSignsInWithTheNewOne() {
        String username = "pw" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        long empId = insertEmployee(username, "oldpass1");

        JSONObject wrong = editPassword(empId, "notmine1", "newpass2");
        assertEquals(0, wrong.getIntValue("code"));
        assertEquals(MessageConstant.PASSWORD_ERROR, wrong.getString("msg"));

        assertEquals(1, editPassword(empId, "oldpass1", "newpass2").getIntValue("code"));

        assertEquals(1, login(username, "newpass2").getIntValue("code"));
        assertEquals(MessageConstant.PASSWORD_ERROR, login(username, "oldpass1").getString("msg"));
        assertEquals(empId, jdbcTemplate.queryForObject("select update_user from employee where id = ?", Long.class, empId),
                "the change is recorded as made by the employee");
    }

    @Test
    void changingAPasswordNeedsAnAdminToken() {
        ResponseEntity<String> response = rest.exchange(EDIT_PASSWORD, HttpMethod.PUT,
                new HttpEntity<>(body("oldpass1", "newpass2"), jsonHeaders()), String.class);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
    }

    private JSONObject editPassword(long empId, String oldPassword, String newPassword) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.EMP_ID, empId);
        HttpHeaders headers = jsonHeaders();
        headers.set(jwtProperties.getAdminTokenName(),
                JwtUtil.createJWT(jwtProperties.getAdminSecretKey(), jwtProperties.getAdminTtl(), claims));

        ResponseEntity<String> response = rest.exchange(EDIT_PASSWORD, HttpMethod.PUT,
                new HttpEntity<>(body(oldPassword, newPassword), headers), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode(), response.getBody());
        return JSON.parseObject(response.getBody());
    }

    private JSONObject login(String username, String password) {
        String credentials = "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
        ResponseEntity<String> response = rest.postForEntity("/admin/employee/login",
                new HttpEntity<>(credentials, jsonHeaders()), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode(), response.getBody());
        return JSON.parseObject(response.getBody());
    }

    private long insertEmployee(String username, String password) {
        jdbcTemplate.update("insert into employee (name, username, password, phone, sex, id_number, status,"
                        + " create_time, update_time, create_user, update_user)"
                        + " values (?, ?, ?, ?, ?, ?, 1, now(), now(), 1, 1)",
                "Password Test", username, PasswordHasher.hash(password), "4085550100", "1", "110101199001011234");
        return jdbcTemplate.queryForObject("select id from employee where username = ?", Long.class, username);
    }

    private static String body(String oldPassword, String newPassword) {
        return "{\"oldPassword\":\"" + oldPassword + "\",\"newPassword\":\"" + newPassword + "\"}";
    }

    private static HttpHeaders jsonHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }
}
