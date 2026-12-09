package com.quickbite.notificationservice;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class NotificationController {

    @GetMapping("/api/notifications/ping")
    public Map<String, String> ping() {
        return Map.of("service", "notification-service", "status", "UP",
                "java", Runtime.version().toString());
    }
}
