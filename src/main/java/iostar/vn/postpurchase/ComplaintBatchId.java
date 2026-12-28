package iostar.vn.postpurchase;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class ComplaintBatchId implements Serializable {

	@Column(name = "complaint_id", nullable = false)
	private Long complaintId;

	@Column(name = "allocation_id", nullable = false)
	private Long allocationId;
}
