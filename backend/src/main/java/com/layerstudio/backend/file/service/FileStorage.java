package com.layerstudio.backend.file.service;

import com.layerstudio.backend.file.dto.StoredFile;
import org.springframework.web.multipart.MultipartFile;

public interface FileStorage {

    StoredFile storeImage(MultipartFile file);

    /**
     * 이 스토리지가 발급한 파일 URL인지 확인한다.
     *
     * <p>업로드된 URL을 그대로 저장했다가 화면에 {@code <img src>}로 렌더링하는 곳에서,
     * 사용자가 임의의 URL을 밀어 넣지 못하게 막는 데 쓴다. 판정 기준을 호출부가 아니라
     * 스토리지 구현이 갖는 이유는, 발급 형태를 아는 쪽이 여기이기 때문이다 —
     * local/s3 전환이나 설정 변경에도 검증이 자동으로 따라간다.
     */
    boolean isIssuedUrl(String url);
}
