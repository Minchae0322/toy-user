package com.example.toyauth.app.file.service;

import com.example.toyauth.app.common.enumuration.FileCode;
import com.example.toyauth.app.common.enumuration.StorageType;
import com.example.toyauth.app.common.exception.FileException;
import com.example.toyauth.app.common.exception.impl.FileErrorCode;
import com.example.toyauth.app.file.controller.dto.AttachmentFileResponse;
import com.example.toyauth.app.file.controller.dto.PresignedUrlResponse;
import com.example.toyauth.app.file.controller.dto.UploadCompleteRequest;
import com.example.toyauth.app.file.domain.AttachmentFile;

import com.example.toyauth.app.file.repository.AttachmentFileRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "storage.type", havingValue = "S3")
public class S3PresignedUrlService {

  private final S3Client s3Client;
  private final S3Presigner s3Presigner;
  private final AttachmentFileRepository attachmentFileRepository;

  @Value("${aws.s3.bucket}")
  private String bucketName;

  @Value("${aws.s3.region:ap-northeast-2}")
  private String region;

  @Value("${aws.s3.presigned-url.upload-expiration:300}")
  private long uploadExpiration;

  @Value("${aws.s3.presigned-url.download-expiration:3600}")
  private long downloadExpiration;

  @Value("${file.max-size:10485760}")
  private long maxFileSize;

  @Value("${aws.s3.cdn-url:https://yogurtte.com}")
  private String cdnUrl;

  @Value("${file.allowed-extensions:jpg,jpeg,png,gif,pdf,doc,docx,xls,xlsx}")
  private String allowedExtensions;

  @Value("${file.daily-upload-limit:30}")
  private int dailyUploadLimit;

  /**
   * 업로드용 Presigned URL 발급
   */
  public PresignedUrlResponse generateUploadUrl(String originalFileName, String contentType, Long currentUserId) {
    validateFileName(originalFileName);
    validateExtension(originalFileName);
    validateDailyLimit(currentUserId);

    String storeFileName = generateStoreFileName(originalFileName);
    String s3Key = generateS3Key(storeFileName);

    PutObjectRequest putRequest = PutObjectRequest.builder()
        .bucket(bucketName)
        .key(s3Key)
        .contentType(contentType)
        .build();

    PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
        .signatureDuration(Duration.ofSeconds(uploadExpiration))
        .putObjectRequest(putRequest)
        .build();

    String presignedUrl = s3Presigner.presignPutObject(presignRequest).url().toString();

    log.info("업로드 Presigned URL 생성 - key: {}", s3Key);

    return PresignedUrlResponse.builder()
        .presignedUrl(presignedUrl)
        .s3Key(s3Key)
        .storeFileName(storeFileName)
        .expiresInSeconds(uploadExpiration)
        .build();
  }

  /**
   * 업로드 완료 처리
   */
  @Transactional
  public AttachmentFileResponse completeUpload(UploadCompleteRequest request) {
    if (!existsInS3(request.getS3Key())) {
      throw new FileException(FileErrorCode.FILE_NOT_FOUND, "S3에 파일이 없습니다.");
    }

    long fileSize = getFileSize(request.getS3Key());

    if (fileSize > maxFileSize) {
      deleteFromS3(request.getS3Key());
      throw new FileException(FileErrorCode.FILE_SIZE_EXCEEDED,
          String.format("Maximum: %dMB", maxFileSize / 1024 / 1024));
    }

    AttachmentFile attachmentFile = AttachmentFile.builder()
        .orgFileNm(request.getOriginalFileName())
        .storeFileNm(request.getStoreFileName())
        .fileUrl(buildFileUrl(request.getS3Key()))
        .s3Key(request.getS3Key())
        .fileSize(fileSize)
        .fileExt(getFileExtension(request.getOriginalFileName()))
        .fileCode(FileCode.ofCode(request.getFileCode()))
        .fileExplain(request.getFileExplain())
        .storageType(StorageType.LOCAL)
        .build();

    AttachmentFile saved = attachmentFileRepository.save(attachmentFile);
    log.info("파일 메타데이터 저장 - ID: {}, S3 Key: {}", saved.getId(), request.getS3Key());

    return AttachmentFileResponse.from(saved);
  }

