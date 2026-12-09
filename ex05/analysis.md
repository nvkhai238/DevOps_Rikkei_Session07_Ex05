# Phân tích sự cố CI: UnsupportedClassVersionError ở notification-service

## 1. Hiện tượng

Pipeline CI báo lỗi ở bước build:

```
UnsupportedClassVersionError: class file has been compiled by a more recent version of the Java Runtime
(class file version 65.0), this version of the Java Runtime only recognizes class file versions up to 61.0
```

Trên máy lập trình viên, project build và chạy bình thường bằng Java 21.

## 2. Phân tích nguyên nhân

### 2.1. "Class file version" là gì

Trình biên dịch `javac` ghi một số hiệu phiên bản (major version) vào phần đầu của mọi file `.class`. Khi JVM nạp một class, nó đọc số này trước tiên. JVM chỉ nạp được class có major version nhỏ hơn hoặc bằng phiên bản của chính nó (tương thích ngược). Gặp class mới hơn, JVM từ chối ngay và ném `UnsupportedClassVersionError`. Lỗi này xảy ra lúc nạp class, trước khi chạy dòng code nào.

Từ Java 5 trở đi, quy tắc là `major version = phiên bản Java + 44`:

| Phiên bản Java | Class file major version |
|----------------|--------------------------|
| Java 8 | 52 |
| Java 11 (LTS) | 55 |
| Java 17 (LTS) | 61 |
| Java 21 (LTS) | 65 |
| Java 25 (LTS) | 69 |

Nguồn: Java Virtual Machine Specification, mục 4.1 "The ClassFile Structure", bảng 4.1-A (Java SE 21 Edition), https://docs.oracle.com/javase/specs/jvms/se21/html/jvms-4.html#jvms-4.1

Đọc thông báo lỗi:
- `class file version 65.0`: class được biên dịch bởi Java 21.
- `only recognizes ... up to 61.0`: JVM đang chạy là Java 17.

Như vậy code được biên dịch cho Java 21 nhưng lại chạy trên Java 17. Lỗi không nằm ở code mà ở sự không đồng nhất phiên bản giữa môi trường biên dịch và môi trường chạy.

### 2.2. Tại sao máy lập trình viên không lỗi, còn CI thì lỗi

| | Máy lập trình viên | Runner GitHub Actions |
|---|---|---|
| JDK | Java 21, cài sẵn và được IDE/Gradle chọn | Do `actions/setup-java` quyết định. Workflow đang ghi `java-version: '17'`, tức là còn giữ cấu hình cũ. |
| Biên dịch | Java 21 tạo class version 65 | Ra class version 65: code dùng toolchain hoặc `--release 21`, hoặc một artifact/thư viện build sẵn bằng Java 21 |
| Chạy (test, bootRun, java -jar) | Java 21 đọc được 65 | Java 17 chỉ đọc được tới 61, nên lỗi |

Trên máy local, môi trường biên dịch và môi trường chạy là cùng một JDK 21, nên không bao giờ lệch nhau. CI là một máy khác, và phiên bản Java ở đó được khai báo riêng trong file YAML. Khi dự án nâng lên Java 21 mà không ai cập nhật `ci.yml`, hai nơi bắt đầu lệch nhau. Đây là lỗi kiểu "works on my machine": phiên bản Java được khai báo ở hai chỗ độc lập, máy dev và YAML, và chẳng có gì buộc hai chỗ phải giống nhau.

### 2.3. Tái hiện thực tế

Tôi tái hiện trong lab Ubuntu 24.04 có cả JDK 17 và JDK 21 (xem `lab_unsupported_class_version.png` và `run-output.txt`):

1. `./gradlew bootJar` với toolchain Java 21. `javap -v` trên class trong jar cho ra `major version: 65`.
2. `java -jar` bằng Java 17 thì lỗi y hệt thông báo của CI: `(class file version 65.0), this version of the Java Runtime only recognizes class file versions up to 61.0`, exit code 1.
3. Cùng file jar đó chạy bằng Java 21 thì khởi động bình thường, và `/api/notifications/ping` trả về `"java":"21.0.13.1..."`.

