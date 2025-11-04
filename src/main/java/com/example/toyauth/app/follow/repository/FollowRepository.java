package com.example.toyauth.app.follow.repository;

import com.example.toyauth.app.follow.domain.Follow;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FollowRepository extends JpaRepository<Follow, Long> {

  boolean existsByFollowerIdAndFollowingId(Long followerId, Long followingId);

  void deleteByFollowerIdAndFollowingId(Long followerId, Long followingId);
}
