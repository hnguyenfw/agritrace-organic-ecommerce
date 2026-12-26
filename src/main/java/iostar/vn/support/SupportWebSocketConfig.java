package iostar.vn.support;

import iostar.vn.config.HybridProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class SupportWebSocketConfig implements WebSocketMessageBrokerConfigurer {

	private static final long HEARTBEAT_INTERVAL_MS = 10_000L;

	private final SupportHandshakeInterceptor handshakeInterceptor;
	private final SupportStompChannelInterceptor stompChannelInterceptor;
	private final SupportWebSocketSessionRegistry sessionRegistry;
	private final HybridProperties hybridProperties;
	private final JsonMapper jsonMapper;

	@Bean(name = "supportBrokerTaskScheduler")
	public ThreadPoolTaskScheduler supportBrokerTaskScheduler() {
		ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
		scheduler.setPoolSize(1);
		scheduler.setThreadNamePrefix("support-ws-heartbeat-");
		scheduler.initialize();
		return scheduler;
	}

	@Override
	public void registerStompEndpoints(StompEndpointRegistry registry) {
		registry.addEndpoint("/ws/support")
				.setAllowedOriginPatterns(allowedOriginPatterns())
				.addInterceptors(handshakeInterceptor);
	}

	@Override
	public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
		registration.addDecoratorFactory(sessionRegistry);
	}

	@Override
	public void configureClientInboundChannel(ChannelRegistration registration) {
		registration.interceptors(stompChannelInterceptor);
	}

	@Override
	public void configureMessageBroker(MessageBrokerRegistry registry) {
		registry.enableSimpleBroker("/topic", "/queue")
				.setHeartbeatValue(new long[] { HEARTBEAT_INTERVAL_MS, HEARTBEAT_INTERVAL_MS })
				.setTaskScheduler(supportBrokerTaskScheduler());
		registry.setApplicationDestinationPrefixes("/app");
		registry.setUserDestinationPrefix("/user");
	}

	@Override
	public boolean configureMessageConverters(List<MessageConverter> messageConverters) {
		messageConverters.add(new JacksonJsonMessageConverter(jsonMapper));
		return false;
	}

	private String[] allowedOriginPatterns() {
		Set<String> origins = new LinkedHashSet<>();
		String baseUrl = hybridProperties.getBaseUrl();
		if (baseUrl != null && !baseUrl.isBlank()) {
			try {
				URI uri = URI.create(baseUrl.trim());
				if (uri.getScheme() != null && uri.getHost() != null) {
					String origin = uri.getScheme() + "://" + uri.getHost()
							+ (uri.getPort() != -1 ? ":" + uri.getPort() : "");
					origins.add(origin);
				}
			} catch (IllegalArgumentException ignored) {
				// Fall back to localhost patterns only if baseUrl is malformed
			}
		}
		origins.add("http://localhost:*");
		origins.add("http://127.0.0.1:*");
		return origins.toArray(String[]::new);
	}
}
