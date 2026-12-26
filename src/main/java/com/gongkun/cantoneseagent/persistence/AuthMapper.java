package com.gongkun.cantoneseagent.persistence;

import com.gongkun.cantoneseagent.domain.User;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

public interface AuthMapper {

    @Insert("""
            INSERT INTO app_user(username, password_hash, display_name)
            VALUES(#{username}, #{passwordHash}, #{displayName})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertUser(User user);

    @Select("""
            SELECT id, username, password_hash, display_name, created_at
            FROM app_user WHERE username = #{username}
            """)
    User findByUsername(String username);

    @Select("""
            SELECT id, username, password_hash, display_name, created_at
            FROM app_user WHERE id = #{id}
            """)
    User findById(long id);

    @Select("SELECT COUNT(*) FROM app_user")
    long countUsers();

    @Insert("""
            INSERT INTO auth_session(token_hash, user_id, expires_at)
            VALUES(#{tokenHash}, #{userId}, #{expiresAt})
            """)
    int insertSession(
            @Param("tokenHash") String tokenHash,
            @Param("userId") long userId,
            @Param("expiresAt") LocalDateTime expiresAt);

    @Select("""
            SELECT user_id FROM auth_session
            WHERE token_hash = #{tokenHash} AND expires_at > CURRENT_TIMESTAMP
            """)
    Long findUserIdByToken(String tokenHash);

    @Delete("DELETE FROM auth_session WHERE expires_at <= CURRENT_TIMESTAMP")
    int deleteExpiredSessions();

    @Delete("DELETE FROM auth_session WHERE token_hash = #{tokenHash}")
    int deleteSession(String tokenHash);
}
