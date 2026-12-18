package com.qianyan.assistant.agent.tool;

import com.qianyan.assistant.config.MailProperties;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * 邮件发送工具（有副作用动作）：
 * - 收件人白名单校验（白名单非空时强制）；
 * - requireConfirm=true 时，必须用户在对话中明确确认后 Agent 才能传 confirmed=true。
 */
@Component
public class MailTool {

    private static final Logger log = LoggerFactory.getLogger(MailTool.class);

    private final JavaMailSender mailSender;
    private final MailProperties props;

    public MailTool(JavaMailSender mailSender, MailProperties props) {
        this.mailSender = mailSender;
        this.props = props;
    }

    @Tool(name = "send_email",
            description = "发送电子邮件。仅在用户明确要求发邮件时使用；发送前必须获得用户明确确认（confirmed=true）。")
    public String sendEmail(
            @P("收件人邮箱地址") String to,
            @P("邮件主题") String subject,
            @P("邮件正文") String body,
            @P("用户是否已在对话中明确确认发送：true=已确认，false=未确认") boolean confirmed) {

        if (!props.whitelist().isEmpty() && !props.whitelist().contains(to)) {
            return "发送被拒绝：收件人 " + to + " 不在白名单内。";
        }
        if (props.requireConfirm() && !confirmed) {
            return "尚未发送。请先向用户复述收件人、主题与正文，获得明确确认后再以 confirmed=true 调用。";
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(props.from());
            msg.setTo(to);
            msg.setSubject(subject);
            msg.setText(body);
            mailSender.send(msg);
            log.info("邮件已发送 to={} subject={}", to, subject);
            return "邮件已成功发送给 " + to + "。";
        } catch (Exception e) {
            log.error("邮件发送失败 to={}", to, e);
            return "邮件发送失败：" + e.getMessage() + "。请告知用户稍后重试。";
        }
    }
}