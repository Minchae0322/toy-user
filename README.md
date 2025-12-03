##jenkins webhook trigger : branch main 이 업데이트 될 때

# 첨부파일 수정 정책

## 아키텍처

```
[Content 서비스]                    [Attachment 서비스]
PostAttachment (매핑)    ←───    AttachmentFile (파일)
- postId                         - id
- attachmentFileId               - path
- order
```

| 서비스 | 관리 대상 | 역할 |
|--------|-----------|------|
| User 서비스 | 매핑 테이블 | 엔티티-파일 관계 관리 |
| Attachment 서비스 | 파일 엔티티 | 파일 저장 관리 |

## 수정 방식: 전체 교체

클라이언트가 **유지할 파일 ID 목록 전체**를 전송합니다.

### 요청

```json
PUT /posts/{postId}
{
  "title": "제목",
  "content": "내용",
  "attachmentFileIds": [102, 100, 103]
}
```

- 배열 순서 = 표시 순서 (displayOrder)

### 서버 처리

1. 기존 매핑 전체 Hard Delete
2. 새 매핑 전체 Insert

```java
@Transactional
public void updateAttachments(Long postId, List<Long> attachmentFileIds) {
    postAttachmentRepository.deleteByPostId(postId);
    
    List<PostAttachment> attachments = IntStream.range(0, attachmentFileIds.size())
        .mapToObj(i -> PostAttachment.builder()
            .postId(postId)
            .attachmentFileId(attachmentFileIds.get(i))
            .displayOrder(i)
            .build())
        .toList();
    
    postAttachmentRepository.saveAll(attachments);
}
```

## 삭제 정책

| 대상 | 방식 | 비고 |
|------|------|------|
| 매핑 테이블 | Hard Delete | 관계 정보일 뿐, 이력 불필요 |
| 파일 엔티티 | 삭제 안 함 | 스토리지 비용 낮음, 추후 정책 검토 |