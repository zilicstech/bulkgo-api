package com.bulkorder.api.seed;

import com.bulkorder.api.store.PlatformStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataSeed implements ApplicationRunner {
    private final PlatformStore store;
    private final PasswordEncoder passwords;
    private final String adminEmail;
    private final String adminPassword;

    public DataSeed(
            PlatformStore store,
            PasswordEncoder passwords,
            @Value("${portal.admin.email:${portal.admin.username}}") String adminEmail,
            @Value("${portal.admin.password}") String adminPassword) {
        this.store = store;
        this.passwords = passwords;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!store.userExists(adminEmail)) {
            store.insertUser(null, null, adminEmail, passwords.encode(adminPassword), "SUPER_ADMIN");
        }
    }
}
