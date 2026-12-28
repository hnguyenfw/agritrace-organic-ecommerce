package iostar.vn.postpurchase;

import iostar.vn.order.OrderBatchAllocation;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
		name = "complaint_batches",
		indexes = {
				@Index(name = "idx_complaint_batches_allocation", columnList = "allocation_id")
		}
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ComplaintBatch {

	@EmbeddedId
	private ComplaintBatchId id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@MapsId("complaintId")
	@JoinColumn(name = "complaint_id", nullable = false)
	private OrderComplaint complaint;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@MapsId("allocationId")
	@JoinColumn(name = "allocation_id", nullable = false)
	private OrderBatchAllocation allocation;

	public static ComplaintBatch of(OrderComplaint complaint, OrderBatchAllocation allocation) {
		ComplaintBatchId key = new ComplaintBatchId(
				complaint != null ? complaint.getId() : null,
				allocation != null ? allocation.getId() : null
		);
		return ComplaintBatch.builder()
				.id(key)
				.complaint(complaint)
				.allocation(allocation)
				.build();
	}
}
