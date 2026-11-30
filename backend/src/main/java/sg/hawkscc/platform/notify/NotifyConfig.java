package sg.hawkscc.platform.notify;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class NotifyConfig {

    @Bean
    PushGateway pushGateway(@Value("${hawks.push.transport:expo}") String transport,
                            @Value("${hawks.push.expo-access-token:}") String accessToken) {
        return switch (transport) {
            case "expo" -> new ExpoPushGateway(accessToken);
            case "outbox" -> new OutboxPushGateway();
            default -> throw new IllegalStateException("hawks.push.transport must be expo or outbox, not " + transport);
        };
    }
}
