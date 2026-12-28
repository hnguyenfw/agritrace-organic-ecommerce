package iostar.vn.postpurchase;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ComplaintImageRepository extends JpaRepository<ComplaintImage, Long> {

	List<ComplaintImage> findByComplaintIdOrderByDisplayOrderAsc(Long complaintId);

	long countByComplaintId(Long complaintId);
}
