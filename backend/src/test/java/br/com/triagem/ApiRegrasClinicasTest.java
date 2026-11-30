package br.com.triagem;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regras 1 a 4 pela API HTTP. */
class ApiRegrasClinicasTest {

    private final RelogioFalso relogio = new RelogioFalso(LocalDateTime.of(2026, 11, 30, 8, 0));
    private final HttpClient cliente = HttpClient.newHttpClient();
    private HttpServer servidor;
    private String base;

    @BeforeEach
    void iniciar() throws Exception {
        servidor = ApiServidor.iniciar(new TriagemService(relogio), 0);
        base = "http://localhost:" + servidor.getAddress().getPort();
    }

    @AfterEach
    void parar() {
        servidor.stop(0);
    }

    private record Resposta(int status, Object corpo) {
        @SuppressWarnings("unchecked")
        Map<String, Object> obj() {
            return (Map<String, Object>) corpo;
        }

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lista() {
            return (List<Map<String, Object>>) corpo;
        }
    }

    private Resposta enviar(String metodo, String caminho, String json) throws Exception {
        HttpRequest.Builder pedido = HttpRequest.newBuilder(URI.create(base + caminho));
        pedido.method(metodo, json == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json));
        HttpResponse<String> r = cliente.send(pedido.build(), HttpResponse.BodyHandlers.ofString());
        return new Resposta(r.statusCode(), r.body().isEmpty() ? null : Json.ler(r.body()));
    }

    private Resposta get(String caminho) throws Exception {
        return enviar("GET", caminho, null);
    }

    private void cadastrarEClassificar(String nome, String cor) throws Exception {
        Resposta c = enviar("POST", "/api/pacientes", "{\"nome\":\"" + nome + "\",\"idade\":30,\"queixa\":\"tosse\"}");
        enviar("POST", "/api/pacientes/" + c.obj().get("codigo") + "/classificacao",
                "{\"prioridade\":\"" + cor + "\",\"especialidade\":\"Clínico Geral\",\"sala\":\"Sala 1\"}");
    }

    // Regra 1

    @Test
    void atrasadosNoJsonENaRota() throws Exception {
        cadastrarEClassificar("Ana", "Laranja"); // P001
        cadastrarEClassificar("Bia", "Verde");   // P002

        Map<String, Object> ana = get("/api/pacientes/P001").obj();
        assertEquals(false, ana.get("atrasado"));
        assertEquals(0L, ana.get("minutosAlemDoLimite"));
        assertEquals(10L, ana.get("tempoMaximoMinutos"));
        assertTrue(get("/api/fila-atendimento/atrasados").lista().isEmpty());

        relogio.avancar(Duration.ofMinutes(25));
        List<Map<String, Object>> atrasados = get("/api/fila-atendimento/atrasados").lista();
        assertEquals(1, atrasados.size());
        assertEquals("P001", atrasados.get(0).get("codigo"));
        assertEquals(true, atrasados.get(0).get("atrasado"));
        assertEquals(15L, atrasados.get(0).get("minutosAlemDoLimite"));

        // A fila continua igual (só informa) e as estatísticas contam o atraso.
        assertEquals(List.of("P001", "P002"),
                get("/api/fila-atendimento").lista().stream().map(p -> p.get("codigo")).toList());
        assertEquals(1L, get("/api/estatisticas").obj().get("atrasados"));
        assertEquals(405, enviar("POST", "/api/fila-atendimento/atrasados", "{}").status());
    }

    // Regra 2

    @Test
    void classificacaoAceitaEValidaSinais() throws Exception {
        enviar("POST", "/api/pacientes", "{\"nome\":\"Ana\",\"idade\":30,\"queixa\":\"tosse\"}");

        Resposta ruim = enviar("POST", "/api/pacientes/P001/classificacao",
                "{\"prioridade\":4,\"especialidade\":\"Clínico Geral\",\"sala\":\"1\",\"saturacao\":120}");
        assertEquals(400, ruim.status());
        assertEquals("Aguardando triagem", get("/api/pacientes/P001").obj().get("status")); // nada mudou

        assertEquals(400, enviar("POST", "/api/pacientes/P001/classificacao",
                "{\"prioridade\":4,\"especialidade\":\"Clínico Geral\",\"sala\":\"1\",\"dor\":\"muita\"}").status());

        Resposta ok = enviar("POST", "/api/pacientes/P001/classificacao",
                "{\"prioridade\":4,\"especialidade\":\"Clínico Geral\",\"sala\":\"1\",\"saturacao\":\"95\","
                        + "\"temperatura\":\"37,8\",\"pressaoSistolica\":\"\",\"dor\":3}");
        assertEquals(200, ok.status());
        @SuppressWarnings("unchecked")
        Map<String, Object> sinais = (Map<String, Object>) ok.obj().get("sinaisVitais");
        assertEquals(95L, sinais.get("saturacao"));
        assertEquals(37.8, sinais.get("temperatura"));
        assertNull(sinais.get("pressaoSistolica"));
        assertEquals(3L, sinais.get("dor"));
    }

    @Test
    void recomendacaoUsaSinaisDaQuery() throws Exception {
        String q = "/api/recomendacao?queixa=" + URLEncoder.encode("tosse", StandardCharsets.UTF_8) + "&idade=30";
        assertEquals("Verde", get(q).obj().get("cor"));

        Map<String, Object> r = get(q + "&saturacao=85&temperatura=39.5").obj();
        assertEquals("Laranja", r.get("cor"));
        assertTrue(((String) r.get("justificativa")).contains("saturação 85%"));

        assertEquals("Amarelo", get(q + "&dor=6&frequenciaCardiaca=").obj().get("cor"));
        assertEquals(400, get(q + "&dor=15").status());
    }

    // Regra 3

    @Test
    void cadastroDeEmergenciaVaiDiretoParaOAtendimento() throws Exception {
        cadastrarEClassificar("Ana", "Laranja");
        enviar("POST", "/api/pacientes", "{\"nome\":\"Bia\",\"idade\":30,\"queixa\":\"tosse\"}");

        Resposta r = enviar("POST", "/api/pacientes",
                "{\"nome\":\"Caio\",\"idade\":40,\"queixa\":\"Hemorragia\",\"emergencia\":true}");
        assertEquals(201, r.status());
        assertEquals("Vermelho", r.obj().get("prioridade"));
        assertEquals("Aguardando atendimento", r.obj().get("status"));
        assertEquals(1L, r.obj().get("posicao"));

        assertEquals(List.of("P002"), get("/api/fila-triagem").lista().stream().map(p -> p.get("codigo")).toList());
        assertEquals("P003", get("/api/fila-atendimento/proximo").obj().get("codigo"));
    }

    // Regra 4

    @Test
    void reclassificacaoExigeMotivoEGuardaHistorico() throws Exception {
        cadastrarEClassificar("Ana", "Verde");

        assertEquals(400, enviar("PUT", "/api/pacientes/P001/prioridade", "{\"prioridade\":2}").status());
        assertEquals(400, enviar("PUT", "/api/pacientes/P001/prioridade", "{\"prioridade\":2,\"motivo\":\" \"}").status());

        relogio.avancar(Duration.ofMinutes(5));
        Resposta ok = enviar("PUT", "/api/pacientes/P001/prioridade",
                "{\"prioridade\":2,\"motivo\":\"Saturação caiu\",\"responsavel\":\"Enf. Rita\"}");
        assertEquals(200, ok.status());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> historico = (List<Map<String, Object>>) ok.obj().get("reclassificacoes");
        assertEquals(1, historico.size());
        assertEquals("Verde", historico.get(0).get("anterior"));
        assertEquals("Laranja", historico.get(0).get("nova"));
        assertEquals("2026-11-30T08:05:00", historico.get(0).get("horario"));
        assertEquals("Saturação caiu", historico.get(0).get("motivo"));
        assertEquals("Enf. Rita", historico.get(0).get("responsavel"));

        enviar("PUT", "/api/pacientes/P001/prioridade", "{\"prioridade\":3,\"motivo\":\"b\"}");
        enviar("PUT", "/api/pacientes/P001/prioridade", "{\"prioridade\":2,\"motivo\":\"c\"}");
        Resposta quarta = enviar("PUT", "/api/pacientes/P001/prioridade", "{\"prioridade\":1,\"motivo\":\"d\"}");
        assertEquals(409, quarta.status());
        assertEquals("Laranja", get("/api/pacientes/P001").obj().get("prioridade"));
    }
}
