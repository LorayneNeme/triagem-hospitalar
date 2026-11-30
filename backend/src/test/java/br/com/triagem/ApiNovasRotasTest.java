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
        Resposta r = post("/api/pacientes", "{\"nome\":\"" + nome + "\",\"idade\":30,\"queixa\":\"Febre\"}");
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

        post("/api/pacientes", "{\"nome\":\"Ana\",\"idade\":30,\"queixa\":\"Febre\"}");
        post("/api/pacientes", "{\"nome\":\"Bia\",\"idade\":30,\"queixa\":\"Febre\"}");
        post("/api/fila-triagem/chamar", null);

        Map<String, Object> ultima = (Map<String, Object>) get("/api/painel").obj().get("ultima");
        assertEquals("P001", ultima.get("codigo"));
        assertEquals("Ana", ultima.get("nome"));
        assertEquals("triagem", ultima.get("tipo"));
        assertEquals("Triagem", ultima.get("destino"));
        assertNull(ultima.get("sala"));
        assertEquals("2026-11-28T09:00:00", ultima.get("horario"));
        assertEquals(false, ultima.get("rechamada"));

        post("/api/pacientes/P001/classificacao", "{\"prioridade\":\"Laranja\",\"especialidade\":\"Ortopedia\"}");
        relogio.avancar(Duration.ofMinutes(7));
        post("/api/fila-atendimento/chamar", "{\"sala\":\"Sala 04\"}");

        Map<String, Object> painel = get("/api/painel").obj();
        Map<String, Object> consulta = (Map<String, Object>) painel.get("ultima");
        assertEquals("consulta", consulta.get("tipo"));
        assertEquals("Sala 04", consulta.get("sala"));
        assertEquals("Laranja", consulta.get("prioridade"));
        // A chamada da triagem é do mesmo paciente que está na tela: não se repete nas anteriores.
        assertEquals(0, ((List<?>) painel.get("anteriores")).size());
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

    // ---------- Remover paciente ----------

    @Test
    void deleteRemoveQuemAguardaTriagem() throws Exception {
        post("/api/pacientes", "{\"nome\":\"Ana\",\"idade\":30,\"queixa\":\"Febre\"}");
        post("/api/pacientes", "{\"nome\":\"Bia\",\"idade\":30,\"queixa\":\"Tosse\"}");
        post("/api/pacientes", "{\"nome\":\"Caio\",\"idade\":30,\"queixa\":\"Febre\"}");

        Resposta removido = enviar("DELETE", "/api/pacientes/p2", null);
        assertEquals(200, removido.status());
        assertEquals("P002", removido.obj().get("codigo"));
        assertEquals("Bia", removido.obj().get("nome"));
        assertEquals("Tosse", removido.obj().get("queixa"));
        assertEquals("Aguardando triagem", removido.obj().get("status"));
        assertNull(removido.obj().get("posicao"));

        // Some da fila, da busca, da lista e das estatísticas.
        List<?> fila = (List<?>) get("/api/fila-triagem").corpo();
        assertEquals(2, fila.size());
        assertEquals("P003", ((Map<?, ?>) fila.get(1)).get("codigo"));
        assertEquals(2L, ((Map<?, ?>) fila.get(1)).get("posicao"));
        assertEquals(404, get("/api/pacientes/P002").status());
        assertEquals(2, ((List<?>) get("/api/pacientes").corpo()).size());
        assertEquals(2L, get("/api/estatisticas").obj().get("total"));
        assertEquals(404, enviar("DELETE", "/api/pacientes/P002", null).status()); // de novo

        // Chamado para a triagem e ainda sem cor: também sai.
        post("/api/fila-triagem/chamar", null);
        assertEquals(1L, get("/api/estatisticas").obj().get("emTriagem"));
        assertEquals(200, enviar("DELETE", "/api/pacientes/1", null).status());
        assertEquals(0L, get("/api/estatisticas").obj().get("emTriagem"));
    }

    @Test
    void deleteDeQuemJaFoiChamadoPeloMedicoDa409() throws Exception {
        cadastrarEClassificar("Ana", "Amarelo", "Sala 01");
        cadastrarEClassificar("Bia", "Verde", "Sala 02");
        post("/api/fila-atendimento/chamar", null);

        Resposta emAtendimento = enviar("DELETE", "/api/pacientes/P001", null);
        assertEquals(409, emAtendimento.status());
        assertTrue(((String) emAtendimento.obj().get("erro")).contains("Em atendimento"));
        post("/api/pacientes/P001/finalizacao", null);
        assertEquals(409, enviar("DELETE", "/api/pacientes/P001", null).status()); // atendido
        assertEquals(1, ((List<?>) get("/api/fila-atendimento").corpo()).size());

        assertEquals(404, enviar("DELETE", "/api/pacientes/P099", null).status());
        assertEquals(400, enviar("DELETE", "/api/pacientes/A1", null).status());
        assertEquals(405, enviar("DELETE", "/api/pacientes", null).status());

        Resposta preflight = enviar("OPTIONS", "/api/pacientes/P001", null);
        assertTrue(preflight.bruta().headers().firstValue("Access-Control-Allow-Methods").orElse("").contains("DELETE"));
    }

    @Test
    void deleteRemoveQuemAguardaAtendimento() throws Exception {
        cadastrarEClassificar("Ana", "Amarelo", "Sala 01");
        cadastrarEClassificar("Bia", "Verde", "Sala 02");
        post("/api/fila-atendimento/chamar", null); // Ana

        Resposta removido = enviar("DELETE", "/api/pacientes/P002", null);
        assertEquals(200, removido.status());
        assertEquals("Aguardando atendimento", removido.obj().get("status"));
        assertEquals(0, ((List<?>) get("/api/fila-atendimento").corpo()).size());
        assertEquals(1L, get("/api/estatisticas").obj().get("total"));
        assertEquals(204, post("/api/fila-atendimento/chamar", null).status());
    }

    // ---------- Status e estatísticas ----------

    private static long somaDosGrupos(Map<String, Object> e) {
        return (Long) e.get("aguardandoTriagem") + (Long) e.get("emTriagem") + (Long) e.get("aguardandoAtendimento")
                + (Long) e.get("emAtendimento") + (Long) e.get("finalizados");
    }

    @Test
    void chamarParaTriagemMudaStatusEContaUmaVez() throws Exception {
        post("/api/pacientes", "{\"nome\":\"Ana\",\"idade\":30,\"queixa\":\"Febre\"}");
        post("/api/pacientes", "{\"nome\":\"Bia\",\"idade\":30,\"queixa\":\"Febre\"}");
        post("/api/pacientes", "{\"nome\":\"Caio\",\"idade\":30,\"queixa\":\"Febre\"}");
        post("/api/fila-triagem/chamar", null);

        assertEquals("Em triagem", get("/api/pacientes/P001").obj().get("status"));
        Map<String, Object> e = get("/api/estatisticas").obj();
        assertEquals(2L, e.get("aguardandoTriagem"));
        assertEquals(1L, e.get("emTriagem"));
        assertEquals(3L, somaDosGrupos(e));
        assertEquals(2L, get("/api/painel").obj().get("aguardandoTriagem"));

        post("/api/pacientes/P001/classificacao", "{\"prioridade\":\"Verde\",\"especialidade\":\"Clínico Geral\",\"sala\":\"Sala 01\"}");
        post("/api/fila-atendimento/chamar", null);
        post("/api/pacientes/P001/finalizacao", null);
        e = get("/api/estatisticas").obj();
        assertEquals(0L, e.get("emTriagem"));
        assertEquals(1L, e.get("finalizados"));
        assertEquals(3L, somaDosGrupos(e));

        // Novo dia: quem estava em triagem volta para "Aguardando triagem".
        post("/api/fila-triagem/chamar", null);
        post("/api/novo-dia", null);
        assertEquals("Aguardando triagem", get("/api/pacientes/P002").obj().get("status"));
    }

    // ---------- Validação de campos ----------

    @Test
    void classificacaoExigeEspecialidadeMasNaoSala() throws Exception {
        post("/api/pacientes", "{\"nome\":\"Ana\",\"idade\":30,\"queixa\":\"Febre\"}");

        Resposta semEspecialidade = post("/api/pacientes/P001/classificacao", "{\"prioridade\":3,\"sala\":\"Sala 01\"}");
        assertEquals(400, semEspecialidade.status());
        assertEquals("Informe a especialidade.", semEspecialidade.obj().get("erro"));

        assertEquals("Aguardando triagem", get("/api/pacientes/P001").obj().get("status"));

        // A sala é escolhida na hora de chamar, não na triagem.
        Resposta semSala = post("/api/pacientes/P001/classificacao", "{\"prioridade\":3,\"especialidade\":\"Pediatria\"}");
        assertEquals(200, semSala.status());
        assertEquals("", semSala.obj().get("sala"));

        assertEquals(400, post("/api/fila-atendimento/chamar", "{\"sala\":\"Sala 99\"}").status());
        Map<String, Object> chamado = post("/api/fila-atendimento/chamar", "{\"sala\":\"Sala 02\"}").obj();
        assertEquals("P001", chamado.get("codigo"));
        assertEquals("Sala 02", chamado.get("sala"));
    }

    @Test
    void cadastroExigeQueixaELimitaTamanho() throws Exception {
        Resposta semQueixa = post("/api/pacientes", "{\"nome\":\"Ana\",\"idade\":30}");
        assertEquals(400, semQueixa.status());
        assertEquals("Informe a queixa.", semQueixa.obj().get("erro"));
        assertEquals(400, post("/api/pacientes", "{\"nome\":\"Ana\",\"idade\":30,\"queixa\":\" \"}").status());

        Resposta nome = post("/api/pacientes", corpo("A".repeat(ApiServidor.MAX_NOME + 1), "Febre"));
        assertEquals(400, nome.status());
        assertEquals("O campo nome deve ter no máximo 100 caracteres.", nome.obj().get("erro"));
        assertEquals(400, post("/api/pacientes", corpo("Ana", "x".repeat(ApiServidor.MAX_QUEIXA + 1))).status());
        assertEquals(0L, get("/api/estatisticas").obj().get("total"));

        assertEquals(201, post("/api/pacientes",
                corpo("A".repeat(ApiServidor.MAX_NOME), "x".repeat(ApiServidor.MAX_QUEIXA))).status());

        Resposta obs = post("/api/pacientes/P001/classificacao", "{\"prioridade\":3,\"especialidade\":\"Pediatria\",\"sala\":\"Sala 01\",\"observacao\":\"" + "o".repeat(ApiServidor.MAX_OBSERVACAO + 1) + "\"}");
        assertEquals(400, obs.status());
        assertEquals("Aguardando triagem", get("/api/pacientes/P001").obj().get("status"));
    }

    private static String corpo(String nome, String queixa) {
        return "{\"nome\":\"" + nome + "\",\"idade\":30,\"queixa\":\"" + queixa + "\"}";
    }

    // ---------- Painel ----------

    @Test
    void rechamarNaoRepeteOPacienteNasAnteriores() throws Exception {
        cadastrarEClassificar("Ana", "Amarelo", "Sala 01");
        cadastrarEClassificar("Bia", "Verde", "Sala 02");
        post("/api/fila-atendimento/chamar", null); // Ana
        post("/api/fila-atendimento/chamar", null); // Bia
        post("/api/painel/rechamar", null);         // Bia de novo

        Map<String, Object> painel = get("/api/painel").obj();
        assertEquals("P002", ((Map<?, ?>) painel.get("ultima")).get("codigo"));
        List<?> anteriores = (List<?>) painel.get("anteriores");
        assertEquals(1, anteriores.size());
        assertEquals("P001", ((Map<?, ?>) anteriores.get(0)).get("codigo"));
    }

    // ---------- Recomendação pela queixa ----------

    @Test
    void recomendacaoPelaQueixa() throws Exception {
        Resposta r = get("/api/recomendacao?queixa=Dor%20no%20PEITO%20e%20tosse&idade=50");
        assertEquals(200, r.status());
        assertEquals("Laranja", r.obj().get("cor"));
        assertEquals(2L, r.obj().get("nivelPrioridade"));
        assertEquals("Cardiologia", r.obj().get("especialidade"));
        assertEquals(List.of("dor no peito", "tosse"), r.obj().get("palavrasEncontradas"));
        assertEquals(6L, r.obj().get("consultas")); // "dor peito tosse": 3 + 2 + 1
        assertTrue(((String) r.obj().get("justificativa")).contains("dor no peito"));

        // "+" e acento codificado em UTF-8; sem idade não ajusta.
        Resposta convulsao = get("/api/recomendacao?queixa=convuls%C3%A3o+forte");
        assertEquals("Vermelho", convulsao.obj().get("cor"));
        assertEquals(List.of("convulsão"), convulsao.obj().get("palavrasEncontradas"));

        Resposta bebe = get("/api/recomendacao?queixa=tosse&idade=1");
        assertEquals("Amarelo", bebe.obj().get("cor"));
        assertEquals("Pediatria", bebe.obj().get("especialidade"));

        Resposta nada = get("/api/recomendacao?queixa=xyz");
        assertEquals("Verde", nada.obj().get("cor"));
        assertEquals("Clínico Geral", nada.obj().get("especialidade"));
        assertEquals(List.of(), nada.obj().get("palavrasEncontradas"));
    }

    @Test
    void recomendacaoSemQueixaDa400() throws Exception {
        assertEquals(400, get("/api/recomendacao").status());
        assertEquals(400, get("/api/recomendacao?queixa=").status());
        assertEquals(400, get("/api/recomendacao?queixa=%20%20&idade=30").status());
        assertEquals(400, get("/api/recomendacao?queixa=tosse&idade=abc").status());
        assertEquals(400, get("/api/recomendacao?queixa=tosse&idade=200").status());
        assertEquals("Informe a queixa.", get("/api/recomendacao").obj().get("erro"));
        assertEquals(405, post("/api/recomendacao?queixa=tosse", null).status());
    }

    @Test
    void lerQueryDecodificaUtf8() {
        Map<String, String> q = ApiServidor.lerQuery("queixa=falta+de+ar&idade=80&queixa=outra&vazio");
        assertEquals("falta de ar", q.get("queixa"));
        assertEquals("80", q.get("idade"));
        assertEquals("", q.get("vazio"));
        assertEquals("dor no peito", ApiServidor.lerQuery("queixa=dor%20no%20peito").get("queixa"));
        assertEquals("ç", ApiServidor.lerQuery("x=%C3%A7").get("x"));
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
