package com.example.toyauth.app.file.controller;

import static com.example.toyauth.app.common.util.FileUtil.determineContentType;
import static com.example.toyauth.app.common.util.FileUtil.encodeFileName;

import com.example.toyauth.app.common.annotation.CurrentUserId;
import com.example.toyauth.app.common.enumuration.FileCode;
import com.example.toyauth.app.file.controller.dto.AttachmentFileResponse;
import com.example.toyauth.app.file.controller.dto.PresignedUrlResponse;
import com.example.toyauth.app.file.controller.dto.UploadCompleteRequest;
import com.example.toyauth.app.file.service.FileService;
import com.example.toyauth.app.file.service.S3PresignedUrlService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "FileController", description = "첨부파일 등록")
@RestController
@RequiredArgsConstructor
@RequestMapping("/files")
public class FileController {

  private final FileService fileService;
  private final Optional<S3PresignedUrlService> s3PresignedUrlService;

  @Operation(summary = "파일 업로드", description = "파일을 업로드하고 파일 정보를 반환합니다.")
  @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<AttachmentFileResponse> uploadFile(
      @Parameter(description = "업로드할 파일", required = true)
      @RequestParam("file") MultipartFile file,

      @Parameter(description = "파일 코드 (PRODUCT_IMAGE, PROFILE_IMAGE 등)")
      @RequestParam(value = "fileCode", required = false) FileCode fileCode,

      @Parameter(description = "파일 설명")
      @RequestParam(value = "fileExplain", required = false) String fileExplain
  ) {

    AttachmentFileResponse uploadedFile = fileService.uploadFile(file, fileCode, fileExplain);
    return ResponseEntity.ok(uploadedFile);
  }

  @Operation(summary = "파일 업로드 (다중)", description = "여러 파일을 업로드하고 파일 정보를 반환합니다.")
  @PostMapping(value = "/bulk", consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<List<AttachmentFileResponse>> uploadFiles(
      @Parameter(description = "업로드할 파일들 (다중)", required = true)
      @RequestParam("files") List<MultipartFile> files,

      @Parameter(description = "파일 코드 (PRODUCT_IMAGE, PROFILE_IMAGE 등)")
      @RequestParam(value = "fileCode", required = false) FileCode fileCode,

      @Parameter(description = "파일 설명")
      @RequestParam(value = "fileExplain", required = false) String fileExplain
  ) {
    List<AttachmentFileResponse> uploadedFiles = fileService.uploadFilesBatch(files, fileCode,
        fileExplain);

    return ResponseEntity.ok(uploadedFiles);
  }

  @Operation(summary = "파일 다운로드", description = "파일 ID로 파일을 다운로드합니다.")
  @GetMapping("/download/{fileId}")
  public ResponseEntity<Resource> downloadFile(
      @Parameter(description = "다운로드할 파일 ID", required = true)
      @PathVariable Long fileId,
      HttpServletRequest request
  ) {
    // Service에서 예외 발생 시 GlobalExceptionHandler가 처리
    Resource resource = fileService.loadFileAsResource(fileId);
    AttachmentFileResponse fileInfo = fileService.getFileInfo(fileId);

    // Content-Type 결정
    String contentType = determineContentType(resource, request);

    // 파일명 인코딩 (한글 파일명 지원)
    String encodedFileName = encodeFileName(fileInfo.getOrgFileNm());

    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(contentType))
        .header(HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename=\"" + encodedFileName + "\"")
        .body(resource);
  }


  // === Presigned URL 방식 (S3 전용) ===
  @Operation(
      summary = "S3 업로드용 Presigned URL 발급",
      description = """
          클라이언트가 S3에 직접 파일을 업로드할 수 있는 임시 URL을 발급합니다.
          
          **사용 흐름:**
          1. 이 API로 Presigned URL 발급
          2. 발급된 URL로 클라이언트가 S3에 직접 PUT 요청
          3. `/presigned/complete` API로 업로드 완료 처리
          
          **주의사항:**
          - URL은 기본 5분 후 만료됩니다.
          - 업로드 시 Content-Type 헤더를 요청 시 전달한 값과 동일하게 설정해야 합니다.
          """
  )
  @GetMapping("/presigned/upload")
  public ResponseEntity<PresignedUrlResponse> getPresignedUploadUrl(
      @Parameter(description = "원본 파일명", example = "document.pdf", required = true)
      @RequestParam String fileName,
      @Parameter(description = "파일 MIME 타입", example = "application/pdf", required = true)
      @RequestParam String contentType,
      @CurrentUserId Long currentUserId
      ) {

    return ResponseEntity.ok(getS3Service().generateUploadUrl(fileName, contentType, currentUserId));
  }


  @Operation(
      summary = "Presigned URL 업로드 완료 처리",
      description = """
        클라이언트가 S3에 파일 업로드를 완료한 후 호출합니다.
        
        **처리 내용:**
        - S3에 파일 존재 여부 확인
        - 파일 크기 검증 (초과 시 S3에서 삭제)
        - 파일 메타데이터 DB 저장
        
        **요청 본문의 s3Key, storeFileName은 업로드 URL 발급 시 응답받은 값을 그대로 사용합니다.**
        """
  )
  @PostMapping("/presigned/complete")
  public ResponseEntity<AttachmentFileResponse> completePresignedUpload(
      @io.swagger.v3.oas.annotations.parameters.RequestBody(
          description = "업로드 완료 요청 정보",
          required = true,
          content = @Content(schema = @Schema(implementation = UploadCompleteRequest.class))
      )
      @RequestBody UploadCompleteRequest request) {

    return ResponseEntity.ok(getS3Service().completeUpload(request));
  }

  @Operation(
      summary = "S3 다운로드용 Presigned URL 발급",
      description = """
        S3에 저장된 파일을 다운로드할 수 있는 임시 URL을 발급합니다.
        
        **사용 방법:**
        - 응답받은 URL로 GET 요청하면 파일 다운로드
        - URL은 기본 1시간 후 만료됩니다.
        """
  )
  @GetMapping("/{fileId}/presigned/download")
  public ResponseEntity<String> getPresignedDownloadUrl(
      @Parameter(description = "파일 ID", example = "1", required = true)
      @PathVariable Long fileId) {

    return ResponseEntity.ok(getS3Service().generateDownloadUrl(fileId));
  }


  /**
   * S3PresignedUrlService 조회 (없으면 예외)
   */
  private S3PresignedUrlService getS3Service() {
    return s3PresignedUrlService
        .orElseThrow(() -> new IllegalStateException("S3 스토리지가 활성화되지 않았습니다. storage.type=s3 설정을 확인하세요."));
  }

}
