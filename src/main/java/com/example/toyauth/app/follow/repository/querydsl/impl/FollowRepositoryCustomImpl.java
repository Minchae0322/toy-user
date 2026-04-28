package com.example.toyauth.app.follow.repository.querydsl.impl;

import static com.example.toyauth.app.follow.domain.QFollow.follow;
import static com.example.toyauth.app.user.domain.QUser.user;
import static com.example.toyauth.app.user.domain.QUserAttachmentFile.userAttachmentFile;

import com.example.toyauth.app.follow.domain.Follow;
import com.example.toyauth.app.follow.repository.querydsl.FollowRepositoryCustom;
import com.example.toyauth.app.user.controller.dto.FollowCondition.FollowerSearch;
import com.example.toyauth.app.user.controller.dto.FollowCondition.FollowingSearch;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class FollowRepositoryCustomImpl implements FollowRepositoryCustom {

  private final JPAQueryFactory queryFactory;

  @Override
  public List<Follow> findFollowingsByUserId(Long userId, FollowingSearch followingSearch) {
    return queryFactory
        .selectFrom(follow)
        .leftJoin(follow.following, user).fetchJoin()
        .leftJoin(user.userProfiles, userAttachmentFile).fetchJoin()
        .where(
            follow.follower.id.eq(userId),
            followingSearch.cursor() != null
                ? follow.id.lt(followingSearch.cursor())
                : null
        )
        .orderBy(follow.id.desc())
        .limit(followingSearch.limit())
        .fetch();
  }

  @Override
  public List<Long> findFollowingIdsByUserId(Long userId) {
    return queryFactory
        .select(follow.following.id)
        .from(follow)
        .where(
            follow.follower.id.eq(userId)
        )
        .fetch();
  }

  @Override
  public List<Follow> findFollowersByUserId(Long userId, FollowerSearch followingSearch) {
    return queryFactory
        .select(follow)
        .from(follow)
        .leftJoin(follow.follower, user).fetchJoin()
        .leftJoin(user.userProfiles, userAttachmentFile).fetchJoin()
        .where(
            follow.following.id.eq(userId),
            followingSearch.cursor() != null
                ? follow.id.lt(followingSearch.cursor())
                : null
        )
        .orderBy(follow.id.desc())
        .offset(0)
        .limit(followingSearch.limit())
        .fetch();
  }


}
