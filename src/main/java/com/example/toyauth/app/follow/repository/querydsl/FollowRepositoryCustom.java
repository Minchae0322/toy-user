package com.example.toyauth.app.follow.repository.querydsl;

import com.example.toyauth.app.follow.domain.Follow;
import com.example.toyauth.app.user.controller.dto.FollowCondition.FollowerSearch;
import com.example.toyauth.app.user.controller.dto.FollowCondition.FollowingSearch;
import java.util.List;

public interface FollowRepositoryCustom {

  List<Follow> findFollowingsByUserId(Long userId, FollowingSearch followingSearch);

  List<Long> findFollowingIdsByUserId(Long userId);


  List<Follow> findFollowersByUserId(Long userId, FollowerSearch followingSearch);
}
