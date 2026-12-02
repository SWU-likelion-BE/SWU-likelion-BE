# 후임자 초대 메일 설정

초대 발급과 재초대는 동일한 API를 사용합니다. 코드를 DB에 저장한 후 SMTP로 메일을 발송합니다. SMTP 설정이 비어 있거나 SMTP 서버가 요청을 거부하면 API는 코드와 함께 `emailSent: false`를 반환합니다.

## 배포 환경 변수

| 변수 | 설정 |
| --- | --- |
| `INVITATION_SMTP_HOST` | 팀 SMTP 서비스의 호스트 |
| `INVITATION_SMTP_PORT` | 기본값 `587` |
| `INVITATION_SMTP_USERNAME` | SMTP 사용자 이름 |
| `INVITATION_SMTP_PASSWORD` | SMTP 비밀번호. EC2의 비공개 배포 설정에서 관리 |
| `INVITATION_SMTP_AUTH` | 기본값 `true` |
| `INVITATION_SMTP_STARTTLS` | 기본값 `true`. 운영에서 STARTTLS를 사용 |
| `INVITATION_MAIL_FROM` | SMTP 서비스에서 허용한 발신 주소 |
| `INVITATION_FRONTEND_URL` | 기본값 `https://after-me-swu.vercel.app/invite`. API가 `code` 쿼리 파라미터를 붙입니다. |

EC2의 `~/app/.env`에 운영 값을 등록하고, 운영 브랜치의 `docker-compose.prod.yml`에서 `services.app.environment`로 전달합니다. Compose의 `--env-file` 옵션은 보간에 사용되므로 다음 항목을 앱 서비스에 명시합니다.

```yaml
INVITATION_SMTP_HOST: ${INVITATION_SMTP_HOST:-}
INVITATION_SMTP_PORT: ${INVITATION_SMTP_PORT:-587}
INVITATION_SMTP_USERNAME: ${INVITATION_SMTP_USERNAME:-}
INVITATION_SMTP_PASSWORD: ${INVITATION_SMTP_PASSWORD:-}
INVITATION_SMTP_AUTH: ${INVITATION_SMTP_AUTH:-true}
INVITATION_SMTP_STARTTLS: ${INVITATION_SMTP_STARTTLS:-true}
INVITATION_MAIL_FROM: ${INVITATION_MAIL_FROM:-}
INVITATION_FRONTEND_URL: ${INVITATION_FRONTEND_URL:-https://after-me-swu.vercel.app/invite}
```

배포 후 팀 테스트 주소로 초대하여 `emailSent: true` 응답, 메일 수신, 링크에서 코드 자동 입력을 확인합니다. 같은 주소로 재초대하여 응답의 `reused: true`와 기존 코드·만료일이 유지되는지 확인합니다.
