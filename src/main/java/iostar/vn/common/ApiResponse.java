package iostar.vn.common;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class ApiResponse<T> {

	private boolean success;
	private String code;
	private String message;
	private T data;

	public static <T> ApiResponse<T> ok(T data) {
		return new ApiResponse<>(true, "OK", "Thành công", data);
	}

	public static <T> ApiResponse<T> ok(String message, T data) {
		return new ApiResponse<>(true, "OK", message, data);
	}

	public static <T> ApiResponse<T> error(String code, String message) {
		return new ApiResponse<>(false, code, message, null);
	}
}
