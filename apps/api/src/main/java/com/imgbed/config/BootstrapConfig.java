package com.imgbed.config;

import com.imgbed.domain.User;
import com.imgbed.repo.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class BootstrapConfig {

    private final AppProperties props;
    private final UserRepository users;
    private final PasswordEncoder encoder;

    /** Creates the first admin account on an empty database so the panel is reachable. */
    @Bean
    @ConditionalOnProperty(prefix = "app.bootstrap", name = "enabled", havingValue = "true", matchIfMissing = true)
    public ApplicationRunner bootstrapAdmin() {
        return args -> {
            if (users.count() > 0) {
                return;
            }
            User admin = new User();
            admin.setUsername(props.getBootstrap().getUsername());
            admin.setEmail(props.getBootstrap().getUsername() + "@local");
            admin.setNickname("管理员");
            admin.setPasswordHash(encoder.encode(props.getBootstrap().getPassword()));
            admin.setRole("SUPER_ADMIN");
            admin.setApiEnabled(true);
            admin.setQuotaBytes(10L * 1024 * 1024 * 1024);
            users.save(admin);
            log.warn("Bootstrap admin created: {} / {}  (change the password immediately)",
                    admin.getUsername(), props.getBootstrap().getPassword());
        };
    }
}
