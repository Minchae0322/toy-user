package com.example.toyauth.app.auth.domain;

import com.example.toyauth.app.user.domain.User;
import lombok.Builder;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.oauth2.core.user.OAuth2User;

import java.util.*;

@Getter
@Builder
public class MyUserDetails implements UserDetails, OAuth2User {

    private final Long userId;
    private final User user;

    @Builder.Default
    private final Map<String, Object> attributes = Collections.emptyMap();

    public static MyUserDetails fromOauth2User(User user, Map<String, Object> attributes) {
        return MyUserDetails.builder()
            .userId(user.getId())
            .user(user)
            .attributes(attributes)
            .build();
    }

    public static MyUserDetails fromUser(User user) {
        return MyUserDetails.builder()
            .userId(user.getId())
            .user(user)
            .build();
    }

    @Override
    public String getName() {
        return user.getUsername();
    }

    @Override
    public Map<String, Object> getAttributes() {
        return attributes;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority(user.getRole().getValue()));
    }

    @Override
    public String getPassword() {
        return user.getPassword();
    }

    @Override
    public String getUsername() {
        return user.getUsername();
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}