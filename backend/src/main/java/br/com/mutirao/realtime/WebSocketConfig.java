package br.com.mutirao.realtime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor;

/**
 * /ws exige sessão (regra geral do SecurityConfig). O cookie de sessão vai sozinho no aperto de mão, então a origem
 * é conferida: outro site não abre um WebSocket em nome de quem está logado.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocket
class WebSocketConfig implements WebSocketConfigurer {

    private final RealtimeHub hub;
    private final String[] origins;

    WebSocketConfig(RealtimeHub hub, @Value("${app.public-url}") String publicUrl,
            @Value("${app.extra-ws-origins:}") String[] extraOrigins) {
        this.hub = hub;
        String[] all = new String[extraOrigins.length + 1];
        all[0] = publicUrl.replaceAll("/+$", "");
        System.arraycopy(extraOrigins, 0, all, 1, extraOrigins.length);
        this.origins = all;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // guarda o id da sessão HTTP na conexão: o hub fecha o WebSocket quando a sessão acaba (logout, troca de senha)
        registry.addHandler(hub, "/ws").setAllowedOrigins(origins).addInterceptors(new HttpSessionHandshakeInterceptor());
    }
}
