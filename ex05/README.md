# Bài 5: Phân tích lỗi UnsupportedClassVersionError và khắc phục CI (notification-service)

Repo: https://github.com/nvkhai238/DevOps_Rikkei_Session07_Ex05

Bài phân tích chính nằm trong [analysis.md](analysis.md).

## Nội dung repo

```
.github/workflows/ci.yml             # CI đã sửa, đọc phiên bản Java từ .java-version
ex05/analysis.md                     # bài phân tích nguyên nhân và giải pháp
ex05/notification-service/           # Spring Boot 4.2, Java 21
  .java-version                      # "21", nguồn duy nhất cho Gradle toolchain và setup-java
```

## Kiểm chứng

- Tái hiện lỗi trong lab Ubuntu 24.04: biên dịch bằng Java 21 rồi chạy bằng Java 17 cho ra đúng thông báo `class file version 65.0 ... up to 61.0`; chạy bằng Java 21 thì thành công. Lúc chạy thử này, `build.gradle` còn ghi cứng `JavaLanguageVersion.of(21)`; sau đó tôi chuyển sang đọc từ `.java-version`.
- CI trên GitHub Actions: run 48429976158 thành công, gồm Java 21, test, bootJar, kiểm tra `major version: 65` và smoke test chạy jar.

## Bằng chứng

- `lab_unsupported_class_version.png`: tái hiện lỗi và cách sửa trong lab.
- `ci_java21_log.png`: log CI với Java 21 và class version 65.
- `ci_success.png`: trang run thành công trên GitHub Actions.
- `run-output.txt`: output dạng text.
