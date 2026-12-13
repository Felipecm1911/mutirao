package br.com.mutirao.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import br.com.mutirao.TestcontainersConfiguration;

/** Servidor de verdade (porta aleatória): login por HTTP e WebSocket com o cookie da sessão. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = { "app.rate.signups-per-hour=100000", "app.public-url=http://localhost:5186" })
@Import(TestcontainersConfiguration.class)
class RealtimeIT {

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    RealtimeHub hub;

    /** Cliente HTTP com cookies (sessão + XSRF-TOKEN), como um navegador. */
    private final class Browser {
        final CookieManager cookies = new CookieManager();
        final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();
        String id;

        String call(String method, String path, String json) throws Exception {
            String xsrf = cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("XSRF-TOKEN"))
                    .map(java.net.HttpCookie::getValue).findFirst().orElse("");
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .header("Content-Type", "application/json").header("X-XSRF-TOKEN", xsrf)
                    .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
            HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() >= 400) throw new AssertionError(method + " " + path + " → " + r.statusCode() + " " + r.body());
            return r.body();
        }

        Browser signup() throws Exception {
            call("GET", "/api/auth/csrf", null);
            String email = "rt" + UUID.randomUUID().toString().substring(0, 8) + "@teste.com";
            id = field(call("POST", "/api/auth/signup",
                    "{\"name\":\"RT\",\"email\":\"%s\",\"password\":\"senha-forte-123\"}".formatted(email)), "id");
            return this;
        }

        WebSocket connect(String origin, BlockingQueue<String> inbox) {
            String session = cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("SESSION"))
                    .map(java.net.HttpCookie::getValue).findFirst().orElseThrow();
            return http.newWebSocketBuilder().header("Cookie", "SESSION=" + session).header("Origin", origin)
                    .buildAsync(URI.create("ws://localhost:" + port + "/ws"), new WebSocket.Listener() {
                        @Override
                        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
                            inbox.add(data.toString());
                            ws.request(1);
                            return null;
                        }
                    }).join();
        }
    }

    private static String field(String json, String name) {
        Matcher m = Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(json);
        if (!m.find()) throw new AssertionError("sem " + name + " em " + json);
        return m.group(1);
    }

    private void awaitConnected(String userId) throws InterruptedException {
        for (int i = 0; i < 50 && hub.connections(UUID.fromString(userId)) == 0; i++) Thread.sleep(50);
    }

    @Test
    void quemEstaNoProjetoRecebeOAvisoQuemNaoEstaNao() throws Exception {
        Browser ana = new Browser().signup();
        Browser bia = new Browser().signup();
        Browser estranho = new Browser().signup();
        String org = field(ana.call("POST", "/api/orgs", "{\"name\":\"RT\"}"), "id");
        String project = field(ana.call("POST", "/api/orgs/" + org + "/projects", "{\"key\":\"RT\",\"name\":\"Tempo real\"}"), "id");
        jdbc.update("insert into org_member (org_id, user_id, role) values (?::uuid, ?::uuid, 'MEMBER')", org, bia.id);
        ana.call("PUT", "/api/projects/" + project + "/members/" + bia.id, "{\"role\":\"VIEWER\"}");

        BlockingQueue<String> biaInbox = new LinkedBlockingQueue<>();
        BlockingQueue<String> strangerInbox = new LinkedBlockingQueue<>();
        bia.connect("http://localhost:5186", biaInbox);
        estranho.connect("http://localhost:5186", strangerInbox);
        awaitConnected(bia.id);
        awaitConnected(estranho.id);

        String task = field(ana.call("POST", "/api/projects/" + project + "/tasks",
                "{\"title\":\"Ao vivo\",\"priority\":\"LOW\",\"assigneeIds\":[\"%s\"]}".formatted(bia.id)), "id");

        // a Bia recebe o aviso do projeto e o da notificação (foi atribuída)
        String first = biaInbox.poll(5, TimeUnit.SECONDS);
        String second = biaInbox.poll(5, TimeUnit.SECONDS);
        assertThat(first + second).contains("\"projectId\":\"" + project + "\"").contains("\"taskId\":\"" + task + "\"")
                .contains("\"type\":\"notification\"");
        assertThat(strangerInbox.poll(500, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void sairFechaOWebSocket() throws Exception {
        Browser ana = new Browser().signup();
        ana.connect("http://localhost:5186", new LinkedBlockingQueue<>());
        awaitConnected(ana.id);
        ana.call("POST", "/api/auth/logout", null);
        hub.closeExpired();
        for (int i = 0; i < 50 && hub.connections(UUID.fromString(ana.id)) > 0; i++) Thread.sleep(50);
        assertThat(hub.connections(UUID.fromString(ana.id))).isZero();
    }

    @Test
    void semSessaoOuDeOutraOrigemNaoConecta() throws Exception {
        Browser ana = new Browser().signup();
        assertThatThrownBy(() -> ana.connect("https://site-malicioso.example", new LinkedBlockingQueue<>()))
                .hasCauseInstanceOf(java.net.http.WebSocketHandshakeException.class);
        HttpClient anon = HttpClient.newHttpClient();
        assertThatThrownBy(() -> anon.newWebSocketBuilder().header("Origin", "http://localhost:5186")
                .buildAsync(URI.create("ws://localhost:" + port + "/ws"), new WebSocket.Listener() {}).join())
                .hasCauseInstanceOf(java.net.http.WebSocketHandshakeException.class);
        Thread.sleep(100);
        assertThat(hub.connections(UUID.fromString(ana.id))).isZero();
    }
}
