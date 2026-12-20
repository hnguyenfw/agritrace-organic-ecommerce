package iostar.vn.config;

import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;
import java.util.TimeZone;

@Configuration
public class TimeConfig {

	public static final ZoneId APP_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

	@PostConstruct
	public void initDefaultTimeZone() {
		TimeZone.setDefault(TimeZone.getTimeZone(APP_ZONE));
	}

	@Bean
	public Clock clock() {
		return Clock.system(APP_ZONE);
	}
}