  /**
   * 다운로드용 Presigned URL 발급
   */
  @Transactional(readOnly = true)
  public String generateDownloadUrl(Long fileId) {
    AttachmentFile file = attachmentFileRepository.findById(fileId)
        .orElseThrow(() -> new FileException(FileErrorCode.FILE_NOT_FOUND, "ID: " + fileId));

    GetObjectRequest getRequest = GetObjectRequest.builder()
        .bucket(bucketName)
        .key(file.getS3Key())
        .build();

    GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
        .signatureDuration(Duration.ofSeconds(downloadExpiration))
        .getObjectRequest(getRequest)
        .build();

    return s3Presigner.presignGetObject(presignRequest).url().toString();
  }

  /**
   * 파일 삭제
   */
  @Transactional
  public void deleteFile(Long fileId) {
    AttachmentFile file = attachmentFileRepository.findById(fileId)
        .orElseThrow(() -> new FileException(FileErrorCode.FILE_NOT_FOUND, "ID: " + fileId));

    deleteFromS3(file.getS3Key());
    attachmentFileRepository.delete(file);

    log.info("파일 삭제 완료 - ID: {}", fileId);
  }

  // === S3 Operations ===

  private boolean existsInS3(String s3Key) {
    try {
      s3Client.headObject(HeadObjectRequest.builder()
          .bucket(bucketName)
          .key(s3Key)
          .build());
      return true;
    } catch (NoSuchKeyException e) {
      return false;
    }
  }

  private long getFileSize(String s3Key) {
    return s3Client.headObject(HeadObjectRequest.builder()
        .bucket(bucketName)
        .key(s3Key)
        .build()).contentLength();
  }

  private void deleteFromS3(String s3Key) {
    s3Client.deleteObject(DeleteObjectRequest.builder()
        .bucket(bucketName)
        .key(s3Key)
        .build());
  }

  private String buildFileUrl(String s3Key) {
    if (cdnUrl != null && !cdnUrl.isBlank()) {
      // CDN URL 사용
      return String.format("%s/%s", cdnUrl, s3Key);
    }
    // CDN 없으면 S3 직접 URL
    return String.format("https://%s.s3.%s.amazonaws.com/%s", bucketName, region, s3Key);
  }

  // === Generators ===

  private String generateS3Key(String storeFileName) {
    String dateFolder = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy/MM/dd"));
    return String.format("uploads/%s/%s", dateFolder, storeFileName);
  }

  private String generateStoreFileName(String originalFileName) {
    String uuid = UUID.randomUUID().toString();
    String ext = getFileExtension(originalFileName);
    return String.format("%s.%s", uuid, ext);
  }

  private String getFileExtension(String fileName) {
    if (fileName == null || !fileName.contains(".")) {
      return "";
    }
    return fileName.substring(fileName.lastIndexOf(".") + 1).toLowerCase();
  }

  // === Validators ===

  private void validateFileName(String fileName) {
    if (fileName == null || fileName.isBlank()) {
      throw new FileException(FileErrorCode.INVALID_FILE_NAME);
    }
    if (fileName.contains("..")) {
      throw new FileException(FileErrorCode.INVALID_FILE_PATH);
    }
  }

  private void validateExtension(String fileName) {
    String ext = getFileExtension(fileName);
    List<String> allowed = Arrays.asList(allowedExtensions.split(","));

    if (!allowed.contains(ext.toLowerCase())) {
      throw new FileException(FileErrorCode.INVALID_FILE_EXTENSION,
          String.format("Allowed: %s", allowedExtensions));
    }
  }

  private void validateDailyLimit(Long userId) {
    LocalDateTime todayStart = LocalDate.now().atStartOfDay();
    long todayCount = attachmentFileRepository.countByUserIdAndCreatedAtAfter(userId, todayStart);

    if (todayCount >= dailyUploadLimit) {
      throw new FileException(FileErrorCode.DAILY_LIMIT_EXCEEDED,
          String.format("하루 최대 %d개까지 업로드 가능합니다.", dailyUploadLimit));
    }
  }
}
