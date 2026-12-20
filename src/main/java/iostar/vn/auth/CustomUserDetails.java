package iostar.vn.auth;

import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;

@Getter
public class CustomUserDetails implements UserDetails, Serializable {

	@Serial
	private static final long serialVersionUID = 1L;

	private final Long id;
	private final String fullName;
	private final String email;
	private final String passwordHash;
	private final Role role;
	private final boolean locked;
	private final int sessionVersion;

	public CustomUserDetails(
			Long id,
			String fullName,
			String email,
			String passwordHash,
			Role role,
			boolean locked,
			int sessionVersion
	) {
		this.id = id;
		this.fullName = fullName;
		this.email = email;
		this.passwordHash = passwordHash;
		this.role = role;
		this.locked = locked;
		this.sessionVersion = sessionVersion;
	}

	public static CustomUserDetails from(User user) {
		return new CustomUserDetails(
				user.getId(),
				user.getFullName(),
				user.getEmail(),
				user.getPasswordHash(),
				user.getRole(),
				user.isLocked(),
				user.getSessionVersion()
		);
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return List.of(new SimpleGrantedAuthority(role.name()));
	}

	@Override
	public String getPassword() {
		return passwordHash;
	}

	@Override
	public String getUsername() {
		return email;
	}

	@Override
	public boolean isAccountNonExpired() {
		return true;
	}

	@Override
	public boolean isAccountNonLocked() {
		return !locked;
	}

	@Override
	public boolean isCredentialsNonExpired() {
		return true;
	}

	@Override
	public boolean isEnabled() {
		return true;
	}
}
