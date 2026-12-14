package com.overcode250204.identityservice.service.impl;

import com.overcode250204.identityservice.entity.User;
import com.overcode250204.identityservice.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class MfaSecretEncryptionMigration implements ApplicationRunner {
    private static final int BATCH_SIZE = 200;

    private final UserRepository userRepository;
    private final MfaSecretCrypto secretCrypto;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int migrated = 0;
        while (true) {
            List<User> legacyUsers = userRepository.findLegacyMfaSecrets(PageRequest.of(0, BATCH_SIZE));
            if (legacyUsers.isEmpty()) break;
            for (User user : legacyUsers) {
                user.setMfaSecret(secretCrypto.encrypt(secretCrypto.decrypt(user.getMfaSecret())));
            }
            userRepository.saveAllAndFlush(legacyUsers);
            migrated += legacyUsers.size();
        }
        if (migrated > 0) log.info("Encrypted {} legacy MFA secrets", migrated);
    }
}
