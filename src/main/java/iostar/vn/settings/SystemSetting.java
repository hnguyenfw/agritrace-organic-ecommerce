package iostar.vn.settings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "system_settings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SystemSetting {

	@Id
	@Column(name = "setting_key", length = 80, nullable = false)
	private String settingKey;

	@Column(name = "setting_value", length = 1000, nullable = false)
	private String settingValue;

	@Column(name = "group_code", length = 16, nullable = false)
	private String groupCode;

	@Column(name = "description", length = 500)
	private String description;

	@Column(name = "updated_by", length = 180)
	private String updatedBy;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;
}
