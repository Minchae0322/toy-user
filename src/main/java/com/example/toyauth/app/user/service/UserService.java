package com.example.toyauth.app.user.service;

import com.example.toyauth.app.common.exception.RestApiException;
import com.example.toyauth.app.common.exception.impl.UserErrorCode;
import com.example.toyauth.app.external.controller.dto.UserExternalDto;
import com.example.toyauth.app.file.domain.dto.AttachmentFileResponse;
import com.example.toyauth.app.file.repository.AttachmentFileRepository;
import com.example.toyauth.app.follow.domain.Follow;
import com.example.toyauth.app.follow.repository.FollowRepository;
import com.example.toyauth.app.user.domain.User;
import com.example.toyauth.app.user.domain.dto.EncodableDto;
import com.example.toyauth.app.user.domain.dto.UserCreateDto;
import com.example.toyauth.app.user.domain.dto.UserEncodeDto;
import com.example.toyauth.app.user.domain.dto.UserPasswordChangeDto;
import com.example.toyauth.app.user.domain.dto.UserResponse;
import com.example.toyauth.app.user.domain.dto.UserSignRequest.SignupRequest;
import com.example.toyauth.app.user.domain.dto.UserSignupResponse.Signup;
import com.example.toyauth.app.user.domain.dto.UserUpdateDto;
import com.example.toyauth.app.user.repository.UserRepository;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Transactional
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final FollowRepository followRepository;
    private final EmailVerificationService emailVerificationService;
    private final AttachmentFileRepository attachmentFileRepository;

    public Long createUser(UserCreateDto userCreateDto) {
        User user = userCreateDto.toEntity();

        UserEncodeDto userEncodeDto = getUserEncodeDto(userCreateDto);
        user.encode(userEncodeDto);

        return userRepository.save(user).getId();
    }

    @Transactional
    public Signup signup(SignupRequest signupRequest) {
        // 이메일 중복 확인
        if (userRepository.existsByEmail(signupRequest.email())) {
            throw new RestApiException(UserErrorCode.EMAIL_ALREADY_EXISTS);
        }

        emailVerificationService.validateUserSignupToken(signupRequest.email(), signupRequest.verificationToken());
        User user = signupRequest.toEntity();

        UserEncodeDto userEncodeDto = getUserEncodeDto(signupRequest);
        user.encode(userEncodeDto);

        User createdUser = userRepository.save(user);

        return Signup.from(createdUser);
    }


    public UserResponse.Get getUser(Long userId) {
        User user = findUserByIdAndActivatedOrElseThrow(userId);

        return UserResponse.Get.of(user);
    }


    public UserResponse.UserProfile getUserProfile(Long userId, Long currentUserId) {
        User user = findUserByIdAndActivatedOrElseThrow(userId);

        Boolean isFollowing = Optional.ofNullable(currentUserId)
            .map(followingId -> followRepository.existsByFollowerIdAndFollowingId(userId, followingId))
            .orElse(false);

        return UserResponse.UserProfile.of(user, isFollowing);
    }


    public UserResponse.Get updateUser(Long userId, UserUpdateDto userUpdateDto) {
        User user = findUserByIdAndActivatedOrElseThrow(userId);

        user.update(userUpdateDto);

        return UserResponse.Get.of(user);
    }

    public Long changePassword(Long userId, UserPasswordChangeDto passwordChangeDto) {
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

        AttachmentFileResponse profileFileDto = Optional.ofNullable(user.getAttachmentFile())
            .filter(attachmentFiles -> !attachmentFiles.isEmpty())
            .map(attachmentFiles -> attachmentFiles.get(0))
            .map(AttachmentFileResponse::from)
            .orElse(null);

        return UserExternalDto.from(user, profileFileDto);
    }

    public List<UserExternalDto> getUsersForExternal(List<Long> userIds) {
        List<User> users = userRepository.findAllByIdInAndActivated(userIds, true);

        return users.stream()
            .map(user -> {
                AttachmentFileResponse profileFileDto = Optional.ofNullable(
                        user.getAttachmentFile())
                    .filter(attachmentFiles -> !attachmentFiles.isEmpty())
                    .map(files -> AttachmentFileResponse.from(files.get(0)))
                    .orElse(null);

                return UserExternalDto.from(user, profileFileDto);
            })
            .toList();
    }

    public Long resetPasswordAfterEmailVerification(Long userId, UserPasswordChangeDto passwordChangeDto) {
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
            followRepository.deleteByFollowerIdAndFollowingId(followerId, followingId);
        } else {
            followRepository.save(createFollow(followerId, followingId));
        }

        return UserResponse.FollowToggle.builder()
            .isFollowing(isFollowing)
            .build();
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


}
