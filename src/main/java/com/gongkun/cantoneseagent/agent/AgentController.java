package com.gongkun.cantoneseagent.agent;

import com.gongkun.cantoneseagent.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/agent")
public class AgentController {

    private final AgentService agentService;

    public AgentController(AgentService agentService) {
        this.agentService = agentService;
    }

    @PostMapping("/chat")
    public AgentService.ChatResponse chat(@Valid @RequestBody ChatRequest request) {
        return agentService.chat(
                AuthContext.userId(),
                new AgentService.ChatCommand(request.conversationId(), request.message()));
    }

    @PostMapping("/confirm")
    public AgentService.ConfirmResponse confirm(@Valid @RequestBody ConfirmRequest request) {
        return agentService.confirm(AuthContext.userId(), request.confirmationId());
    }

    @GetMapping("/conversations")
    public List<Map<String, Object>> conversations() {
        return agentService.conversations(AuthContext.userId());
    }

    @GetMapping("/conversations/{id}")
    public AgentService.ConversationDetail conversation(@PathVariable String id) {
        return agentService.conversation(AuthContext.userId(), id);
    }

    public record ChatRequest(
            @Size(max = 36) String conversationId,
            @NotBlank @Size(max = 4000) String message) {
    }

    public record ConfirmRequest(
            @NotBlank @Size(max = 36) String confirmationId) {
    }
}
