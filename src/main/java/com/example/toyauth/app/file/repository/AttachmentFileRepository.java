package com.example.toyauth.app.file.repository;

import com.example.toyauth.app.file.domain.AttachmentFile;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttachmentFileRepository extends JpaRepository<AttachmentFile, Long> {
  // 오늘 업로드 개수
  long countByUserIdAndCreatedAtAfter(Long userId, LocalDateTime after);
}
