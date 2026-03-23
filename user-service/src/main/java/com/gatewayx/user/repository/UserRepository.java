package com.gatewayx.user.repository;

import com.gatewayx.user.entity.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * AppUser 리포지토리.
 *
 * findByEmail: idx_app_user_email (UNIQUE) 인덱스 사용 → 로그인 경로 단건 조회.
 * existsByEmail: COUNT 쿼리 대신 EXISTS 서브쿼리 → 회원가입 중복 검사 최적.
 */
public interface UserRepository extends JpaRepository<AppUser, Long> {

    /**
     * 이메일로 사용자 단건 조회.
     * idx_app_user_email UNIQUE 인덱스 → Index Scan, cost 최소.
     */
    Optional<AppUser> findByEmail(String email);

    /**
     * 이메일 존재 여부 확인 (회원가입 중복 검사).
     * Spring Data JPA가 EXISTS 쿼리로 변환 → COUNT(*) 보다 효율적.
     */
    boolean existsByEmail(String email);
}
