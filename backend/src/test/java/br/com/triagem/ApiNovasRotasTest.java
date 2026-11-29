package br.com.triagem;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rotas novas (finalização, painel, novo dia, saúde) e o site servido pelo mesmo servidor. */
class ApiNovasRotasTest {

    @TempDir
    static Path site;

    private final RelogioFalso relogio = new RelogioFalso(LocalDateTime.of(2026, 11, 28, 9, 0));
    private final HttpClient cliente = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    private HttpServer servidor;
    private String base;

    @BeforeEach
    void iniciar() throws Exception {
        Files.createDirectories(site.resolve("html"));
        Files.createDirectories(site.resolve("css"));
        Files.createDirectories(site.resolve("js"));
        Files.createDirectories(site.resolve("backend"));
        Files.writeString(site.resolve("html/index.html"), "<!doctype html><title>Recepção</title>");
        Files.writeString(site.resolve("css/style.css"), "body{color:red}");
        Files.writeString(site.resolve("js/script.js"), "console.log('oi')");
        Files.writeString(site.resolve("backend/segredo.txt"), "não pode sair");
        Files.writeString(site.resolve("segredo.txt"), "não pode sair");

        servidor = ApiServidor.iniciar(new TriagemService(relogio), 0, site);
        base = "http://localhost:" + servidor.getAddress().getPort();
    }

    @AfterEach
    void parar() {
        servidor.stop(0);
    }

    private record Resposta(int status, Object corpo, HttpResponse<String> bruta) {
        @SuppressWarnings("unchecked")
        Map<String, Object> obj() {
            return (Map<String, Object>) corpo;
        }

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lista(String campo) {
            return (List<Map<String, Object>>) obj().get(campo);
        }
    }

    private Resposta enviar(String metodo, String caminho, String json) throws Exception {
        HttpRequest.Builder pedido = HttpRequest.newBuilder(URI.create(base + caminho));
        pedido.method(metodo, json == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json));
        if (json != null) pedido.header("Content-Type", "application/json");

