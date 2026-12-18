package com.ld.cardealer.bootstrap.api;

import com.ld.cardealer.common.ApiResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/demo")
@Profile("demo")
public class DemoInfoController {

    @GetMapping("/info")
    public ApiResponse<Map<String, String>> info() {
        return ApiResponse.ok(Map.of(
                "name", "LD Car Dealer ERP Demo",
                "scope", "purchase inbound -> vehicle lock -> sales order -> cashier review -> delivery"
        ));
    }
}
