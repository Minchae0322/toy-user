package com.example.toyauth.app.email.repository;

import com.example.toyauth.app.email.domain.EmailSendHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmailSendHistoryRepository extends JpaRepository<EmailSendHistory, Long> {
}