        HttpResponse<String> r = cliente.send(pedido.build(), HttpResponse.BodyHandlers.ofString());
        boolean ehJson = r.headers().firstValue("Content-Type").orElse("").startsWith("application/json");
        return new Resposta(r.statusCode(), ehJson && !r.body().isEmpty() ? Json.ler(r.body()) : r.body(), r);
    }

    private Resposta get(String caminho) throws Exception {
        return enviar("GET", caminho, null);
    }

    private Resposta post(String caminho, String json) throws Exception {
        return enviar("POST", caminho, json);
    }

    private void cadastrarEClassificar(String nome, String cor, String sala) throws Exception {
        Resposta r = post("/api/pacientes", "{\"nome\":\"" + nome + "\",\"idade\":30}");
        post("/api/pacientes/" + r.obj().get("codigo") + "/classificacao",
                "{\"prioridade\":\"" + cor + "\",\"especialidade\":\"Clínico Geral\",\"sala\":\"" + sala + "\"}");
    }

    // ---------- Finalização ----------

    @Test
    void finalizarAtendimentoMudaParaAtendido() throws Exception {
        cadastrarEClassificar("Ana", "Amarelo", "Sala 01");
        cadastrarEClassificar("Bia", "Verde", "Sala 02");

        relogio.avancar(Duration.ofMinutes(30));
        Resposta chamado = post("/api/fila-atendimento/chamar", null);
        assertEquals("Ana", chamado.obj().get("nome"));
        assertEquals("Em atendimento", chamado.obj().get("status"));

        relogio.avancar(Duration.ofMinutes(15));
        Resposta finalizado = post("/api/pacientes/P001/finalizacao", null);
        assertEquals(200, finalizado.status());
        assertEquals("Atendido", finalizado.obj().get("status"));
        assertEquals("2026-11-28T09:30:00", finalizado.obj().get("horarioAtendimento"));
        assertEquals("2026-11-28T09:45:00", finalizado.obj().get("horarioFinalizacao"));
        assertEquals(30L, finalizado.obj().get("tempoEsperaMinutos"));
        assertNull(finalizado.obj().get("posicao"));

        assertEquals(409, post("/api/pacientes/P001/finalizacao", null).status()); // de novo
        assertEquals(409, post("/api/pacientes/P002/finalizacao", null).status()); // ainda na fila
        assertEquals(404, post("/api/pacientes/P099/finalizacao", null).status());
        assertEquals(405, get("/api/pacientes/P001/finalizacao").status());

        // Continua contando como atendido nas estatísticas.
        Map<String, Object> estat = get("/api/estatisticas").obj();
        assertEquals(1L, estat.get("atendidos"));
        assertEquals(0L, estat.get("emAtendimento"));
        assertEquals(1L, estat.get("finalizados"));
        assertEquals(1800L, estat.get("tempoMedioEsperaSegundos"));
    }

    // ---------- Painel ----------

    @Test
    void painelMostraAUltimaChamadaEAsAnteriores() throws Exception {
        Map<String, Object> vazio = get("/api/painel").obj();
        assertNull(vazio.get("ultima"));
        assertEquals(List.of(), vazio.get("anteriores"));
        assertEquals(204, post("/api/painel/rechamar", null).status());

        post("/api/pacientes", "{\"nome\":\"Ana\",\"idade\":30}");
        post("/api/pacientes", "{\"nome\":\"Bia\",\"idade\":30}");
        post("/api/fila-triagem/chamar", null);

        Map<String, Object> ultima = (Map<String, Object>) get("/api/painel").obj().get("ultima");
        assertEquals("P001", ultima.get("codigo"));
        assertEquals("Ana", ultima.get("nome"));
        assertEquals("triagem", ultima.get("tipo"));
        assertEquals("Triagem", ultima.get("destino"));
        assertNull(ultima.get("sala"));
        assertEquals("2026-11-28T09:00:00", ultima.get("horario"));
        assertEquals(false, ultima.get("rechamada"));

        post("/api/pacientes/P001/classificacao", "{\"prioridade\":\"Laranja\",\"sala\":\"Sala 04\"}");
        relogio.avancar(Duration.ofMinutes(7));
        post("/api/fila-atendimento/chamar", null);

        Map<String, Object> painel = get("/api/painel").obj();
        Map<String, Object> consulta = (Map<String, Object>) painel.get("ultima");
        assertEquals("consulta", consulta.get("tipo"));
        assertEquals("Sala 04", consulta.get("sala"));
        assertEquals("Laranja", consulta.get("prioridade"));
        assertEquals(1, ((List<?>) painel.get("anteriores")).size());
        assertEquals(1L, painel.get("aguardandoTriagem"));

        Resposta rechamada = post("/api/painel/rechamar", null);
        assertEquals(200, rechamada.status());
        assertEquals(true, rechamada.obj().get("rechamada"));
        assertEquals("P001", rechamada.obj().get("codigo"));
        assertTrue((Long) rechamada.obj().get("id") > (Long) consulta.get("id"));
    }

    // ---------- Novo dia, histórico, estatísticas, saúde ----------

    @Test
    void novoDiaMantemQuemAguarda() throws Exception {
        cadastrarEClassificar("Ana", "Amarelo", "Sala 01");
        cadastrarEClassificar("Bia", "Verde", "Sala 02");
        post("/api/fila-atendimento/chamar", null);

        Map<String, Object> estat = get("/api/estatisticas").obj();
        assertEquals(1L, estat.get("emAtendimento"));
        assertEquals(0L, estat.get("finalizados"));
        assertEquals(0L, estat.get("emTriagem"));

        Resposta dia = post("/api/novo-dia", null);
        assertEquals(200, dia.status());
        assertEquals("2026-11-28", dia.obj().get("data"));
        assertEquals(1L, dia.obj().get("arquivados"));
        assertEquals(List.of("P001"), dia.obj().get("codigosArquivados"));
        assertEquals(1L, dia.obj().get("mantidos"));

        Resposta lista = get("/api/pacientes");
        assertEquals(1, ((List<?>) lista.corpo()).size());
        assertNull(get("/api/painel").obj().get("ultima"));

        List<?> historico = (List<?>) get("/api/historico").corpo();
        assertEquals(1, historico.size());
        assertEquals(1L, ((Map<?, ?>) historico.get(0)).get("total"));

        assertEquals(400, post("/api/novo-dia", "{\"data\":\"ontem\"}").status());
        assertEquals(200, post("/api/novo-dia", "{\"data\":\"2026-11-29\"}").status());
    }

    @Test
    void saude() throws Exception {
        Map<String, Object> saude = get("/api/saude").obj();
        assertEquals("ok", saude.get("status"));
        assertEquals("Heap (PriorityQueue)", saude.get("estrutura"));
        assertEquals(0L, saude.get("pacientes"));
    }

    // ---------- Site estático ----------

    @Test
    void servePaginasComOTipoCerto() throws Exception {
        Resposta raiz = get("/");
        assertEquals(302, raiz.status());
        assertEquals("/html/index.html", raiz.bruta().headers().firstValue("Location").orElse(""));

        Resposta html = get("/html/index.html");
        assertEquals(200, html.status());
        assertEquals("text/html; charset=utf-8", html.bruta().headers().firstValue("Content-Type").orElse(""));
        assertTrue(((String) html.corpo()).contains("Recepção"));

        assertEquals("text/css; charset=utf-8",
                get("/css/style.css").bruta().headers().firstValue("Content-Type").orElse(""));
        assertEquals("text/javascript; charset=utf-8",
                get("/js/script.js").bruta().headers().firstValue("Content-Type").orElse(""));

        assertEquals(404, get("/html/nao-existe.html").status());
        assertEquals(404, get("/segredo.txt").status());          // fora de html/, css/, js/
        assertEquals(404, get("/backend/segredo.txt").status());
        assertEquals(405, post("/html/index.html", "{}").status());

        // A API continua respondendo JSON no mesmo servidor.
        assertEquals(200, get("/api/saude").status());
    }

    /** Pedido HTTP "na mão", para o caminho chegar ao servidor sem o cliente normalizar o "..". */
    private int statusBruto(String caminho) throws Exception {
        try (Socket socket = new Socket("localhost", servidor.getAddress().getPort())) {
            OutputStream saida = socket.getOutputStream();
            saida.write(("GET " + caminho + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            saida.flush();
            String linha = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII))
                    .readLine();
            return Integer.parseInt(linha.split(" ")[1]);
        }
    }

    @Test
    void recusaPathTraversal() throws Exception {
        assertEquals(404, statusBruto("/html/../segredo.txt"));
        assertEquals(404, statusBruto("/html/../backend/segredo.txt"));
        assertEquals(404, statusBruto("/css/../../segredo.txt"));
        assertEquals(404, statusBruto("/html/%2e%2e/segredo.txt"));
        assertEquals(404, statusBruto("/html/%2E%2E%2Fsegredo.txt"));
        assertEquals(404, statusBruto("/html/..%5Csegredo.txt"));
        assertEquals(200, statusBruto("/html/index.html"));
    }

    @Test
    void resolverSoAceitaArquivosDentroDasPastasDoSite() throws Exception {
        SiteEstatico estatico = new SiteEstatico(site);
        assertNotNull(estatico.resolver("/html/index.html"));
        assertNull(estatico.resolver("/html/../segredo.txt"));
        assertNull(estatico.resolver("/html/./index.html"));
        assertNull(estatico.resolver("/html"));
        assertNull(estatico.resolver("/html/"));
        assertNull(estatico.resolver("/html/x\0.html"));
        assertNull(estatico.resolver("/C:/Windows/win.ini"));
        assertFalse(estatico.resolver("/js/script.js").toString().contains(".."));
        assertEquals("application/octet-stream", SiteEstatico.tipoDoArquivo("arquivo.xyz"));
        assertEquals("image/png", SiteEstatico.tipoDoArquivo("LOGO.PNG"));
    }
}
