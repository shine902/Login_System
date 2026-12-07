package com.shine902.entry.repository;

import com.shine902.entry.domain.AdminUser;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AdminUserRepository extends JpaRepository<AdminUser, Long> {

    Optional<AdminUser> findByUsername(String username);

    /**
     * 登录专用：对账号行加写锁（SELECT ... FOR UPDATE），
     * 让同一账号的并发登录串行执行，避免失败计数「读-改-写」丢失更新而绕过锁定。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AdminUser a where a.username = :username")
    Optional<AdminUser> findByUsernameForUpdate(@Param("username") String username);
}
