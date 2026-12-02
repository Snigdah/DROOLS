package com.example.droolspoc.repository;

import com.example.droolspoc.model.UserBlock;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserBlockRepository extends JpaRepository<UserBlock, Long> {

    List<UserBlock> findByBlockedTrue();

    /** Block-list row of one user (empty when the user is not listed). */
    Optional<UserBlock> findFirstByUserId(String userId);
}
