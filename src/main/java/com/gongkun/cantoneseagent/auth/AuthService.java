package com.gongkun.cantoneseagent.auth;

import com.gongkun.cantoneseagent.common.ApiException;
import com.gongkun.cantoneseagent.config.AppProperties;
import com.gongkun.cantoneseagent.domain.User;
import com.gongkun.cantoneseagent.persistence.AuthMapper;
import com.gongkun.cantoneseagent.persistence.LearnerMapper;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;

@Service
public class AuthService {

    private final AuthMapper authMapper;
    private final LearnerMapper learnerMapper;
    private final AppProperties properties;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(AuthMapper authMapper, LearnerMapper learnerMapper, AppProperties properties) {
        this.authMapper = authMapper;
        this.learnerMapper = learnerMapper;
        this.properties = properties;
    }

    @Transactional
    public AuthResponse register(String username, String password, String displayName) {
        String normalized = normalizeUsername(username);
        if (authMapper.findByUsername(normalized) != null) {
            throw new ApiException(HttpStatus.CONFLICT, "USERNAME_EXISTS", "用户名已存在");
        }
        User user = new User();
        user.username = normalized;
        user.passwordHash = passwordEncoder.encode(password);
        user.displayName = displayName.trim();
        authMapper.insertUser(user);
        learnerMapper.insertProfile(user.id, "提升粤语日常交流与声调准确度", "入门", 20);
        return createSession(user);
    }

    @Transactional
    public AuthResponse login(String username, String password) {
        String normalized = normalizeUsername(username);
        User user = authMapper.findByUsername(normalized);
        if (user == null || !passwordEncoder.matches(password, user.passwordHash)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "用户名或密码错误");
        }
        authMapper.deleteExpiredSessions();
        return createSession(user);
    }

    public long authenticate(String token) {
        if (token == null || token.isBlank()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED", "请先登录");
        }
        Long userId = authMapper.findUserIdByToken(sha256(token.trim()));
        if (userId == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_SESSION", "登录状态已失效");
        }
        return userId;
    }

    public User requireUser(long userId) {
        User user = authMapper.findById(userId);
        if (user == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "用户不存在");
        }
        return user;
    }

    public boolean passwordMatches(String rawPassword, String hash) {
        return passwordEncoder.matches(rawPassword, hash);
    }

    public void logout(String rawToken) {
        if (rawToken != null && !rawToken.isBlank()) {
            authMapper.deleteSession(sha256(rawToken.trim()));
        }
    }

    public String encodePassword(String password) {
        return passwordEncoder.encode(password);
    }

    private AuthResponse createSession(User user) {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        LocalDateTime expiresAt = LocalDateTime.now().plusDays(properties.auth().sessionDays());
        authMapper.insertSession(sha256(token), user.id, expiresAt);
        return new AuthResponse(token, user.id, user.username, user.displayName, expiresAt);
    }

    private static String normalizeUsername(String username) {
        return username == null ? "" : username.trim().toLowerCase();
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    public record AuthResponse(
            String token,
            long userId,
            String username,
            String displayName,
            LocalDateTime expiresAt) {
    }
}
