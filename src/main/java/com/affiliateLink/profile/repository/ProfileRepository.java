package com.affiliatelink.profile.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.affiliatelink.profile.entity.Profile;

import jakarta.persistence.LockModeType;

public interface ProfileRepository extends JpaRepository<Profile ,Long>{

    boolean existsByEmail(String email);

    Optional<Profile> findByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select profile from Profile profile where profile.id = :id")
    Optional<Profile> findLockedById(@Param("id") Long id);
    
}
