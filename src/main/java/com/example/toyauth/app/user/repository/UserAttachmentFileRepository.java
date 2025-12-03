package com.example.toyauth.app.user.repository;

import com.example.toyauth.app.user.domain.UserAttachmentFile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserAttachmentFileRepository extends JpaRepository<UserAttachmentFile, Long> {

  void deleteAllByUser_id(Long userId);
}