## 3. Giải pháp

### 3.1. Vị trí cần sửa trong ci.yml

Lỗi nằm ở bước `actions/setup-java`, tham số `java-version`:

```yaml
# Trước: CI vẫn cài Java 17, trong khi project đã lên Java 21
- name: Setup Java
  uses: actions/setup-java@v6
  with:
    java-version: '17'
    distribution: 'temurin'
```

```yaml
# Sau: CI dùng cùng phiên bản Java với môi trường phát triển
- name: Setup Java
  uses: actions/setup-java@v6
  with:
    java-version: '21'
    distribution: 'temurin'
```

`actions/setup-java` cài JDK theo `java-version` và đặt `JAVA_HOME`/`PATH` trỏ vào JDK đó. Mọi bước sau đều chạy trên JDK này: Gradle, test, `java -jar`. Đổi thành `'21'` thì môi trường chạy trên CI đọc được class version 65 (tài liệu: https://github.com/actions/setup-java).

### 3.2. Phòng tránh lặp lại: một nguồn sự thật duy nhất

Chỉ sửa `'17'` thành `'21'` thì lần nâng phiên bản sau sẽ lại quên. Cách bền vững là khai báo phiên bản Java ở đúng một file, rồi cho cả Gradle lẫn CI cùng đọc file đó. Repo này áp dụng cách ấy và đã chạy thành công:

`ex05/notification-service/.java-version`:

```
21
```

`build.gradle`: toolchain đọc cùng file đó, nên mọi người build local đều biên dịch với đúng phiên bản.

```groovy
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(file('.java-version').text.trim() as int)
    }
}
```

`.github/workflows/ci.yml`: `setup-java` hỗ trợ sẵn `java-version-file`.

```yaml
- name: Setup Java from .java-version
  uses: actions/setup-java@v6
  with:
    java-version-file: ex05/notification-service/.java-version
    distribution: 'temurin'
    cache: 'gradle'
```

Muốn nâng lên Java 25 thì chỉ cần sửa một dòng trong `.java-version`; build local và CI sẽ đổi cùng lúc.

Workflow có thêm hai bước kiểm tra để lỗi lộ ra sớm, kèm thông báo dễ hiểu:
- In `java -version` và đọc `major version` của class trong jar bằng `javap`.
- Smoke test: chạy `java -jar` bằng chính JDK của CI rồi gọi `/api/notifications/ping`. Nếu biên dịch và chạy lệch phiên bản, bước này sẽ fail ngay trên CI thay vì để lỗi xuất hiện khi deploy.

Kết quả trên GitHub Actions (run 48429976158, `ci_success.png` và `ci_java21_log.png`):
- `Project requires Java 21`
- `openjdk version "21.0.13.1" 2026-11-17 LTS`
- `BUILD SUCCESSFUL`
- `major version: 65`
- Smoke test đạt.

### 3.3. Các biện pháp bổ sung

- Nếu Docker image chạy ứng dụng dùng `FROM eclipse-temurin:17-jre`, ứng dụng sẽ gặp đúng lỗi này khi deploy. Base image cần được nâng lên `21-jre` cùng lúc.
- Ngược lại, nếu thật sự phải chạy trên Java 17, hãy biên dịch với `--release 17` (toolchain 17) và không dùng API của Java 21.
- Ghi phiên bản Java vào README và review checklist khi nâng phiên bản LTS.

## 4. Tóm tắt

Nguyên nhân gốc: code được biên dịch bằng Java 21 (class version 65) nhưng chạy trên JDK 17 (chỉ đọc tới 61) mà CI cài theo cấu hình cũ trong `ci.yml`. Môi trường phát triển và CI lệch phiên bản Java vì phiên bản được khai báo ở hai nơi độc lập. Cách sửa: đặt `java-version: '21'` trong `actions/setup-java`. Cách tốt hơn là dùng `.java-version` làm nguồn duy nhất cho cả Gradle toolchain và `setup-java` (`java-version-file`), kèm bước kiểm tra class version và smoke test trên CI.
