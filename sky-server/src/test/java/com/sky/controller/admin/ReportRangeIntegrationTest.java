package com.sky.controller.admin;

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
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/** The statistics endpoints answer a reversed or oversized date range with an error instead of looping. */
class ReportRangeIntegrationTest extends MySqlIntegrationTest {

    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private JwtProperties jwtProperties;

    @Test
    void aReversedRangeGetsAnErrorRightAway() {
        for (String report : new String[]{"turnoverStatistics", "userStatistics", "ordersStatistics", "top10"}) {
            JSONObject reply = assertTimeoutPreemptively(Duration.ofSeconds(10),
                    () -> get(report, "2026-12-10", "2026-12-01"), report + " must not hang");
            assertEquals(0, reply.getIntValue("code"), report);
            assertEquals(MessageConstant.REPORT_DATES_REVERSED, reply.getString("msg"), report);
        }
    }

    @Test
    void aRangeLongerThanAYearIsRefusedAndAWeekIsServed() {
        assertEquals(MessageConstant.REPORT_RANGE_TOO_LONG, get("ordersStatistics", "2024-01-01", "2026-12-01").getString("msg"));

        JSONObject week = get("turnoverStatistics", "2026-12-01", "2026-12-07");
        assertEquals(1, week.getIntValue("code"));
        assertEquals(7, week.getJSONObject("data").getString("dateList").split(",").length);
    }

    private JSONObject get(String report, String begin, String end) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.EMP_ID, 1L);
        HttpHeaders headers = new HttpHeaders();
        headers.set(jwtProperties.getAdminTokenName(),
                JwtUtil.createJWT(jwtProperties.getAdminSecretKey(), jwtProperties.getAdminTtl(), claims));
        ResponseEntity<String> response = rest.exchange("/admin/report/" + report + "?begin=" + begin + "&end=" + end,
                HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode(), response.getBody());
        return JSON.parseObject(response.getBody());
    }
}
