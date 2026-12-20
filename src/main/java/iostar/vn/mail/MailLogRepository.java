package iostar.vn.mail;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MailLogRepository extends JpaRepository<MailLog, Long> {

	List<MailLog> findByToEmailIgnoreCaseOrderByCreatedAtDesc(String toEmail);

	List<MailLog> findTop50ByOrderByCreatedAtDesc();
}
