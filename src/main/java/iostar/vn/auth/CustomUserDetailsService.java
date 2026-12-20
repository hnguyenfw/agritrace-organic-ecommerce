package iostar.vn.auth;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

	private final UserRepository userRepository;

	@Override
	@Transactional(readOnly = true)
	public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
		String normalized = AuthService.normalizeEmail(username);
		User user = userRepository.findByEmailIgnoreCase(normalized)
				.orElseThrow(() -> new UsernameNotFoundException("Không tìm thấy tài khoản với email: " + normalized));
		return CustomUserDetails.from(user);
	}
}
