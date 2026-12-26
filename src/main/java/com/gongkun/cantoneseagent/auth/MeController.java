package com.gongkun.cantoneseagent.auth;

import com.gongkun.cantoneseagent.domain.User;
import com.gongkun.cantoneseagent.security.AuthContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
public class MeController {

    private final AuthService authService;

    public MeController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping
    public UserView me() {
        User user = authService.requireUser(AuthContext.userId());
        return new UserView(user.id, user.username, user.displayName);
    }

    public record UserView(long id, String username, String displayName) {
    }
}
