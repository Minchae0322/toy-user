package com.example.toyauth.app.follow.repository;

import com.example.toyauth.app.follow.domain.Follow;
import com.example.toyauth.app.follow.repository.querydsl.FollowRepositoryCustom;
import com.example.toyauth.app.user.controller.dto.FollowCondition.FollowingSearch;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FollowRepository extends JpaRepository<Follow, Long>, FollowRepositoryCustom {

  boolean existsByFollowerIdAndFollowingId(Long followerId, Long followingId);

  void deleteByFollowerIdAndFollowingId(Long followerId, Long followingId);


}
