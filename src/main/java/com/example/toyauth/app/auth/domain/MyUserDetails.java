package com.example.toyauth.app.auth.domain;

import com.example.toyauth.app.user.domain.User;
import lombok.Builder;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import java.util.*;

@Getter
@Builder
public class MyUserDetails implements UserDetails, OidcUser {

    private final Long userId;
    private final User user;

    @Builder.Default
    private final Map<String, Object> attributes = Collections.emptyMap();

    private final OidcIdToken idToken;

    public static MyUserDetails fromOauth2User(User user, Map<String, Object> attributes) {
        return MyUserDetails.builder()
            .userId(user.getId())
            .user(user)
            .attributes(attributes)
            .build();
    }

    public static MyUserDetails fromOidcUser(User user, OidcIdToken idToken) {
        return MyUserDetails.builder()
            .userId(user.getId())
            .user(user)
            .attributes(idToken.getClaims())
            .idToken(idToken)
            .build();
    }

    public static MyUserDetails fromUser(User user) {
        return MyUserDetails.builder()
            .userId(user.getId())
            .user(user)
            .build();
    }

    @Override
    public Map<String, Object> getClaims() {
        return idToken != null ? idToken.getClaims() : attributes;
    }

    @Override
    public OidcUserInfo getUserInfo() {
        return null;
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