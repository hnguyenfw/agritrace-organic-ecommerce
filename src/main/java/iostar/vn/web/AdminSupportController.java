package iostar.vn.web;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@PreAuthorize("hasRole('ADMIN')")
public class AdminSupportController {

	@GetMapping("/admin/ho-tro")
	public String supportInbox() {
		return "admin/support";
	}
}
