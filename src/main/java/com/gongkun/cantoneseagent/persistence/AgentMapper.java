package com.gongkun.cantoneseagent.persistence;

import com.gongkun.cantoneseagent.domain.AgentMessage;
import com.gongkun.cantoneseagent.domain.PendingAction;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public interface AgentMapper {

    @Insert("""
            INSERT INTO agent_conversation(id, user_id, title)
            VALUES(#{id}, #{userId}, #{title})
            """)
    int insertConversation(
            @Param("id") String id,
            @Param("userId") long userId,
            @Param("title") String title);

    @Select("""
            SELECT id, user_id, title, created_at, updated_at
            FROM agent_conversation WHERE id = #{id} AND user_id = #{userId}
            """)
    Map<String, Object> findConversation(
            @Param("id") String id,
            @Param("userId") long userId);

    @Update("""
            UPDATE agent_conversation
            SET updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id} AND user_id = #{userId}
            """)
    int touchConversation(@Param("id") String id, @Param("userId") long userId);

    @Select("""
            SELECT id, user_id, title, created_at, updated_at
            FROM agent_conversation WHERE user_id = #{userId}
            ORDER BY updated_at DESC, created_at DESC
            """)
    List<Map<String, Object>> findConversations(long userId);

    @Insert("""
            INSERT INTO agent_message(conversation_id, role, content)
            VALUES(#{conversationId}, #{role}, #{content})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertMessage(AgentMessage message);

    @Select("""
            SELECT id, conversation_id, role, content, created_at
            FROM agent_message
            WHERE conversation_id = #{conversationId}
            ORDER BY id DESC
            LIMIT #{limit}
            """)
    List<AgentMessage> findRecentMessagesDesc(
            @Param("conversationId") String conversationId,
            @Param("limit") int limit);

    @Insert("""
            INSERT INTO agent_tool_call(
                conversation_id, message_id, tool_name, arguments_json,
                result_json, status, duration_ms
            ) VALUES(
                #{conversationId}, #{messageId}, #{toolName}, #{argumentsJson},
                #{resultJson}, #{status}, #{durationMs}
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertToolCall(Map<String, Object> toolCall);

    @Select("""
            SELECT id, conversation_id, tool_name, arguments_json, result_json,
                   status, duration_ms, created_at
            FROM agent_tool_call
            WHERE conversation_id = #{conversationId}
            ORDER BY id DESC
            LIMIT #{limit}
            """)
    List<Map<String, Object>> findToolCalls(
            @Param("conversationId") String conversationId,
            @Param("limit") int limit);

    @Insert("""
            INSERT INTO pending_action(
                id, user_id, conversation_id, action_type, payload_json,
                status, expires_at
            ) VALUES(
                #{id}, #{userId}, #{conversationId}, #{actionType}, #{payloadJson},
                #{status}, #{expiresAt}
            )
            """)
    int insertPendingAction(PendingAction action);

    @Select("""
            SELECT id, user_id, conversation_id, action_type, payload_json, status,
                   result_json, created_at, expires_at, executed_at
            FROM pending_action
            WHERE id = #{id} AND user_id = #{userId}
            """)
    PendingAction findPendingAction(
            @Param("id") String id,
            @Param("userId") long userId);

    @Update("""
            UPDATE pending_action
            SET status = 'PROCESSING'
            WHERE id = #{id} AND user_id = #{userId}
              AND status = 'PENDING' AND expires_at > CURRENT_TIMESTAMP
            """)
    int claimPendingAction(
            @Param("id") String id,
            @Param("userId") long userId);

    @Update("""
            UPDATE pending_action
            SET status = 'EXECUTED', result_json = #{resultJson},
                executed_at = CURRENT_TIMESTAMP
            WHERE id = #{id} AND user_id = #{userId}
              AND status = 'PROCESSING'
            """)
    int markPendingExecuted(
            @Param("id") String id,
            @Param("userId") long userId,
            @Param("resultJson") String resultJson);

    @Update("""
            UPDATE pending_action
            SET status = 'EXPIRED'
            WHERE user_id = #{userId} AND status = 'PENDING'
              AND expires_at <= CURRENT_TIMESTAMP
            """)
    int expirePendingActions(long userId);
}
