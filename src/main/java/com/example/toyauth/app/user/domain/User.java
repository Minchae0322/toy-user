package com.example.toyauth.app.user.domain;

import com.example.toyauth.app.base.BaseEntity;
import com.example.toyauth.app.common.enumuration.Provider;
import com.example.toyauth.app.common.enumuration.Role;
import com.example.toyauth.app.follow.domain.Follow;
import com.example.toyauth.app.user.controller.dto.UserEncodeDto;
import com.example.toyauth.app.user.controller.dto.UserRequest;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Email;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.DynamicInsert;
import org.hibernate.annotations.DynamicUpdate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;
import org.springframework.util.ObjectUtils;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@DynamicUpdate
@DynamicInsert
@EntityListeners(AuditingEntityListener.class)
@Entity
@Table(name = "tb_user")
public class User extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(nullable = false, unique = true)
    private Long id;

    @Column(unique = true)
    @Comment("이메일 혹은 username (로그인 ID 역할)")
    private String username;

    @Column()
    @Comment("비밀번호 (일반 회원가입 시 사용, OAuth 로그인 시 null 가능)")
    private String password;

    @Column
    @Email
    @Comment("사용자 이메일")
    private String email;

    @Column(length = 20)
    @Comment("사용자 닉네임")
    private String nickname;

    @Column(name = "description", length = 100)
    @Comment("사용자 소개")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Comment("사용자 역할 (ROLE_USER, ROLE_ADMIN)")
    private Role role;

    @Column(nullable = false)
    @Comment("계정 활성화 여부")
    private boolean activated = true;

    @Column
    @Enumerated(EnumType.STRING)
    @Comment("OAuth2 제공자 (google, github, naver 등)")
    private Provider provider;

    @Column
    @Comment("OAuth2 제공자에서 받은 사용자 ID")
    private String providerId;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "user")
    @Comment("사용자 프로필 이미지 첨부파일 아이디")
    private List<UserAttachmentFile> userProfiles;

    @OneToMany(fetch = FetchType.LAZY, cascade = CascadeType.ALL)
    private List<UserRegion> userRegions;

    @OneToMany(mappedBy = "follower", cascade = CascadeType.ALL, orphanRemoval = true)
    @Comment("내가 팔로우하는 사람들")
    private List<Follow> followings = new ArrayList<>();

    @OneToMany(mappedBy = "following", cascade = CascadeType.ALL, orphanRemoval = true)
    @Comment("나를 팔로우하는 사람들")
    private List<Follow> followers = new ArrayList<>();

    public void encode(UserEncodeDto userEncodeDto) {
        this.password = userEncodeDto.getEncryptedPassword();
    }

    public void update(UserRequest.UserProfileUpdate userUpdateDto) {
        if (!ObjectUtils.isEmpty(userUpdateDto.nickname())) {
            this.nickname = userUpdateDto.nickname();
        }

        if (Objects.nonNull(userUpdateDto.description())) {
            this.description = userUpdateDto.description();
        }
    }

    /**
     * 회원 탈퇴 처리 — 계정을 비활성화 상태로 전환한다.
     *
     * <p>물리 삭제가 아닌 소프트 딜리트 방식이며, 팔로우/알림 등 연관 데이터는 보존된다.
     * 비활성 상태가 되면 일반 로그인(form/OAuth) 모두 차단된다.</p>
     */
    public void withdraw() {
        this.activated = false;
    }
}