package iostar.vn.payment;

public class VnpayNetworkException extends RuntimeException {

	public VnpayNetworkException(String message) {
		super(message);
	}

	public VnpayNetworkException(String message, Throwable cause) {
		super(message, cause);
	}
}
