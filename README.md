# AfterMe Backend

AfterMe는 전임자가 업무 지식을 정리하고, 후임자가 인수인계서·퀴즈·Q&A로 업무를 익히는 서비스입니다. 이 저장소는 AfterMe의 REST API와 비동기 AI 작업을 담당합니다.

**프론트엔드 레포지토리** <br>
[AfterMe Frontend 저장소](https://github.com/Sunyoungs/SWU-likelion-Project)

## 주요 기능

| 기능 | 설명 |
| --- | --- |
| 계정 및 참여 | 회원가입 시 개인 조직과 활성 멤버십을 생성합니다. 후임자는 참여 코드로 인수인계에 합류합니다. |
| 인수인계 관리 | 전임자가 인수인계를 생성하고 업무, 참고 자료, 마감일을 관리합니다. 사용자는 자신이 참여한 인수인계를 조회할 수 있습니다. |
| AI 인터뷰 및 문서 | 인터뷰 답변과 등록 자료를 바탕으로 추가 질문과 인수인계서 초안을 생성합니다. 후임자는 전임자가 공개한 문서를 열람할 수 있습니다. |
| 퀴즈 및 Q&A | 후임자는 공개 문서 기반 퀴즈에 응시하고 문서 항목에 질문을 남길 수 있습니다. 전임자가 답변하면 후임자에게 알림이 전달됩니다. |
| 진행 상태 및 완료 | 완성도 점수와 미충족 조건을 제공합니다. 전임자의 완료 요청 시 완료 요건과 양측 확인이 충족되면 즉시 완료합니다. |

## 기술 스택

Java 17 · Spring Boot · Spring Security · Spring Data JPA · PostgreSQL 17 · Flyway · Gradle · Docker · GitHub Actions

## 로컬 실행

1. 저장소 루트에서 `.env.example`을 `.env`로 복사합니다. `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`을 설정합니다. `JWT_SECRET`은 32바이트 이상의 로컬 개발용 값을 사용합니다.
2. Docker를 실행한 뒤 PostgreSQL을 시작합니다.

   ```bash
   docker compose up -d postgres
   ```

3. IntelliJ에서 `AftermeBackendApplication`의 활성 프로필을 `local`로 설정하고, 위 환경변수 네 개를 실행 구성에도 등록합니다. 앱은 `localhost:15432`의 PostgreSQL에 연결합니다.
4. 애플리케이션을 실행하고 [Swagger UI](http://localhost:8080/swagger-ui/index.html)에서 API를 확인합니다.

AI 작업을 실행하려면 앱 실행 환경에 `OPENAI_API_KEY`를 추가합니다. 애플리케이션과 DB를 모두 종료하려면 IntelliJ에서 앱을 중지한 뒤 `docker compose down`을 실행합니다. DB 데이터는 Docker 볼륨에 유지됩니다.

## 테스트

전용 PostgreSQL 테스트 DB를 준비한 뒤 `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `JWT_SECRET`을 설정합니다.

```bash
./gradlew test
```

Windows에서는 `.\gradlew.bat test`를 실행합니다. Flyway가 적용한 스키마와 JPA 매핑을 검증하려면 `SPRING_JPA_HIBERNATE_DDL_AUTO=validate`를 설정합니다.

## 문서

| 문서 | 내용 |
| --- | --- |
| [API 연동 참고](docs/api-reference.md) | 인증, 공통 응답·오류, 퀴즈, Q&A 및 완료 API 계약 |
| [학습 기능 연동](docs/learning-integration.md) | 퀴즈, 체크리스트, 완성도 및 완료 흐름 |
| [요구사항과 구현 범위](docs/requirements.md) | 기능별 요구사항과 구현 상태 |
| [문제 해결](docs/troubleshooting.md) | 개발 및 실행 중 발생하는 문제 |
| [기여 가이드](https://github.com/SWU-likelion-BE/SWU-likelion-BE/blob/main/CONTRIBUTING.md) | 브랜치, 커밋 및 PR 규칙 |

일반 작업 PR은 `develop`을 대상으로 합니다. 릴리스 PR이 `main`에 머지되면 GitHub Actions가 검증을 거쳐 EC2에 배포합니다.
