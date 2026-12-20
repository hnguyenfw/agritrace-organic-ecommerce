package iostar.vn.mail;

import iostar.vn.config.HybridProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class MailService {

	private final MailLogRepository mailLogRepository;
	private final HybridProperties hybridProperties;
	private final ObjectProvider<JavaMailSender> mailSenderProvider;
	private final Clock clock;

	@Transactional
	public MailLog send(String toEmail, String subject, String body) {
		String configuredMode = hybridProperties.getMail().getMode();
		MailMode mode = "smtp".equalsIgnoreCase(configuredMode) ? MailMode.SMTP : MailMode.SIMULATOR;
		String fromEmail = hybridProperties.getMail().getFrom();
		String safeTo = toEmail != null ? toEmail.trim() : "";
		String safeSubject = truncate(subject != null ? subject : "", 255);
		String safeBody = truncate(body != null ? body : "", 4000);
		LocalDateTime now = LocalDateTime.now(clock);

		MailStatus status;
		String errorMessage = null;

		if (mode == MailMode.SIMULATOR) {
			status = MailStatus.LOGGED;
			log.info("[MailSimulator] Logged email to={} subject=\"{}\"", safeTo, safeSubject);
		} else {
			JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
			if (mailSender == null) {
				status = MailStatus.FAILED;
				errorMessage = "JavaMailSender bean is not configured for SMTP mode";
				log.error("[MailSMTP] Cannot send email to={}: {}", safeTo, errorMessage);
			} else {
				try {
					SimpleMailMessage message = new SimpleMailMessage();
					message.setFrom(fromEmail);
					message.setTo(safeTo);
					message.setSubject(safeSubject);
					message.setText(safeBody);
					mailSender.send(message);
					status = MailStatus.SENT;
					log.info("[MailSMTP] Sent email to={} subject=\"{}\"", safeTo, safeSubject);
				} catch (Exception ex) {
					status = MailStatus.FAILED;
					errorMessage = truncate(ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName(), 1000);
					log.error("[MailSMTP] Failed sending email to={}: {}", safeTo, errorMessage);
				}
			}
		}

		MailLog entry = MailLog.builder()
				.toEmail(safeTo)
				.fromEmail(fromEmail)
				.subject(safeSubject)
				.body(safeBody)
				.mode(mode)
				.status(status)
				.errorMessage(errorMessage)
				.createdAt(now)
				.build();
		return mailLogRepository.save(entry);
	}

	private static String truncate(String value, int maxLength) {
		if (value.length() <= maxLength) {
			return value;
		}
		return value.substring(0, maxLength);
	}
}
