package com.ld.cardealer.infra.outbox;

import com.ld.cardealer.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/outbox")
public class OutboxController {

    private final OutboxDispatcher dispatcher;

    public OutboxController(OutboxDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @GetMapping("/dead-letters")
    public ApiResponse<List<Map<String, Object>>> deadLetters() {
        return ApiResponse.ok(dispatcher.listDeadLetters());
    }

    @PostMapping("/{id}/redeliver")
    public ApiResponse<Void> redeliver(@PathVariable long id) {
        dispatcher.redeliver(id);
        return ApiResponse.ok(null);
    }
}
