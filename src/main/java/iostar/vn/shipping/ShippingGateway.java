package iostar.vn.shipping;

import java.time.LocalDate;
import java.util.List;

public interface ShippingGateway {

	List<LocationOption> listProvinces();

	List<LocationOption> listDistricts(int provinceId);

	List<LocationOption> listWards(int districtId);

	GhnRateQuote quoteStandardGhn(int districtId, String wardCode, int totalWeightGrams);

	record GhnRateQuote(
			long feeVnd,
			LocalDate expectedDate,
			String serviceName
	) {
	}
}
