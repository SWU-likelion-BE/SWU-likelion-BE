package com.afterme.backend.handover.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

@Slf4j
@Service
public class HandoverInvitationMailer {

    private final ObjectProvider<JavaMailSender> mailSenders;
    private final String from;
    private final String inviteUrl;

    public HandoverInvitationMailer(
            ObjectProvider<JavaMailSender> mailSenders,
            @Value("${afterme.invitation.mail.from:}") String from,
            @Value("${afterme.invitation.mail.invite-url:https://after-me-swu.vercel.app/invite}") String inviteUrl
    ) {
        this.mailSenders = mailSenders;
        this.from = from;
        this.inviteUrl = inviteUrl;
    }

    public boolean send(String email, String code) {
        JavaMailSender mailSender = mailSenders.getIfAvailable();
        if (mailSender == null || from.isBlank()) {
            log.warn("후임자 초대 메일 발송 설정이 없습니다.");
            return false;
        }

        try {
            String link = UriComponentsBuilder.fromUriString(inviteUrl)
                    .replaceQueryParam("code", code)
                    .build()
                    .toUriString();

            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(email);
            message.setSubject("[After.Me] 인수인계 후임자 초대");
            message.setText("""
                    After.Me 인수인계에 후임자로 초대되었습니다.

                    초대 코드: %s
                    참여 링크: %s

                    초대받은 이 이메일로 가입하거나 로그인해야 참여할 수 있습니다.
                    """.formatted(code, link));
            mailSender.send(message);
            return true;
        } catch (MailException | IllegalArgumentException exception) {
            log.warn("후임자 초대 메일 발송 실패 type={}", exception.getClass().getSimpleName());
            return false;
        }
    }
}
