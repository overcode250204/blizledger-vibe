package com.overcode250204.identityservice;

import com.overcode250204.identityservice.testutil.JwtTestKeys;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
class IdentityServiceApplicationTests {
    @DynamicPropertySource
    static void jwtTestKeys(DynamicPropertyRegistry registry) {
        JwtTestKeys.registerIdentityServiceProperties(registry);
    }

    @Test
    void contextLoads() {
    }
}
