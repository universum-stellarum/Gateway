package br.api.universum.gateway;

import com.nimbusds.jose.util.JSONObjectUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.FileSystemResource;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

final class ConfigServerFixture implements AutoCloseable {
    private final Set<String> requests = ConcurrentHashMap.newKeySet();
    private final DisposableServer server;

    ConfigServerFixture() throws IOException {
        // Como o Config Server real: os mesmos arquivos de configurations/, e a resposta traz os que existem, por
        // prioridade: gateway-<perfil>, application-<perfil>, gateway e application (o que é comum aos dois ambientes).
        Map<String, List<Map<String, Object>>> profiles = new HashMap<>();
        for (String profile : List.of("dev", "prod")) {
            List<Map<String, Object>> sources = new ArrayList<>();
            for (String file : List.of("gateway-" + profile, "application-" + profile, "gateway", "application")) {
                if (Files.exists(Path.of("examples/config-repo/" + file + ".yaml"))) {
                    sources.add(load(file + ".yaml"));
                }
            }
            profiles.put(profile, sources);
        }
        server = HttpServer.create().host("127.0.0.1").port(0).handle((request, response) -> {
            requests.add(request.uri());
            // /gateway/{perfil}/{label}: o gateway envia o perfil também como label; o servidor real o ignora.
            String[] path = request.uri().split("/");
            if (path.length != 4 || !path[1].equals("gateway") || !path[2].equals(path[3])) {
                return response.status(404).send();
            }
            String profile = path[2];
            var sources = profiles.getOrDefault(profile, List.of());
            String body = JSONObjectUtils.toJSONString(Map.of(
                    "name", "gateway", "profiles", List.of(profile), "label", profile,
                    "propertySources", sources));
            return response.header("Content-Type", "application/json").sendString(Mono.just(body));
        }).bindNow();
    }

    private static Map<String, Object> load(String file) throws IOException {
        var resource = new FileSystemResource("examples/config-repo/" + file);
        var source = new YamlPropertySourceLoader().load(file, resource).getFirst();
        Map<String, Object> properties = new HashMap<>();
        ((Map<?, ?>) source.getSource()).keySet()
                .forEach(key -> properties.put(key.toString(), source.getProperty(key.toString())));
        return Map.of("name", file, "source", properties);
    }

    String url() {
        return "http://127.0.0.1:" + server.port();
    }

    Set<String> requests() {
        return Set.copyOf(requests);
    }

    @Override
    public void close() {
        server.disposeNow();
    }
}
