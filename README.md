# AfterMe Backend

AfterMe는 전임자가 업무 지식을 정리하고, 후임자가 인수인계서·퀴즈·Q&A로 업무를 익히는 서비스입니다. <br>
이 저장소는 AfterMe의 REST API와 비동기 AI 작업을 담당합니다.

**서비스 URL** <br>
[AfterMe](https://after-me-swu.vercel.app/) <br>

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

## 주요 기능 흐름

1. **인수인계 업무 정리** — 전임자가 인수인계 프로젝트를 만들고, 업무별 설명과 첨부 자료를 정리합니다.
2. **인수인계 문서 공개** — 전임자가 문서 초안을 검토하고 공개하면, 후임자가 문서와 연결된 첨부 자료를 열람할 수 있습니다.
3. **후임자 학습 및 질문** — 후임자가 공개 문서를 읽고 체크리스트를 완료한 뒤, 문서 기반 AI 퀴즈에 응시합니다. 궁금한 점은 문서 섹션별로 질문하고 전임자의 답변을 확인합니다.
4. **인수인계 완료** — 전임자가 완료를 요청하면 서버가 완료 요건을 검증합니다. 양측 본인 확인까지 마쳤다면 즉시 완료하고, 확인이 남아 있다면 요청을 대기 상태로 둡니다. 전임자가 대기 중인 요청을 확정할 때 서버는 요건과 양측 확인을 다시 검증하고 완료 이력을 남깁니다.

## 프로젝트 구조

백엔드 코드는 기능별 패키지로 구성합니다.

| 경로 | 역할 |
| --- | --- |
| `src/main/java/com/afterme/backend/auth`, `user`, `organization` | 인증, 사용자, 조직과 멤버십 |
| `handover`, `handovertask`, `handoverdocument` | 인수인계 프로젝트, 업무와 첨부 자료, 문서 버전 관리 |
| `interview`, `documentgeneration`, `ai` | 인터뷰, 초안 생성, 비동기 AI 작업 처리 |
| `quiz`, `checklist`, `qa`, `notification`, `completion` | 후임자 학습, 질의응답, 알림, 완성도와 완료 처리 |
| `global` | 보안 설정, 공통 응답과 예외 처리 |
| `src/main/resources` | 실행 환경별 설정과 `db/migration`의 Flyway 마이그레이션 |
| `src/test` | 백엔드 테스트 |

## 기술 스택

### Backend
![Java 17](https://img.shields.io/badge/Java-17-ED8B00?style=flat-square)
![Spring Boot 4.0.8](https://img.shields.io/badge/Spring%20Boot-4.0.8-6DB33F?style=flat-square&logo=springboot&logoColor=white)
![Spring Data JPA](https://img.shields.io/badge/Spring%20Data%20JPA-6DB33F?style=flat-square&logo=spring&logoColor=white)
![Spring Security](https://img.shields.io/badge/Spring%20Security-6DB33F?style=flat-square&logo=springsecurity&logoColor=white)
![JWT](https://img.shields.io/badge/JWT-000000?style=flat-square&logo=jsonwebtokens&logoColor=white)

### Database
![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL-17-4169E1?style=flat-square&logo=postgresql&logoColor=white)
![Flyway](https://img.shields.io/badge/Flyway-CC0200?style=flat-square&logo=flyway&logoColor=white)

### API 문서 · AI
![Swagger UI](https://img.shields.io/badge/Swagger%20UI-85EA2D?style=flat-square&logo=swagger&logoColor=black)
![OpenAI API](https://img.shields.io/badge/OpenAI%20API-412991?style=flat-square)

### 빌드 · 로컬 개발
![Gradle](https://img.shields.io/badge/Gradle-02303A?style=flat-square&logo=gradle&logoColor=white)
![Docker Compose](https://img.shields.io/badge/Docker%20Compose-2496ED?style=flat-square&logo=docker&logoColor=white)

## 백엔드 설계 포인트

- **퀴즈 응시 당시의 기준 보존** — 응시마다 문항 구성과 커트라인을 저장합니다. 문서나 프로젝트 기준이 바뀌어도 이전 응시 결과를 당시 기준으로 조회할 수 있습니다.
- **문서 버전과 Q&A 연결** — 질문을 등록 당시의 공개 문서 섹션에 연결합니다. 새 버전이 공개된 뒤에도 질문이 어떤 내용을 바탕으로 작성됐는지 확인할 수 있습니다.
- **트랜잭셔널 아웃박스 기반 알림** — 질문·답변과 알림 이벤트를 같은 트랜잭션에 저장합니다. 워커가 이벤트를 비동기로 처리하며, 수신자와 이벤트의 조합으로 중복 알림을 방지합니다.
- **완료 확정 시 요건 재검증** — 완료 요청 후에도 질문 상태나 통과 기준이 바뀔 수 있으므로, 전임자가 대기 중인 요청을 확정할 때 요건을 다시 검증합니다. 프로젝트 상태 변경과 완료·감사 이력은 같은 트랜잭션에 저장합니다.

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

## 배포 방식

프론트엔드는 Vercel에서 제공하고, 백엔드는 AWS EC2에서 Docker Compose로 실행합니다.

1. `main`에 변경이 푸시되면 GitHub Actions가 테스트와 Docker 스모크 테스트를 실행합니다. 문서만 변경한 푸시는 자동 배포에서 제외됩니다. GitHub Actions에서 `main`을 선택하면 수동으로도 재배포할 수 있습니다.
2. 검증을 통과하면 백엔드 Docker 이미지를 빌드하고 커밋 SHA와 `latest` 태그를 붙여 GitHub Container Registry(GHCR)에 게시합니다.
3. EC2는 해당 커밋의 이미지를 내려받아 [운영 Compose 설정](docker-compose.prod.yml)으로 Spring Boot 앱과 PostgreSQL을 실행합니다. 운영 환경변수는 EC2의 `~/app/.env`에서 관리합니다.
4. EC2의 [Nginx](deploy/nginx/afterme.conf)가 외부 요청을 백엔드로 전달합니다. 배포 워크플로는 서버 내부와 Nginx 경유 경로에서 `/actuator/health`를 확인합니다.

자동 배포 설정은 [GitHub Actions 워크플로](.github/workflows/deploy.yml)에서 확인할 수 있습니다.

## 문서

| 문서 | 내용 |
| --- | --- |
| [API 연동 참고](docs/api-reference.md) | 인증, 공통 응답·오류, 퀴즈, Q&A 및 완료 API 계약 |
| [학습 기능 연동](docs/learning-integration.md) | 퀴즈, 체크리스트, 완성도 및 완료 흐름 |
| [요구사항과 구현 범위](docs/requirements.md) | 기능별 요구사항과 구현 상태 |
| [문제 해결](docs/troubleshooting.md) | 개발 및 실행 중 발생하는 문제 |
| [기여 가이드](https://github.com/SWU-likelion-BE/SWU-likelion-BE/blob/main/CONTRIBUTING.md) | 브랜치, 커밋 및 PR 규칙 |

일반 작업 PR은 `develop`을 대상으로 합니다.
