package iostar.vn;

import iostar.vn.config.HybridProperties;
import iostar.vn.config.TimeConfig;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.TimeZone;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(HybridProperties.class)
public class VnApplication {

	public static void main(String[] args) {
		TimeZone.setDefault(TimeZone.getTimeZone(TimeConfig.APP_ZONE));
		SpringApplication.run(VnApplication.class, args);
	}

}
