package com.example.toyauth.app.user.service;

import com.example.toyauth.app.auth.repository.RefreshTokenRepository;
import com.example.toyauth.app.common.exception.RestApiException;
import com.example.toyauth.app.common.exception.impl.UserErrorCode;
import com.example.toyauth.app.config.PrivacyPolicyProperties;
import com.example.toyauth.app.external.controller.dto.UserExternalDto;
import com.example.toyauth.app.external.controller.dto.UserFcmTokensExternalDto;
import com.example.toyauth.app.file.controller.dto.AttachmentFileRequest;
import com.example.toyauth.app.file.controller.dto.AttachmentFileRequest.AttachmentInfo;
import com.example.toyauth.app.file.controller.dto.AttachmentFileResponse;
import com.example.toyauth.app.file.repository.AttachmentFileRepository;
import com.example.toyauth.app.follow.domain.Follow;
import com.example.toyauth.app.follow.repository.FollowRepository;
import com.example.toyauth.app.notification.event.FollowCreatedNotificationEvent;
import com.example.toyauth.app.user.controller.dto.EncodableDto;
import com.example.toyauth.app.user.controller.dto.FollowCondition.FollowerSearch;
import com.example.toyauth.app.user.controller.dto.FollowCondition.FollowingSearch;
import com.example.toyauth.app.user.controller.dto.UserCreateDto;
import com.example.toyauth.app.user.controller.dto.UserEncodeDto;
import com.example.toyauth.app.user.controller.dto.UserFollowResponse.FollowerListResponse;
import com.example.toyauth.app.user.controller.dto.UserFollowResponse.FollowingListResponse;
import com.example.toyauth.app.user.controller.dto.UserRequest;
import com.example.toyauth.app.user.controller.dto.UserResponse;
import com.example.toyauth.app.user.controller.dto.UserSignRequest.SignupRequest;
import com.example.toyauth.app.user.controller.dto.UserSignResponse.SignupResponse;
import com.example.toyauth.app.user.domain.User;
import com.example.toyauth.app.user.domain.UserAttachmentFile;
import com.example.toyauth.app.user.fcm.domain.FcmToken;
import com.example.toyauth.app.user.fcm.repository.FcmTokenRepository;
import com.example.toyauth.app.user.repository.UserAttachmentFileRepository;
import com.example.toyauth.app.user.repository.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final FollowRepository followRepository;
    private final EmailVerificationService emailVerificationService;
    private final AttachmentFileRepository attachmentFileRepository;
    private final UserAttachmentFileRepository userAttachmentFileRepository;
    private final FcmTokenRepository fcmTokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final PrivacyPolicyProperties privacyPolicyProperties;

    public Long createUser(UserCreateDto userCreateDto) {
        User user = userCreateDto.toEntity();

        UserEncodeDto userEncodeDto = getUserEncodeDto(userCreateDto);
        user.encode(userEncodeDto);

        return userRepository.save(user).getId();
    }

    @Transactional
    public SignupResponse signup(SignupRequest signupRequest) {
        // 이메일 중복 확인
        if (userRepository.existsByEmail(signupRequest.email())) {
            throw new RestApiException(UserErrorCode.EMAIL_ALREADY_EXISTS);
        }

        emailVerificationService.validateUserSignupToken(signupRequest.email(), signupRequest.verificationToken());
        User user = signupRequest.toEntity();

        UserEncodeDto userEncodeDto = getUserEncodeDto(signupRequest);
        user.encode(userEncodeDto);

        User createdUser = userRepository.save(user);

        return SignupResponse.from(createdUser);
    }


    public UserResponse.Get getUser(Long userId) {
        User user = findUserByIdAndActivatedOrElseThrow(userId);

        return UserResponse.Get.of(user);
    }


    public UserResponse.UserProfile getUserProfile(Long userId, Long currentUserId) {
        User user = findUserByIdAndActivatedOrElseThrow(userId);

        Boolean isFollowing = Optional.ofNullable(currentUserId)
            .map(followingId -> followRepository.existsByFollowerIdAndFollowingId(followingId, userId))
            .orElse(false);

        return UserResponse.UserProfile.of(user, isFollowing);
    }


    @Transactional
    public UserResponse.Get updateUser(Long userId, UserRequest.UserProfileUpdate userUpdateDto) {
        User user = findUserByIdAndActivatedOrElseThrow(userId);

        user.update(userUpdateDto);

        Optional.ofNullable(userUpdateDto.profileImgInfo())
            .ifPresent(profileImgInfo -> {
                deleteAllUserProfileImages(userId);
                createUserAttachmentFiles(userUpdateDto.profileImgInfo(), user);
            });

        return UserResponse.Get.of(user);
    }

    private void deleteAllUserProfileImages(Long userId) {
        userAttachmentFileRepository.deleteAllByUser_id(userId);
    }

    /**
     * 제품 첨부파일(대표 이미지 + 상세 이미지) 생성 - 썸네일(대표 이미지)와 상세 이미지 파일을 각각 엔티티로 변환 후 일괄 저장
     */
    private void createUserAttachmentFiles(AttachmentInfo thumbnailAttachmentInfo, User user) {
        // 대표 이미지 파일 생성
        UserAttachmentFile primaryImage = createAttachmentFile(thumbnailAttachmentInfo, user, 0,
            true);

        // 대표 이미지 저장
        userAttachmentFileRepository.save(
            primaryImage
        );
    }

    /**
     * 개별 첨부파일 생성 헬퍼 메서드
     * - AttachmentInfo → ProductAttachmentFile 변환
     * - 순서(order)와 대표 여부(isPrimary) 설정 포함
     */
    private UserAttachmentFile createAttachmentFile(AttachmentFileRequest.AttachmentInfo info, User user, int order, boolean isPrimary) {
        return info.toEntity(user, order, isPrimary);
    }


    /**
     * 회원 탈퇴 처리 — 사용자 계정을 비활성화하여 더 이상 로그인 및 조회가 불가능하도록 한다.
     *
     * <p>물리 삭제가 아닌 소프트 딜리트 방식. 활성 상태인 사용자만 탈퇴 가능하며,
     * 이미 탈퇴한 사용자에 대해서는 {@link UserErrorCode#USER_NOT_FOUND} 가 발생한다.</p>
     *
     * <p>탈퇴 후 동일 사용자가 form 로그인 / OAuth 로그인 시도 시
     * {@link com.example.toyauth.app.auth.service.CustomUserDetailsService} 및
     * OAuth 사용자 서비스에서 차단된다.</p>
     *
     * <p>서버 측 refresh token 도 함께 삭제한다. 그렇지 않으면 클라이언트가 refresh 토큰을
     * 보관하고 있을 경우 30일간 access token 재발급이 가능해 탈퇴 의도가 무력화된다.
     * 단, 이미 발급된 access token 은 만료(1시간) 까지 유효하다 — 클라이언트 측에서
     * 로컬 스토리지의 access/refresh 토큰을 함께 삭제해야 한다.</p>
     */
    /**
     * 개인정보 처리방침 동의 처리 — 서버가 보유한 현재 버전으로 동의 시점 기록.
     *
     * <p>클라이언트가 옛 버전을 임의로 박지 못하도록 서버 측 currentVersion 만 사용한다.
     * 약관 버전이 갱신되면 클라이언트는 재로그인/재발급 시점에 consentRequired=true 를 받아
     * 다시 이 API 를 호출해 동의 기록을 갱신한다.</p>
     */
    @Transactional
    public void agreeToPrivacyPolicy(Long userId) {
        User user = findUserByIdAndActivatedOrElseThrow(userId);
        user.agreeToPrivacyPolicy(privacyPolicyProperties.getCurrentVersion());
    }

    @Transactional
    public void withdrawUser(Long userId) {
        // 활성 사용자만 탈퇴 가능 (이미 탈퇴한 경우 USER_NOT_FOUND)
        User user = findUserByIdAndActivatedOrElseThrow(userId);

        // activated = false 로 전환
        user.withdraw();

        // refresh token 무효화 — 재발급 경로 차단
        refreshTokenRepository.deleteByUserId(userId);
    }

    public Long changePassword(Long userId, UserRequest.UserPasswordChangeDto passwordChangeDto) {
        User user = findUserByIdAndActivatedOrElseThrow(userId);

        if(!passwordEncoder.matches(passwordChangeDto.oldPassword(), user.getPassword())) {
            throw new RestApiException(UserErrorCode.USER_NOT_FOUND);
        }

        UserEncodeDto userEncodeDto = getUserEncodeDto(passwordChangeDto);
        user.encode(userEncodeDto);

        return userRepository.save(user).getId();
    }

    public UserExternalDto getUserForExternal(Long userId) {
        User user = findUserByIdAndActivatedOrElseThrow(userId);
        return toUserExternalDto(user);
    }

    public List<UserExternalDto> getUsersForExternal(List<Long> userIds) {
        return userRepository.findAllByIdInAndActivated(userIds, true).stream()
            .map(this::toUserExternalDto)
            .toList();
    }

    /**
     * 외부 호출용 — 단일 사용자의 FCM 토큰 목록 조회.
     *
     * <p>발송 측이 토큰만 필요할 때 사용한다 (사용자 메타 정보가 필요하지 않은 경우).
     * 카프카 카피본 미스/장애 시 폴백용으로도 사용한다.</p>
     */
    @Transactional(readOnly = true)
    public List<String> getFcmTokensForExternal(Long userId) {
        return fcmTokenRepository.findAllByUserId(userId).stream()
            .map(FcmToken::getToken)
            .toList();
    }

    /**
     * 외부 호출용 — 다건 사용자의 FCM 토큰 목록 조회.
     *
     * <p>한 쿼리로 모아온 뒤 userId 별로 그룹핑해 반환한다. 입력 userIds 중 토큰이 하나도 없는 사용자는
     * 응답에서 제외된다 (호출자 측에서 키 부재를 "빈 토큰" 으로 해석).</p>
     */
    @Transactional(readOnly = true)
    public List<UserFcmTokensExternalDto> getFcmTokensForExternal(List<Long> userIds) {
        Map<Long, List<String>> tokensByUserId = fcmTokenRepository.findAllByUserIdIn(userIds).stream()
            .collect(Collectors.groupingBy(
                FcmToken::getUserId,
                Collectors.mapping(FcmToken::getToken, Collectors.toList())
            ));

        return tokensByUserId.entrySet().stream()
            .map(entry -> new UserFcmTokensExternalDto(entry.getKey(), entry.getValue()))
            .toList();
    }

    private UserExternalDto toUserExternalDto(User user) {
        AttachmentFileResponse profileFileDto = Optional.ofNullable(user.getUserProfiles())
            .filter(files -> !files.isEmpty())
            .flatMap(files -> files.stream()
                .filter(file -> Boolean.TRUE.equals(file.getIsPrimary()))
                .findFirst())
            .map(UserAttachmentFile::getAttachFileId)
            .flatMap(attachmentFileRepository::findById)
            .map(AttachmentFileResponse::from)
            .orElse(null);

        return UserExternalDto.from(user, profileFileDto);
    }

    @Deprecated
    public Long resetPasswordAfterEmailVerification(Long userId, UserRequest.UserPasswordChangeDto passwordChangeDto) {
        User user = findUserByIdAndActivatedOrElseThrow(userId);

        UserEncodeDto userEncodeDto = getUserEncodeDto(passwordChangeDto);
        user.encode(userEncodeDto);

        return userRepository.save(user).getId();
    }


    @Transactional
    public UserResponse.FollowToggle toggleFollow(Long followerId, Long followingId) {
        validateFollowRequest(followerId, followingId);

        boolean isFollowing = followRepository.existsByFollowerIdAndFollowingId(followerId, followingId);

        if (isFollowing) {
            // 언팔로우 — 알림 이벤트 없음
            followRepository.deleteByFollowerIdAndFollowingId(followerId, followingId);
        } else {
            // 신규 팔로우 — 저장 후 알림 이벤트 발행 (AFTER_COMMIT 단계에서 Kafka 송출)
            Follow follow = createFollow(followerId, followingId);
            followRepository.save(follow);
            publishFollowCreatedEvent(follow);
        }

        return UserResponse.FollowToggle.builder()
            .isFollowing(!isFollowing)
            .build();
    }

    /**
     * 신규 팔로우 발생 시 알림 도메인 이벤트 발행.
     *
     * <p>Spring {@link ApplicationEventPublisher} 로 발행하면
     * {@code UserNotificationKafkaPublisher} 가 AFTER_COMMIT 단계에서 받아
     * {@code user.notifications} 토픽으로 송출한다.
     */
    private void publishFollowCreatedEvent(Follow follow) {
        eventPublisher.publishEvent(FollowCreatedNotificationEvent.from(follow));
    }

    @Transactional(readOnly = true)
    public FollowingListResponse getFollowingList(Long userId, Long currentUserId,
        FollowingSearch followingSearch) {

        User user = findUserByIdAndActivatedOrElseThrow(userId);

        List<Follow> followings = followRepository.findFollowingsByUserId(user.getId(),
            followingSearch);

        return FollowingListResponse.of(followings, followingSearch.size());
    }

    @Transactional(readOnly = true)
    public FollowerListResponse getFollowerList(Long userId, Long currentUserId,
        FollowerSearch followerSearch) {
        User user = findUserByIdAndActivatedOrElseThrow(userId);

        List<Follow> followers = followRepository.findFollowersByUserId(user.getId(),
            followerSearch);

        return FollowerListResponse.of(followers, followerSearch.size());
    }

    private void validateFollowRequest(Long followerId, Long followingId) {
        if (followerId.equals(followingId)) {
            throw new IllegalArgumentException("자기 자신을 팔로우할 수 없습니다");
        }
    }

    private Follow createFollow(Long followerId, Long followingId) {
        return Follow.builder()
            .follower(findUserByIdAndActivatedOrElseThrow(followerId))
            .following(findUserByIdAndActivatedOrElseThrow(followingId))
            .build();
    }

    private UserEncodeDto getUserEncodeDto(EncodableDto encodableDto) {
        return UserEncodeDto.builder()
                .encryptedPassword(passwordEncoder.encode(encodableDto.getPassword()))
                .build();
    }

    private User findUserByIdAndActivatedOrElseThrow(Long userId) {
        return userRepository.findByIdAndActivated(userId, true)
                .orElseThrow(() -> new RestApiException(UserErrorCode.USER_NOT_FOUND));
    }

    public List<Long> getUserFollowingIds(Long userId) {
        return followRepository.findFollowingIdsByUserId(userId);
    }

}
