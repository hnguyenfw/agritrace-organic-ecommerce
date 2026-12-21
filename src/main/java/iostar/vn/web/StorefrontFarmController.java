package iostar.vn.web;

import iostar.vn.farm.CertificationStatus;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmCertification;
import iostar.vn.farm.FarmService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequiredArgsConstructor
public class StorefrontFarmController {

	private final FarmService farmService;

	@GetMapping("/nong-trai")
	public String farms(Model model) {
		List<Farm> farms = farmService.listFarms(true);
		Map<Long, List<FarmCertification>> activeCertsByFarm = new LinkedHashMap<>();
		for (Farm farm : farms) {
			List<FarmCertification> active = farmService.listCertifications(farm.getId()).stream()
					.filter(c -> c.getStatus() == CertificationStatus.ACTIVE)
					.toList();
			activeCertsByFarm.put(farm.getId(), active);
		}
		model.addAttribute("farms", farms);
		model.addAttribute("certsByFarm", activeCertsByFarm);
		return "storefront/farms";
	}
}
